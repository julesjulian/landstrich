package app.mapwallpaper;

import android.Manifest;
import android.app.AlarmManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.graphics.Point;
import android.graphics.Rect;
import android.location.Location;
import android.location.LocationManager;
import android.location.LocationRequest;
import android.os.CancellationSignal;
import android.os.PowerManager;
import android.os.SystemClock;
import android.util.Log;
import android.view.WindowManager;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

/** Every half hour: find out where the phone is, and draw a new map if it would look different. */
final class Updater {
    static final long INTERVAL = 30 * 60_000L;
    /** Android may stretch an inexact alarm by up to 75%, so ask for 22 minutes to get one after 22 to 38. */
    private static final long ALARM_DELAY = 22 * 60_000L;
    private static final long RECENT = 10 * 60_000L;
    private static final String TAG = "MapWallpaper";
    private static final ExecutorService worker = Executors.newSingleThreadExecutor();

    private Updater() {}

    static SharedPreferences state(Context context) {
        return context.getSharedPreferences("state", Context.MODE_PRIVATE);
    }

    static void schedule(Context context) {
        // Inexact, but also runs while the phone sleeps.
        context.getSystemService(AlarmManager.class).setAndAllowWhileIdle(AlarmManager.ELAPSED_REALTIME_WAKEUP,
                SystemClock.elapsedRealtime() + ALARM_DELAY, alarm(context));
    }

    static void cancel(Context context) {
        context.getSystemService(AlarmManager.class).cancel(alarm(context));
    }

    private static PendingIntent alarm(Context context) {
        return PendingIntent.getBroadcast(context, 0, new Intent(context, AlarmReceiver.class), PendingIntent.FLAG_IMMUTABLE);
    }

    /** Checks the location and redraws if needed. Runs in the background, then calls done on a background thread. */
    static void update(Context any, Runnable done) {
        start(any, false, done);
    }

    /** Redraws with new options, without asking for the location again. */
    static void restyle(Context any, Runnable done) {
        start(any, true, done);
    }

