package cc.joycreator.stamp;

import androidx.annotation.NonNull;

import java.util.Locale;

/** A place as walkers' and rescue maps name it: UTM zone, metres east, metres north (Krüger's series on WGS 84). Plain Java. */
public final class MapGrid {

    private static final double A = 6378137.0, F = 1 / 298.257223563, N = F / (2 - F), E = Math.sqrt(F * (2 - F));
    /** Metres to a radian along the meridian, already shrunk by the grid's 0.9996. */
    private static final double RADIUS = 0.9996 * A / (1 + N) * (1 + N * N / 4 + N * N * N * N / 64);
    private static final double[] SERIES = {
            N / 2 - 2 * N * N / 3 + 5 * N * N * N / 16,
            13 * N * N / 48 - 3 * N * N * N / 5,
            61 * N * N * N / 240};

    private MapGrid() { }

    /** {zone, metres east, metres north}, or null nearer the poles than the grid reaches. */
    public static double[] of(double lat, double lon) {
        if (!(lat >= -80 && lat <= 84) || Double.isNaN(lon)) return null;
        lon = lon - 360 * Math.floor((lon + 180) / 360);
        int zone = zone(lat, lon);
        double phi = Math.toRadians(lat), off = Math.toRadians(lon - (6 * zone - 183));
        double sin = Math.sin(phi);
        double t = Math.sinh(atanh(sin) - E * atanh(E * sin));
        double up = Math.atan2(t, Math.cos(off)), side = atanh(Math.sin(off) / Math.hypot(1, t));
        double north = up, east = side;
        for (int j = 1; j <= SERIES.length; j++) {
            north += SERIES[j - 1] * Math.sin(2 * j * up) * Math.cosh(2 * j * side);
            east += SERIES[j - 1] * Math.cos(2 * j * up) * Math.sinh(2 * j * side);
        }
        return new double[]{zone, 500_000 + RADIUS * east, (lat < 0 ? 10_000_000 : 0) + RADIUS * north};
    }

    /** Six degrees each, but for the west of Norway and Svalbard. */
    private static int zone(double lat, double lon) {
        if (lat >= 56 && lat < 64 && lon >= 3 && lon < 12) return 32;
        if (lat >= 72 && lon >= 0 && lon < 42) return lon < 9 ? 31 : lon < 21 ? 33 : lon < 33 ? 35 : 37;
        return (int) Math.floor((lon + 180) / 6) + 1;
    }

    private static double atanh(double x) { return 0.5 * Math.log((1 + x) / (1 - x)); }

    /** "" where there is no grid. */
    @NonNull
    public static String words(double lat, double lon) {
        double[] at = of(lat, lon);
        return at == null ? "" : String.format(Locale.US, "UTM Zone %d%s - %,dm E, %,dm N",
                (int) at[0], lat < 0 ? "S" : "N", Math.round(at[1]), Math.round(at[2]));
    }
}
