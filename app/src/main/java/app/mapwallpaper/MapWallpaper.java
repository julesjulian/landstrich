package app.mapwallpaper;

import android.app.WallpaperColors;
import android.app.WallpaperInfo;
import android.app.WallpaperManager;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.RectF;
import android.os.Build;
import android.service.wallpaper.WallpaperService;
import android.view.SurfaceHolder;

import java.util.HashSet;
import java.util.Set;

/** Shows the newest picture. Never swaps it while someone could be looking. */
public final class MapWallpaper extends WallpaperService {
    private final Set<Engine> active = new HashSet<>();

    /** Whether this is the current wallpaper on the home screen or the lock screen. */
    static boolean isSet(Context context) {
        WallpaperManager manager = context.getSystemService(WallpaperManager.class);
        return isThis(context, manager.getWallpaperInfo())
                || Build.VERSION.SDK_INT >= 34 && isThis(context, manager.getWallpaperInfo(WallpaperManager.FLAG_LOCK));
    }

    private static boolean isThis(Context context, WallpaperInfo info) {
        return info != null && info.getPackageName().equals(context.getPackageName());
    }

    @Override public Engine onCreateEngine() {
        return new MapEngine();
    }

    private final class MapEngine extends Engine implements Frames.Listener {
        private Bitmap shown;
        private boolean ready;
        private boolean lightGround;
        private Palette palette;

        @Override public void onCreate(SurfaceHolder holder) {
            super.onCreate(holder);
            Frames.listen(this);
            if (isPreview()) return;
            active.add(this);
            Updater.schedule(MapWallpaper.this);
            Updater.update(MapWallpaper.this, () -> {});
        }

        @Override public void onDestroy() {
            Frames.unlisten(this);
            if (active.remove(this) && active.isEmpty()) Updater.cancel(MapWallpaper.this);
            super.onDestroy();
        }

        @Override public void onFrame(boolean now) {
            // If the screen is showing the wallpaper, wait for onVisibilityChanged. The very first map may appear at once.
            if (now || !isVisible() || isPreview() || shown == null) draw(false);
        }

        @Override public void onVisibilityChanged(boolean visible) {
            draw(false);
        }

        @Override public void onSurfaceChanged(SurfaceHolder holder, int format, int width, int height) {
            ready = true;
            draw(true);
        }

        @Override public void onSurfaceRedrawNeeded(SurfaceHolder holder) {
            draw(true);
        }

        @Override public void onSurfaceDestroyed(SurfaceHolder holder) {
            ready = false;
        }

        private void draw(boolean always) {
            Bitmap frame = Frames.latest(MapWallpaper.this);
            if (!ready || (!always && frame == shown)) return;
            SurfaceHolder holder = getSurfaceHolder();
            Canvas canvas = holder.lockCanvas();
            if (canvas == null) return;
            try {
                canvas.drawColor(Options.load(MapWallpaper.this).palette.ground(0));
                if (frame != null) {
                    // Fill the surface, cropping whatever does not fit.
                    float w = canvas.getWidth(), h = canvas.getHeight();
                    float s = Math.max(w / frame.getWidth(), h / frame.getHeight());
                    float dx = (w - frame.getWidth() * s) / 2, dy = (h - frame.getHeight() * s) / 2;
                    canvas.drawBitmap(frame, new Rect(0, 0, frame.getWidth(), frame.getHeight()),
                            new RectF(dx, dy, w - dx, h - dy), new Paint(Paint.FILTER_BITMAP_FLAG));
                }
            } finally {
                holder.unlockCanvasAndPost(canvas);
            }
            shown = frame;
            boolean light = frame != null && isLight(frame);
            Palette now = Options.load(MapWallpaper.this).palette;
            if (light != lightGround || now != palette) {
                palette = now;
                lightGround = light;
                notifyColorsChanged();
            }
        }

        /**
         * The accent colors stay fixed, or the whole system theme would shift through the day. Only the
         * preference for dark or light text on top of the map follows the shade.
         */
        @Override public WallpaperColors onComputeColors() {
            Palette p = Options.load(MapWallpaper.this).palette;
            return new WallpaperColors(Color.valueOf(p.ground(.75)), Color.valueOf(p.at(1)[Palette.WATER]), null,
                    lightGround ? WallpaperColors.HINT_SUPPORTS_DARK_TEXT : 0);
        }
    }

    /** Whether dark text reads better than white on this map. Judged on a tiny copy. */
    static boolean isLight(Bitmap frame) {
        Bitmap small = Bitmap.createScaledBitmap(frame, 9, 20, true);
        double sum = 0;
        for (int x = 0; x < 9; x++) for (int y = 0; y < 20; y++) sum += Color.luminance(small.getPixel(x, y));
        return sum / 180 > .22;
    }
}