    private static void start(Context any, boolean restyle, Runnable done) {
        Context context = any.getApplicationContext();
        PowerManager.WakeLock awake = context.getSystemService(PowerManager.class)
                .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "MapWallpaper:update");
        awake.setReferenceCounted(false);
        awake.acquire(60_000);
        worker.execute(() -> {
            String problem = null;
            try {
                problem = run(context, restyle);
            } catch (Exception | OutOfMemoryError e) {
                Log.w(TAG, "Update failed", e);
                problem = "The map could not be downloaded or drawn. It will try again within half an hour.";
            } finally {
                SharedPreferences.Editor edit = state(context).edit();
                if (!restyle || problem != null) edit.putLong("checked", System.currentTimeMillis()).putString("problem", problem);
                edit.apply();
                awake.release();
                done.run();
            }
        });
    }

    /** Null if all went well, otherwise what to tell the person. */
    private static String run(Context context, boolean restyle) throws Exception {
        SharedPreferences state = state(context);
        List<Zoom.Fix> fixes = parse(state.getString("fixes", ""));
        boolean known = restyle && !fixes.isEmpty();
        Location location = known ? null : locate(context);
        if (location != null) {
            Zoom.Fix fix = new Zoom.Fix(location.getTime(), location.getLatitude(), location.getLongitude());
            fixes.removeIf(f -> f.time >= fix.time || fix.time - f.time > Zoom.LOOK_BACK);
            fixes.add(fix);
            state.edit().putString("fixes", format(fixes)).apply();
        }
        if (fixes.isEmpty()) return "Your location isn't available yet.";

        Zoom.Fix here = fixes.get(fixes.size() - 1);
        String problem = location == null && !known ? "Your location wasn't available at the last check." : null;
        Options options = Options.load(context);
        double radius = options.radius(Zoom.radius(fixes, here));
        // This picture stays up for half an hour, so light it for the middle of that.
        Light light = Light.at(System.currentTimeMillis() + INTERVAL / 2, here.lat, here.lon, options.glowStrength());
        Point size = screen(context);
        Drawn drawn = Drawn.parse(state.getString("drawn", ""));
        // A new version of the app may draw differently, so never keep a picture from the old one.
        long installed = context.getPackageManager().getPackageInfo(context.getPackageName(), 0).lastUpdateTime;
        boolean current = state.getLong("drawnBy", 0) == installed;
        if (current && drawn != null && Frames.latest(context) != null && drawn.looksLike(here, radius, options.palette.id, light, size))
            return problem;

        MapView view = new MapView(here.lat, here.lon, radius, size.x, size.y);
        List<MapView.Tile> tiles = view.tiles();
        List<byte[]> data = new TileStore(new java.io.File(context.getCacheDir(), "tiles")).get(tiles, 30_000);
        MapPainter painter = new MapPainter(view);
        for (int i = 0; i < tiles.size(); i++) painter.add(tiles.get(i), data.get(i));
        Frames.publish(context, painter.paint(options.palette, light), restyle);
        state.edit().putString("drawn", new Drawn(here, radius, options.palette.id, light, size).toString())
                .putLong("drawnBy", installed).apply();
        return problem;
    }

    private static Location locate(Context context) {
        if (context.checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION) != PackageManager.PERMISSION_GRANTED) return null;
        LocationManager manager = context.getSystemService(LocationManager.class);
        Location best = null;
        for (String provider : manager.getProviders(true)) {
            Location l = manager.getLastKnownLocation(provider);
            if (l != null && (best == null || l.getElapsedRealtimeNanos() > best.getElapsedRealtimeNanos())) best = l;
        }
        if (best != null && best.getElapsedRealtimeAgeMillis() < RECENT) return best;

        String provider = manager.isProviderEnabled(LocationManager.FUSED_PROVIDER) ? LocationManager.FUSED_PROVIDER : LocationManager.NETWORK_PROVIDER;
        if (!manager.isProviderEnabled(provider)) return best;
        CompletableFuture<Location> answer = new CompletableFuture<>();
        CancellationSignal cancel = new CancellationSignal();
        // Balanced means Wi-Fi and cell towers, not GPS. A block or so of error does not matter here.
        LocationRequest request = new LocationRequest.Builder(0).setQuality(LocationRequest.QUALITY_BALANCED_POWER_ACCURACY)
                .setDurationMillis(15_000).build();
        manager.getCurrentLocation(provider, request, cancel, Runnable::run, answer::complete);
        try {
            Location l = answer.get(16, TimeUnit.SECONDS);
            return l != null ? l : best;
        } catch (Exception e) {
            cancel.cancel();
            return best;
        }
    }

    /** Portrait size of the whole screen. */
    static Point screen(Context context) {
        Rect r = context.getSystemService(WindowManager.class).getMaximumWindowMetrics().getBounds();
        return new Point(Math.min(r.width(), r.height()), Math.max(r.width(), r.height()));
    }

    static List<Zoom.Fix> parse(String text) {
        List<Zoom.Fix> out = new ArrayList<>();
        for (String line : text.split("\n")) {
            String[] p = line.split(" ");
            if (p.length == 3) out.add(new Zoom.Fix(Long.parseLong(p[0]), Double.parseDouble(p[1]), Double.parseDouble(p[2])));
        }
        return out;
    }

    static String format(List<Zoom.Fix> fixes) {
        StringBuilder b = new StringBuilder();
        for (Zoom.Fix f : fixes) b.append(f.time).append(' ').append(f.lat).append(' ').append(f.lon).append('\n');
        return b.toString();
    }

    /** What the current picture shows. */
    static final class Drawn {
        final Zoom.Fix at;
        final double radius;
        final String palette;
        final Light light;
        final int width, height;

        Drawn(Zoom.Fix at, double radius, String palette, Light light, Point size) {
            this(at, radius, palette, light, size.x, size.y);
        }

        private Drawn(Zoom.Fix at, double radius, String palette, Light light, int width, int height) {
            this.at = at;
            this.radius = radius;
            this.palette = palette;
            this.light = light;
            this.width = width;
            this.height = height;
        }

        boolean looksLike(Zoom.Fix here, double radius, String palette, Light light, Point size) {
            return palette.equals(this.palette) && width == size.x && height == size.y
                    && Zoom.distance(at, here) < Math.max(100, .05 * this.radius)
                    && Math.abs(Math.log(radius / this.radius)) < .1
                    && light.looksLike(this.light);
        }

        @Override public String toString() {
            return at.lat + " " + at.lon + " " + radius + " " + light.shade + " " + light.glow + " " + light.azimuth + " " + width + " " + height + " " + palette;
        }

        static Drawn parse(String text) {
            String[] p = text.split(" ");
            if (p.length != 9) return null;
            return new Drawn(new Zoom.Fix(0, Double.parseDouble(p[0]), Double.parseDouble(p[1])), Double.parseDouble(p[2]), p[8],
                    new Light(Double.parseDouble(p[3]), Double.parseDouble(p[4]), Double.parseDouble(p[5])),
                    Integer.parseInt(p[6]), Integer.parseInt(p[7]));
        }
    }
}
