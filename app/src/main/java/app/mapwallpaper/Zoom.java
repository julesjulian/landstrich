package app.mapwallpaper;

import java.util.List;

/** Picks how much area to show from how far the phone travelled in the last hour. */
final class Zoom {
    static final double MILE = 1609.344;
    /** Radius is half the width of the screen, on the ground, in metres. */
    static final double NEAREST = 1080, WIDEST = 100_000;
    /** Updates are about 30 minutes apart and can run a little late, so look back a bit more than an hour. */
    static final long LOOK_BACK = 70 * 60_000L;

    static final class Fix {
        final long time;
        final double lat, lon;

        Fix(long time, double lat, double lon) {
            this.time = time;
            this.lat = lat;
            this.lon = lon;
        }
    }

    private Zoom() {}

    /** 10 miles between updates gives a 10 mile radius. Staying put gives the neighborhood. */
    static double radius(List<Fix> fixes, Fix now) {
        double far = 0;
        for (Fix f : fixes) if (now.time - f.time <= LOOK_BACK) far = Math.max(far, distance(f, now));
        return Math.max(NEAREST, Math.min(WIDEST, far));
    }

    static double distance(Fix a, Fix b) {
        double la = Math.toRadians(a.lat), lb = Math.toRadians(b.lat), dLon = Math.toRadians(b.lon - a.lon);
        double h = Math.pow(Math.sin((lb - la) / 2), 2) + Math.cos(la) * Math.cos(lb) * Math.pow(Math.sin(dLon / 2), 2);
        return 2 * 6371000 * Math.asin(Math.min(1, Math.sqrt(h)));
    }
}
