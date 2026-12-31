package app.mapwallpaper;

import android.content.Context;
import android.content.SharedPreferences;

/** What the person chose on the settings screen. */
final class Options {
    static final String[] GLOW_NAMES = {"Off", "Hint", "Medium", "Strong"};
    private static final double[] GLOWS = {0, .08, .15, .24};
    static final String[] ZOOM_NAMES = {"Automatic", "Neighborhood", "2 miles", "10 miles"};
    /** Metres. 0 follows how far the phone travelled. */
    private static final double[] RADII = {0, Zoom.NEAREST, 2 * Zoom.MILE, 10 * Zoom.MILE};

    Palette palette;
    /** Positions in the lists above. */
    int glow, zoom;

    private Options() {}

    static Options load(Context context) {
        SharedPreferences p = context.getSharedPreferences("options", Context.MODE_PRIVATE);
        Options o = new Options();
        o.palette = Palette.byId(p.getString("palette", ""));
        o.glow = Math.max(0, Math.min(GLOWS.length - 1, p.getInt("glow", 1)));
        o.zoom = Math.max(0, Math.min(RADII.length - 1, p.getInt("zoom", 0)));
        return o;
    }

    void save(Context context) {
        context.getSharedPreferences("options", Context.MODE_PRIVATE).edit()
                .putString("palette", palette.id).putInt("glow", glow).putInt("zoom", zoom).apply();
    }

    double glowStrength() {
        return GLOWS[glow];
    }

    double radius(double travelled) {
        return RADII[zoom] == 0 ? travelled : RADII[zoom];
    }
}
