package app.mapwallpaper;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.time.Instant;
import java.util.Arrays;
import java.util.Collections;

public class LogicTest {
    // New York, City Hall
    private static final double LAT = 40.713, LON = -74.006;

    private static double sun(String utc) {
        return Sun.height(Instant.parse(utc).toEpochMilli(), LAT, LON);
    }

    @Test public void sunMatchesAlmanac() {
        assertEquals(90 - LAT - 23.4, sun("2026-12-21T16:54:00Z"), .5);       // winter solstice, solar noon
        assertEquals(90 - LAT + 23.4, sun("2026-06-21T16:58:00Z"), .5);       // summer solstice, solar noon
        assertEquals(-.8, sun("2026-12-29T21:37:00Z"), 1);                    // sunset, 4:37 PM
    }

    @Test public void shadeFollowsSun() {
        assertEquals(0, Sun.shade(-30), 0);
        assertEquals(.4, Sun.shade(0), 1e-9);
        assertEquals(1, Sun.shade(60), 0);
        assertEquals(0xff1b1f2f, Palette.ALL[0].at(0)[Palette.GROUND]);
        assertEquals(0xffc1b79f, Palette.ALL[0].at(1)[Palette.GROUND]);
        // same steps as the approved palette
        assertEquals(0xff473c50, Palette.ALL[0].at(.25)[Palette.GROUND]);
        assertEquals(0xff7b5e5f, Palette.ALL[0].at(.5)[Palette.GROUND]);
        assertEquals(0xffa68774, Palette.ALL[0].at(.75)[Palette.GROUND]);
    }

    @Test public void glowComesFromTheSun() {
        assertEquals(121, Light.at(Instant.parse("2026-12-29T12:19:00Z").toEpochMilli(), LAT, LON, .08).azimuth, 1.5);  // sunrise
        assertEquals(180, Light.at(Instant.parse("2026-12-29T16:58:00Z").toEpochMilli(), LAT, LON, .08).azimuth, 1.5);  // solar noon
        assertEquals(239, Light.at(Instant.parse("2026-12-29T21:37:00Z").toEpochMilli(), LAT, LON, .08).azimuth, 1.5);  // sunset
        assertEquals(0, Light.at(Instant.parse("2026-12-29T05:00:00Z").toEpochMilli(), LAT, LON, .08).glow, 0);
        Light low = new Light(.4, .08, 120);
        assertEquals(.48, low.shadeAt(0), 1e-9);
        assertEquals(.32, low.shadeAt(1), 1e-9);
    }

    @Test public void redrawsOnlyForVisibleChanges() {
        Light night = new Light(0, 0, 10);
        assertTrue(night.looksLike(new Light(0, 0, 200)));
        assertFalse(night.looksLike(new Light(.005, .004, 10)) && new Light(0, 0, 10).looksLike(new Light(.005, .004, 10)));
        assertFalse(new Light(.4, .08, 120).looksLike(new Light(.4, .08, 130)));
        assertTrue(new Light(.4, .08, 359).looksLike(new Light(.4, .08, 2)));
    }

    @Test public void zoomFollowsTravel() {
        long min = 60_000;
        Zoom.Fix now = new Zoom.Fix(100 * min, LAT, LON);
        double tenMiles = 10 * Zoom.MILE / 111195;
        assertEquals(Zoom.NEAREST, Zoom.radius(Collections.emptyList(), now), 0);
        assertEquals(Zoom.NEAREST, Zoom.radius(Arrays.asList(new Zoom.Fix(70 * min, LAT, LON + .001)), now), 0);
        assertEquals(10 * Zoom.MILE, Zoom.radius(Arrays.asList(new Zoom.Fix(40 * min, LAT + tenMiles, LON)), now), 50);
        assertEquals(Zoom.NEAREST, Zoom.radius(Arrays.asList(new Zoom.Fix(20 * min, LAT + tenMiles, LON)), now), 0);
        assertEquals(Zoom.WIDEST, Zoom.radius(Arrays.asList(new Zoom.Fix(70 * min, 38.9, -77)), now), 0);
    }

    @Test public void tilesCoverScreen() {
        double[][] places = {{LAT, LON}, {64.1, -21.9}, {-16.8, 179.99}, {1.3, 103.8}};
        for (double[] p : places)
            for (double r : new double[]{Zoom.NEAREST, 2 * Zoom.MILE, 10 * Zoom.MILE, Zoom.WIDEST}) {
                MapView v = new MapView(p[0], p[1], r, 1080, 2400);
                double x0 = 1e9, x1 = -1e9, y0 = 1e9, y1 = -1e9;
                for (MapView.Tile t : v.tiles()) {
                    x0 = Math.min(x0, v.left(t.x));
                    x1 = Math.max(x1, v.left(t.x + 1));
                    y0 = Math.min(y0, v.top(t.y));
                    y1 = Math.max(y1, v.top(t.y + 1));
                }
                assertTrue(x0 <= 0 && y0 <= 0 && x1 >= 1080 && y1 >= 2400);
                assertTrue("tiles: " + v.tiles().size(), v.tiles().size() <= 80);
            }
    }
}
