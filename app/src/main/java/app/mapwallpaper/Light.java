package app.mapwallpaper;

import android.graphics.BlendMode;
import android.graphics.Canvas;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.RadialGradient;
import android.graphics.Shader;

import java.util.function.IntConsumer;

/** How the map is lit: how far into the day it looks, and a slight glow on the side where the sun is. */
final class Light {
    // Sun height in degrees, share of the strength: most while the sun is low, none at night or with the sun overhead.
    private static final double[][] FADE = {{-14, 0}, {-4, 1}, {10, 1}, {32, .45}, {60, 0}};

    final double shade, glow;
    /** Direction of the sun in degrees, clockwise from north. */
    final double azimuth;

    Light(double shade, double glow, double azimuth) {
        this.shade = shade;
        this.glow = glow;
        this.azimuth = azimuth;
    }

    /** Strength is how much further into the day the sun's side is, at most. The far side lags by the same amount. */
    static Light at(long utcMillis, double lat, double lon, double strength) {
        double[] sun = Sun.position(utcMillis, lat, lon);
        return new Light(Sun.shade(sun[0]), strength * Sun.curve(FADE, sun[0]), sun[1]);
    }

    boolean looksLike(Light other) {
        double turn = Math.abs(azimuth - other.azimuth) % 360;
        turn = Math.min(turn, 360 - turn);
        return close(shade, other.shade, .02) && close(glow, other.glow, .01)
                && (glow == 0 && other.glow == 0 || Math.max(glow, other.glow) * turn < .5);
    }

    /** Going fully dark always counts as a change. */
    private static boolean close(double a, double b, double tolerance) {
        return Math.abs(a - b) < tolerance && (a > 0 || b == 0);
    }

    /** Shade at a distance from the glow's center: 0 is the center, 1 is where it ends. */
    double shadeAt(double distance) {
        return Math.max(0, Math.min(1, shade + glow * Math.cos(Math.PI * Math.min(1, distance))));
    }

    /**
     * Fills the canvas with a map lit this way. Draw is called with a palette stop, from 0 to Palette.LAST, and must
     * draw the whole map in the colors of that stop.
     */
    void blend(Canvas canvas, int width, int height, IntConsumer draw) {
        // Start with the darkest stop in the picture, then lay each lighter one on top, faded in by the glow.
        int first = Math.min(Palette.LAST, (int) (shadeAt(1) * Palette.LAST));
        draw.accept(first);
        for (int stop = first + 1; stop <= Palette.LAST && shadeAt(0) * Palette.LAST > stop - 1; stop++) {
            canvas.saveLayer(0, 0, width, height, null);
            draw.accept(stop);
            Paint mask = new Paint();
            mask.setShader(cover(stop, width, height));
            mask.setBlendMode(BlendMode.DST_IN);
            canvas.drawRect(0, 0, width, height, mask);
            canvas.restore();
        }
    }

    /** How strongly a stop covers the one below it, spreading from the screen edge that faces the sun. */
    private Shader cover(int stop, int width, int height) {
        int[] colors = new int[33];
        for (int i = 0; i < colors.length; i++) {
            double cover = shadeAt(i / (colors.length - 1.0)) * Palette.LAST - (stop - 1);
            colors[i] = (int) Math.round(255 * Math.max(0, Math.min(1, cover))) << 24;
        }
        double a = Math.toRadians(azimuth), dx = Math.sin(a), dy = -Math.cos(a);
        double toEdge = .5 / Math.max(Math.abs(dx), Math.abs(dy));
        RadialGradient shader = new RadialGradient(0, 0, 1, colors, null, Shader.TileMode.CLAMP);
        Matrix place = new Matrix();
        place.setScale(1.15f * width, 1.15f * height);
        place.postTranslate((float) ((.5 + dx * toEdge) * width), (float) ((.5 + dy * toEdge) * height));
        shader.setLocalMatrix(place);
        return shader;
    }
}
