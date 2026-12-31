package app.mapwallpaper;

import static org.junit.Assert.assertEquals;

import android.content.Context;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 36)
public class OptionsTest {
    private final Context context = RuntimeEnvironment.getApplication();

    @Test public void startsWithSunsetHintAndAutomaticZoom() {
        Options o = Options.load(context);
        assertEquals("Sunset", o.palette.name);
        assertEquals("Hint", Options.GLOW_NAMES[o.glow]);
        assertEquals(.08, o.glowStrength(), 0);
        assertEquals(4321, o.radius(4321), 0);
    }

    @Test public void remembersEveryChoice() {
        for (Palette p : Palette.ALL) {
            Options o = Options.load(context);
            o.palette = p;
            o.glow = 3;
            o.zoom = 2;
            o.save(context);
            Options again = Options.load(context);
            assertEquals(p, again.palette);
            assertEquals(3, again.glow);
            assertEquals(2 * Zoom.MILE, again.radius(4321), 0);
        }
    }

    @Test public void palettesGetSteadilyLighter() {
        for (Palette p : Palette.ALL)
            for (int i = 1; i <= Palette.LAST; i++)
                assertEquals(p.id, -1, Float.compare(android.graphics.Color.luminance(p.ground((i - 1) / 4.0)),
                        android.graphics.Color.luminance(p.ground(i / 4.0))));
    }
}
