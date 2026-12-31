package app.mapwallpaper;

import android.graphics.Bitmap;

import org.junit.Assume;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;

import java.io.File;
import java.io.FileOutputStream;
import java.util.List;

/**
 * Draws real maps with Android's own graphics code, for looking at. Needs the network. Run with
 * -Dmap.out=folder -Dmap.jobs=name,lat,lon,radiusMiles,shade,palette;... where shade is a number
 * from 0 to 1, or a UTC time such as 2026-12-29T22:30:00Z to light the map as the app would
 */
@RunWith(RobolectricTestRunner.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = 36)
public class PaintTest {
    @Test public void paint() throws Exception {
        String out = System.getProperty("map.out");
        Assume.assumeNotNull(out);
        for (String job : System.getProperty("map.jobs").split(";")) {
            String[] j = job.split(",");
            long t0 = System.currentTimeMillis();
            MapView view = new MapView(Double.parseDouble(j[1]), Double.parseDouble(j[2]), Double.parseDouble(j[3]) * Zoom.MILE, 1080, 2400);
            List<MapView.Tile> tiles = view.tiles();
            List<byte[]> data = new TileStore(new File(out, "tiles")).get(tiles, 60_000);
            long bytes = 0, t1 = System.currentTimeMillis();
            for (byte[] b : data) bytes += b.length;
            MapPainter painter = new MapPainter(view);
            for (int i = 0; i < tiles.size(); i++) painter.add(tiles.get(i), data.get(i));
            Bitmap b = painter.paint(Palette.byId(j.length > 5 ? j[5] : ""), j[4].contains("T")
                    ? Light.at(java.time.Instant.parse(j[4]).toEpochMilli(), Double.parseDouble(j[1]), Double.parseDouble(j[2]), .08)
                    : new Light(Double.parseDouble(j[4]), 0, 0));
            long t2 = System.currentTimeMillis();
            try (FileOutputStream f = new FileOutputStream(new File(out, j[0] + ".png"))) {
                b.compress(Bitmap.CompressFormat.PNG, 100, f);
            }
            System.out.println(j[0] + ": zoom " + view.zoom + ", " + tiles.size() + " tiles, " + bytes / 1024 + " KB unzipped, load "
                    + (t1 - t0) + " ms, draw " + (t2 - t1) + " ms, light " + MapWallpaper.isLight(b));
        }
    }
}
