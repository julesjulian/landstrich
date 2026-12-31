package app.mapwallpaper;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/** Draws the map from vector tiles in the OpenMapTiles schema. Add every tile, then call paint once. */
final class MapPainter {
    /** The four scales the look was designed at, in metres per pixel. Widths in between are blended. */
    private static final double[] SCALES = {2, 6.2, 29.8, 185.2};

    // Line widths in pixels at those scales, thinnest road first, which is also the drawing order.
    private static final String[] ROADS = {"path", "track", "service", "minor", "tertiary", "secondary", "primary", "trunk", "motorway"};
    private static final double[][] ROAD_WIDTHS = {{1.6, .8, 0, 0}, {2, .8, 0, 0}, {3.2, .5, 0, 0}, {8.5, 2.4, .35, 0}, {13, 5, .9, 0},
            {16, 7, 1.7, .45}, {19, 8.5, 2.8, 1.3}, {19, 9.5, 3.6, 2.4}, {24, 13, 6.5, 4.6}};
    private static final int FIRST_CASED = 3, FIRST_MEDIUM = 4, FIRST_MAJOR = 6;
    private static final double[] CASING = {4, 2.4, 1.6, 1.2}, STREAM = {3, 1.6, .7, 0}, RIVER = {8, 5, 2.4, .8}, RAIL = {3, 1.8, 0, 0};

    private static final List<String> PARKS = Arrays.asList("park", "garden", "nature_reserve", "village_green");
    private static final List<String> GREEN_USES = Arrays.asList("cemetery", "school", "university", "college", "kindergarten", "pitch", "playground");

    private final MapView view;
    private final List<Path> grass = new ArrayList<>(), park = new ArrayList<>(), wood = new ArrayList<>(),
            water = new ArrayList<>(), streams = new ArrayList<>(), rivers = new ArrayList<>(),
            buildings = new ArrayList<>(), rails = new ArrayList<>();
    private final List<List<Path>> roads = new ArrayList<>();

    MapPainter(MapView view) {
        this.view = view;
        for (String ignored : ROADS) roads.add(new ArrayList<>());
    }

    void add(MapView.Tile tile, byte[] data) {
        for (VectorTile.Layer layer : VectorTile.read(data)) {
            PathShape shape = new PathShape(view.left(tile.x), view.top(tile.y), view.tilePixels() / layer.extent);
            for (VectorTile.Feature f : layer.features) {
                List<Path> target = f.type == VectorTile.POLYGON ? area(layer.name, f) : line(layer.name, f);
                if (target == null) continue;
                shape.path = new Path();
                shape.path.setFillType(Path.FillType.EVEN_ODD);
                f.draw(shape);
                target.add(shape.path);
            }
        }
    }

    private List<Path> area(String layer, VectorTile.Feature f) {
        String kind = f.get("class");
        switch (layer) {
            case "landcover":
                if (kind.equals("wood")) return wood;
                if (kind.equals("grass")) return PARKS.contains(f.get("subclass")) ? park : grass;
                return null;
            case "landuse":
                return GREEN_USES.contains(kind) ? grass : null;
            case "park":
                return kind.equals("national_park") || kind.equals("nature_reserve") ? park : null;
            case "water":
                return kind.equals("swimming_pool") ? null : water;
            case "building":
                return view.zoom == 14 ? buildings : null;
            default:
                return null;
        }
    }

    private List<Path> line(String layer, VectorTile.Feature f) {
        String kind = f.get("class");
        if (layer.equals("waterway")) {
            if (f.get("brunnel").equals("tunnel")) return null;
            return kind.equals("river") ? rivers : kind.equals("stream") || kind.equals("canal") ? streams : null;
        }
        if (!layer.equals("transportation")) return null;
        if (kind.equals("rail")) return f.get("subclass").equals("rail") && f.get("service").isEmpty() ? rails : null;
        int i = Arrays.asList(ROADS).indexOf(kind);
        return i < 0 || f.get("subclass").equals("platform") ? null : roads.get(i);
    }

    Bitmap paint(Palette palette, Light light) {
        Bitmap bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(bitmap);
        if (light.glow == 0) draw(canvas, palette.at(light.shade));
        else light.blend(canvas, view.width, view.height, stop -> draw(canvas, palette.at(stop / (double) Palette.LAST)));
        return bitmap;
    }

    private void draw(Canvas canvas, int[] color) {
        canvas.drawColor(color[Palette.GROUND]);

        fill(canvas, grass, color[Palette.GRASS]);
        fill(canvas, park, color[Palette.PARK]);
        fill(canvas, wood, color[Palette.WOOD]);
        fill(canvas, water, color[Palette.WATER]);
        stroke(canvas, streams, color[Palette.WATER], width(STREAM));
        stroke(canvas, rivers, color[Palette.WATER], width(RIVER));
        fill(canvas, buildings, color[Palette.BUILDING]);
        stroke(canvas, rails, color[Palette.RAIL], width(RAIL));

        for (int i = FIRST_CASED; i < ROADS.length; i++) {
            double w = width(ROAD_WIDTHS[i]);
            if (w > 2) stroke(canvas, roads.get(i), color[i >= FIRST_MAJOR ? Palette.MAJOR_CASE : Palette.CASE], w + width(CASING));
        }
        for (int i = 0; i < ROADS.length; i++) {
            int c = i >= FIRST_MAJOR ? Palette.MAJOR : i >= FIRST_MEDIUM ? Palette.ROAD : i == 0 || i == 1 ? Palette.PATH : Palette.MINOR;
            stroke(canvas, roads.get(i), color[c], width(ROAD_WIDTHS[i]));
        }
    }

    /** Width for this view's scale, for a screen 1080 pixels wide. */
    private double width(double[] widths) {
        double s = Math.log(view.scale);
        int last = SCALES.length - 1;
        if (view.scale <= SCALES[0]) return widths[0];
        if (view.scale >= SCALES[last]) return widths[last];
        int i = 0;
        while (view.scale > SCALES[i + 1]) i++;
        double a = Math.log(SCALES[i]), b = Math.log(SCALES[i + 1]);
        return widths[i] + (widths[i + 1] - widths[i]) * (s - a) / (b - a);
    }

    private static void fill(Canvas canvas, List<Path> paths, int color) {
        Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        paint.setColor(color);
        for (Path p : paths) canvas.drawPath(p, paint);
    }

    private void stroke(Canvas canvas, List<Path> paths, int color, double width) {
        if (width < .2) return;
        Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeCap(Paint.Cap.ROUND);
        paint.setStrokeJoin(Paint.Join.ROUND);
        paint.setColor(color);
        paint.setStrokeWidth((float) (width * Math.min(view.width, view.height) / 1080));
        for (Path p : paths) canvas.drawPath(p, paint);
    }

    private static final class PathShape implements VectorTile.Shape {
        final double left, top, scale;
        Path path;

        PathShape(double left, double top, double scale) {
            this.left = left;
            this.top = top;
            this.scale = scale;
        }

        @Override public void moveTo(float x, float y) {
            path.moveTo((float) (left + x * scale), (float) (top + y * scale));
        }

        @Override public void lineTo(float x, float y) {
            path.lineTo((float) (left + x * scale), (float) (top + y * scale));
        }

        @Override public void close() {
            path.close();
        }
    }
}
