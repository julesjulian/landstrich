package app.mapwallpaper;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.graphics.Point;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 36)
public class StateTest {
    @Test public void remembersWhatWasDrawn() {
        Zoom.Fix here = new Zoom.Fix(5, 40.713, -74.006);
        Point size = new Point(1080, 2400);
        Light light = new Light(.4, .08, 118);
        Updater.Drawn saved = Updater.Drawn.parse(new Updater.Drawn(here, 1080, "sunset", light, size).toString());
        assertTrue(saved.looksLike(here, 1080, "sunset", light, size));
        assertFalse(saved.looksLike(here, 1080, "sunset", new Light(.4, .08, 130), size));
        assertFalse(saved.looksLike(here, 5000, "sunset", light, size));
        assertFalse(saved.looksLike(here, 1080, "clay", light, size));
        assertFalse(saved.looksLike(new Zoom.Fix(6, 40.724, -74.006), 1080, "sunset", light, size));
    }

    @Test public void ignoresNotesFromOlderVersions() {
        assertNull(Updater.Drawn.parse("40.713 -74.006 1080.0 0.4 1080 2400"));
        assertNull(Updater.Drawn.parse("40.713 -74.006 1080.0 0.4 0.08 118.0 1080 2400"));
        assertNull(Updater.Drawn.parse(""));
    }
}
