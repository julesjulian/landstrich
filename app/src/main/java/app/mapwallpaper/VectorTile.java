package app.mapwallpaper;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** A small reader for Mapbox vector tiles: only lines and polygons, only text attributes. */
final class VectorTile {
    static final int LINE = 2, POLYGON = 3;

    interface Shape {
        void moveTo(float x, float y);
        void lineTo(float x, float y);
        void close();
    }

    static final class Feature {
        int type;
        Map<String, String> tags = new HashMap<>();
        private byte[] data;
        private int from, to;

        String get(String key) {
            String v = tags.get(key);
            return v == null ? "" : v;
        }

        /** Sends the geometry to shape, in tile units. */
        void draw(Shape shape) {
            Reader r = new Reader(data, from, to);
            int x = 0, y = 0;
            while (r.more()) {
                int command = (int) r.varint(), count = command >>> 3;
                command &= 7;
                if (command == 7) {
                    shape.close();
                    continue;
                }
                for (int i = 0; i < count; i++) {
                    x += r.zigzag();
                    y += r.zigzag();
                    if (command == 1) shape.moveTo(x, y);
                    else shape.lineTo(x, y);
                }
            }
        }
    }

    static final class Layer {
        String name = "";
        int extent = 4096;
        final List<Feature> features = new ArrayList<>();
    }

    private VectorTile() {}

    static List<Layer> read(byte[] data) {
        List<Layer> layers = new ArrayList<>();
        Reader r = new Reader(data, 0, data.length);
        while (r.more()) {
            int tag = (int) r.varint();
            if (tag == (3 << 3 | 2)) layers.add(layer(r.sub()));
            else r.skip(tag);
        }
        return layers;
    }

    private static Layer layer(Reader r) {
        Layer layer = new Layer();
        List<String> keys = new ArrayList<>(), values = new ArrayList<>();
        List<Reader> features = new ArrayList<>();
        while (r.more()) {
            int tag = (int) r.varint();
            switch (tag) {
                case 1 << 3 | 2: layer.name = r.text(); break;
                case 2 << 3 | 2: features.add(r.sub()); break;
                case 3 << 3 | 2: keys.add(r.text()); break;
                case 4 << 3 | 2: values.add(value(r.sub())); break;
                case 5 << 3: layer.extent = (int) r.varint(); break;
                default: r.skip(tag);
            }
        }
        for (Reader f : features) {
            Feature feature = new Feature();
            while (f.more()) {
                int tag = (int) f.varint();
                if (tag == (2 << 3 | 2)) {
                    Reader t = f.sub();
                    while (t.more()) {
                        int k = (int) t.varint(), v = (int) t.varint();
                        if (values.get(v) != null) feature.tags.put(keys.get(k), values.get(v));
                    }
                } else if (tag == 3 << 3) {
                    feature.type = (int) f.varint();
                } else if (tag == (4 << 3 | 2)) {
                    Reader g = f.sub();
                    feature.data = g.data;
                    feature.from = g.at;
                    feature.to = g.end;
                } else {
                    f.skip(tag);
                }
            }
            if (feature.data != null && (feature.type == LINE || feature.type == POLYGON)) layer.features.add(feature);
        }
        return layer;
    }

    private static String value(Reader r) {
        String text = null;
        while (r.more()) {
            int tag = (int) r.varint();
            if (tag == (1 << 3 | 2)) text = r.text();
            else r.skip(tag);
        }
        return text;
    }

    private static final class Reader {
        final byte[] data;
        final int end;
        int at;

        Reader(byte[] data, int from, int to) {
            this.data = data;
            this.at = from;
            this.end = to;
        }

        boolean more() {
            return at < end;
        }

        long varint() {
            long v = 0;
            for (int shift = 0; shift < 64; shift += 7) {
                byte b = data[at++];
                v |= (long) (b & 127) << shift;
                if (b >= 0) return v;
            }
            throw new IllegalArgumentException("bad varint");
        }

        int zigzag() {
            int v = (int) varint();
            return v >>> 1 ^ -(v & 1);
        }

        Reader sub() {
            int length = (int) varint(), from = at;
            if (length < 0 || length > end - at) throw new IllegalArgumentException("bad length");
            at += length;
            return new Reader(data, from, at);
        }

        String text() {
            Reader s = sub();
            return new String(data, s.at, s.end - s.at, StandardCharsets.UTF_8);
        }

        void skip(int tag) {
            switch (tag & 7) {
                case 0: varint(); break;
                case 1: at += 8; break;
                case 2: sub(); break;
                case 5: at += 4; break;
                default: throw new IllegalArgumentException("bad field");
            }
        }
    }
}
