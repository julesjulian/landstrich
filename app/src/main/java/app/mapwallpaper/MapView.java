package app.mapwallpaper;

import java.util.ArrayList;
import java.util.List;

/** What part of the world a picture shows, and which tiles cover it. */
final class MapView {
    static final double EARTH = 40075016.686;

    static final class Tile {
        final int z, x, y;

        Tile(int z, int x, int y) {
            this.z = z;
            this.x = x;
            this.y = y;
        }
    }

    final int width, height, zoom;
    /** Metres per pixel on a screen 1080 pixels wide, which is what the line widths are designed for. */
    final double scale;
    private final double centerX, centerY, worldPixels;

    MapView(double lat, double lon, double radius, int width, int height) {
        this.width = width;
        this.height = height;
        double narrow = Math.min(width, height), cos = Math.cos(Math.toRadians(lat));
        scale = radius / 540;
        worldPixels = EARTH * cos / (2 * radius / narrow);
        centerX = (lon + 180) / 360;
        centerY = .5 - Math.log(Math.tan(Math.PI / 4 + Math.toRadians(lat) / 2)) / (2 * Math.PI);
        // Tiles shrink toward the poles, so compare the scales as if at 33 degrees.
        double s = scale * .84 / cos;
        zoom = s <= 4.2 ? 14 : s <= 12 ? 13 : s <= 31 ? 12 : s <= 60 ? 11 : s <= 120 ? 10 : s <= 240 ? 9 : 8;
    }

    double tilePixels() {
        return worldPixels / (1 << zoom);
    }

    /** Left edge of a tile column on the screen. */
    double left(int x) {
        return (x / (double) (1 << zoom) - centerX) * worldPixels + width / 2.0;
    }

    double top(int y) {
        return (y / (double) (1 << zoom) - centerY) * worldPixels + height / 2.0;
    }

    /** Column numbers can lie outside the world near the date line. Wrap them before downloading. */
    List<Tile> tiles() {
        int n = 1 << zoom;
        double w = width / 2.0 / worldPixels, h = height / 2.0 / worldPixels;
        List<Tile> out = new ArrayList<>();
        for (int y = Math.max(0, (int) Math.floor((centerY - h) * n)); y <= Math.min(n - 1, (int) Math.floor((centerY + h) * n)); y++)
            for (int x = (int) Math.floor((centerX - w) * n); x <= (int) Math.floor((centerX + w) * n); x++)
                out.add(new Tile(zoom, x, y));
        return out;
    }
}
