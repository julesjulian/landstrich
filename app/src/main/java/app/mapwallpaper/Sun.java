package app.mapwallpaper;

/** How high the sun is, and how light the map should be for it. */
final class Sun {
    private Sun() {}

    static double height(long utcMillis, double lat, double lon) {
        return position(utcMillis, lat, lon)[0];
    }

    /** Height above the horizon and direction clockwise from north, in degrees, good to a fraction of a degree. */
    static double[] position(long utcMillis, double lat, double lon) {
        double days = utcMillis / 86400000.0;
        double dayOfYear = 1 + days % 365.2425;                    // 1970 began on day 1
        double b = 2 * Math.PI * (dayOfYear - 81) / 365;
        double equationOfTime = 9.87 * Math.sin(2 * b) - 7.53 * Math.cos(b) - 1.5 * Math.sin(b);
        double declination = Math.toRadians(23.45) * Math.sin(b);
        double utcMinutes = (days - Math.floor(days)) * 1440;
        double hourAngle = Math.toRadians((utcMinutes + 4 * lon + equationOfTime) / 4 - 180);
        double la = Math.toRadians(lat);
        double height = Math.asin(Math.sin(la) * Math.sin(declination)
                + Math.cos(la) * Math.cos(declination) * Math.cos(hourAngle));
        double azimuth = Math.atan2(-Math.cos(declination) * Math.sin(hourAngle),
                Math.sin(declination) * Math.cos(la) - Math.cos(declination) * Math.sin(la) * Math.cos(hourAngle));
        return new double[]{Math.toDegrees(height), (Math.toDegrees(azimuth) + 360) % 360};
    }

    // sun height in degrees, shade
    private static final double[][] CURVE = {{-10, 0}, {-4, .2}, {0, .4}, {8, .68}, {20, .9}, {32, 1}};

    /** 0 is night, 1 is midday. */
    static double shade(double height) {
        return curve(CURVE, height);
    }

    static double curve(double[][] points, double x) {
        if (x <= points[0][0]) return points[0][1];
        for (int i = 1; i < points.length; i++) {
            double[] a = points[i - 1], b = points[i];
            if (x <= b[0]) return a[1] + (b[1] - a[1]) * (x - a[0]) / (b[0] - a[0]);
        }
        return points[points.length - 1][1];
    }
}
