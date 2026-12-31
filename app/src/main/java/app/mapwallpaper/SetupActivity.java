package app.mapwallpaper;

import android.Manifest;
import android.app.Activity;
import android.app.WallpaperManager;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.graphics.Insets;
import android.net.Uri;
import android.os.Bundle;
import android.os.PowerManager;
import android.provider.Settings;
import android.text.format.DateUtils;
import android.util.TypedValue;
import android.view.View;
import android.view.WindowInsets;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.List;
import java.util.Locale;

/** The few permissions the wallpaper needs, and what it is doing right now. */
public final class SetupActivity extends Activity implements Frames.Listener {
    private LinearLayout page;
    private boolean updating;

    @Override protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        page.setPadding(dp(24), dp(24), dp(24), dp(24));
        ScrollView scroll = new ScrollView(this);
        scroll.addView(page);
        scroll.setOnApplyWindowInsetsListener((v, insets) -> {
            Insets bars = insets.getInsets(WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
            page.setPadding(bars.left + dp(24), bars.top + dp(24), bars.right + dp(24), bars.bottom + dp(24));
            return insets;
        });
        setContentView(scroll);
    }

    @Override protected void onResume() {
        super.onResume();
        Frames.listen(this);
        show();
        if (has(Manifest.permission.ACCESS_COARSE_LOCATION) && Frames.latest(this) == null) refresh();
    }

    @Override protected void onPause() {
        Frames.unlisten(this);
        super.onPause();
    }

    @Override public void onFrame(boolean now) {
        show();
    }

    @Override public void onRequestPermissionsResult(int code, String[] permissions, int[] results) {
        // If Android no longer shows the question, the app's settings page is the only way left.
        if (code == 1 && results.length > 0 && !has(Manifest.permission.ACCESS_COARSE_LOCATION)
                && !shouldShowRequestPermissionRationale(Manifest.permission.ACCESS_COARSE_LOCATION))
            startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, self()));
    }

    static int stepsLeft(Context context) {
        int left = 0;
        if (context.checkSelfPermission(Manifest.permission.ACCESS_BACKGROUND_LOCATION) != PackageManager.PERMISSION_GRANTED) left++;
        if (!context.getSystemService(PowerManager.class).isIgnoringBatteryOptimizations(context.getPackageName())) left++;
        if (!context.getPackageManager().isAutoRevokeWhitelisted()) left++;
        if (!MapWallpaper.isSet(context)) left++;
        return left;
    }

    private void show() {
        page.removeAllViews();
        text("Setup", 28, 0);

        boolean near = has(Manifest.permission.ACCESS_COARSE_LOCATION);
        boolean always = has(Manifest.permission.ACCESS_BACKGROUND_LOCATION);
        step(always, "Location, all the time",
                "The map is drawn while the screen is off, so \"only while using the app\" isn't enough.",
                near ? "Choose \"Allow all the time\"" : "Allow location",
                () -> requestPermissions(near ? new String[]{Manifest.permission.ACCESS_BACKGROUND_LOCATION}
                        : new String[]{Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION}, 1));

        boolean unrestricted = getSystemService(PowerManager.class).isIgnoringBatteryOptimizations(getPackageName());
        step(unrestricted, "Updates while the phone sleeps",
                "Lets the half-hourly check run on time. It takes a few seconds each time.",
                "Allow background use",
                () -> startActivity(new Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, self())));

        step(getPackageManager().isAutoRevokeWhitelisted(), "Keep the location permission",
                "Android takes permissions away from apps you don't open for months. Turn off \"Manage app if unused\" for this one.",
                "Open app settings",
                () -> startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, self())));

        step(MapWallpaper.isSet(this), "Set as wallpaper", null, "Choose wallpaper",
                () -> startActivity(new Intent(WallpaperManager.ACTION_CHANGE_LIVE_WALLPAPER)
                        .putExtra(WallpaperManager.EXTRA_LIVE_WALLPAPER_COMPONENT, new ComponentName(this, MapWallpaper.class))));

        text("Status", 20, 32);
        text(status(), 16, 4);
        if (near) button(updating ? "Updating…" : "Update now", this::refresh).setEnabled(!updating);

        text("Map data: OpenFreeMap © OpenMapTiles, data from OpenStreetMap. "
                + "The app downloads map squares around you from openfreemap.org, so that server can tell roughly where you are. "
                + "Your location goes nowhere else.", 13, 32);
    }

    private String status() {
        SharedPreferences state = Updater.state(this);
        long checked = state.getLong("checked", 0);
        if (checked == 0) return "No map yet.";
        StringBuilder b = new StringBuilder("Last check: ").append(DateUtils.formatDateTime(this, checked,
                DateUtils.FORMAT_SHOW_TIME | DateUtils.FORMAT_SHOW_DATE | DateUtils.FORMAT_ABBREV_ALL)).append('.');
        Updater.Drawn drawn = Updater.Drawn.parse(state.getString("drawn", ""));
        if (drawn != null) b.append(String.format(Locale.US, "\nThe map shows a %.1f mile radius.", drawn.radius / Zoom.MILE));
        List<Zoom.Fix> fixes = Updater.parse(state.getString("fixes", ""));
        if (!fixes.isEmpty()) b.append("\nLocation from ").append(DateUtils.formatDateTime(this,
                fixes.get(fixes.size() - 1).time, DateUtils.FORMAT_SHOW_TIME)).append('.');
        String problem = state.getString("problem", null);
        if (problem != null) b.append('\n').append(problem);
        return b.toString();
    }

    private void refresh() {
        if (updating) return;
        updating = true;
        show();
        Updater.update(this, () -> runOnUiThread(() -> {
            updating = false;
            show();
        }));
    }

    private void step(boolean done, String title, String why, String action, Runnable run) {
        text((done ? "✓  " : "") + title, 18, 24);
        if (done) return;
        if (why != null) text(why, 15, 2);
        button(action, run);
    }

    private void text(String s, int sp, int above) {
        TextView v = new TextView(this);
        v.setText(s);
        v.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        add(v, above, LinearLayout.LayoutParams.MATCH_PARENT);
    }

    private Button button(String label, Runnable run) {
        Button b = new Button(this);
        b.setText(label);
        b.setAllCaps(false);
        b.setOnClickListener(v -> run.run());
        add(b, 8, LinearLayout.LayoutParams.WRAP_CONTENT);
        return b;
    }

    private void add(View v, int above, int width) {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(width, LinearLayout.LayoutParams.WRAP_CONTENT);
        p.topMargin = dp(above);
        page.addView(v, p);
    }

    private boolean has(String permission) {
        return checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED;
    }

    private Uri self() {
        return Uri.fromParts("package", getPackageName(), null);
    }

    private int dp(int v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }
}
