package com.fadcam.ui.player.edit;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;

/**
 * PTK-12 Lock on my eyes and PTK-13 Crop follows the face: from where the eyes were seen (a face tracker's samples,
 * some frames without a face) to the per-frame FFmpeg commands. Pure Java, so the PC tests run the same maths.
 * <ul>
 *   <li><b>Lock</b>: every frame is moved and turned so the point between the eyes stays where it usually sits and
 *       the eye line keeps its usual tilt; the picture is zoomed so the moving window rarely shows an edge.</li>
 *   <li><b>Follow</b>: a fixed crop (9:16 or 1:1) glides after the face like a calm camera operator, never past the
 *       picture's edge.</li>
 * </ul>
 * Coordinates are in the picture's own pixels (w x h); times in seconds.
 */
public final class FacePath {

    private FacePath() {}

    /** Lock on my eyes smooths the tracked eyes this little (seconds): enough to calm a tracker's flicker, not a hand. */
    public static final double LOCK_SMOOTH_S = 0.02;
    /** Crop follows the face glides this calmly (seconds). */
    public static final double FOLLOW_CALM_S = 0.4;

    /** One look at the face: when, and where the eyes were (null eyes = no face that time). */
    public static final class Sample {
        public final double t;
        public final double[] eyes;    // {leftX, leftY, rightX, rightY} in pixels, or null

        public Sample(double t, double[] eyes) { this.t = t; this.eyes = eyes; }
    }

    /**
     * Each frame's eyes as {midX, midY, angle}: seen samples interpolated to the frame times, the ends held, then
     * lightly smoothed over {@code sigmaS} seconds. Null when no face was seen at all.
     */
    public static double[][] eyesAt(List<Sample> samples, double[] times, double sigmaS) {
        List<double[]> seen = new ArrayList<>();         // {t, midX, midY, angle}
        for (Sample s : samples) {
            if (s.eyes == null) continue;
            double[] e = s.eyes;
            seen.add(new double[]{s.t, (e[0] + e[2]) / 2, (e[1] + e[3]) / 2, Math.atan2(e[3] - e[1], e[2] - e[0])});
        }
        if (seen.isEmpty() || times.length == 0) return null;
        int n = times.length;
        double[][] raw = new double[n][3];
        int j = 0;
        for (int i = 0; i < n; i++) {
            double t = times[i];
            while (j + 1 < seen.size() && seen.get(j + 1)[0] <= t) j++;
            double[] a = seen.get(j), b = j + 1 < seen.size() ? seen.get(j + 1) : a;
            double u = t <= a[0] || b == a ? 0 : Math.min(1, (t - a[0]) / (b[0] - a[0]));
            if (t < seen.get(0)[0]) { a = b = seen.get(0); u = 0; }
            for (int k = 0; k < 3; k++) raw[i][k] = a[k + 1] + (b[k + 1] - a[k + 1]) * u;
        }
        double fps = n > 1 ? (n - 1) / Math.max(1e-3, times[n - 1] - times[0]) : 30;
        return smooth(raw, fps * sigmaS);
    }

    /** Gaussian over frames (sigma in frames), the ends held. */
    static double[][] smooth(double[][] v, double sigma) {
        if (sigma < 0.3) return v;
        int n = v.length, r = (int) Math.ceil(3 * sigma);
        double[] w = new double[r + 1];
        for (int j = 0; j <= r; j++) w[j] = Math.exp(-0.5 * j * j / (sigma * sigma));
        double[][] o = new double[n][v[0].length];
        for (int i = 0; i < n; i++) {
            for (int k = 0; k < v[0].length; k++) {
                double s = 0, ws = 0;
                for (int d = -r; d <= r; d++) {
                    int q = Math.max(0, Math.min(n - 1, i + d));
                    s += w[Math.abs(d)] * v[q][k];
                    ws += w[Math.abs(d)];
                }
                o[i][k] = s / ws;
            }
        }
        return o;
    }

    private static double median(double[] a) {
        double[] c = a.clone();
        Arrays.sort(c);
        return c[c.length / 2];
    }

    // ── Lock on my eyes ──

    /** How far in Lock on my eyes zooms: 15% at the least, 60% at the most (more zoom, more room to follow). */
    public static double lockZoom(double amount) { return 1.15 + 0.45 * Math.max(0, Math.min(1, amount)); }

    /**
     * Lock on my eyes: for each frame, {dx, dy, turn} in picture pixels (after the zoom, about the middle) that put
     * the eyes back on their usual spot and tilt, each limited to the room the zoom leaves.
     */
    public static double[][] lock(double[][] eyes, int w, int h, double z) {
        int n = eyes.length;
        double[] xs = new double[n], ys = new double[n], as = new double[n];
        for (int i = 0; i < n; i++) { xs[i] = eyes[i][0]; ys[i] = eyes[i][1]; as[i] = eyes[i][2]; }
        double tx = median(xs), ty = median(ys), ta = median(as);
        double cx = w / 2.0, cy = h / 2.0;
        double[][] c = new double[n][3];
        for (int i = 0; i < n; i++) {
            double turn = Math.max(-0.17, Math.min(0.17, ta - as[i]));     // at most about 10 degrees
            // the eyes after turning about the middle (zoomed coordinates: everything times z about the middle)
            double ex = (xs[i] - cx) * z, ey = (ys[i] - cy) * z;
            double rx = ex * Math.cos(turn) - ey * Math.sin(turn), ry = ex * Math.sin(turn) + ey * Math.cos(turn);
            double dx = (tx - cx) * z - rx, dy = (ty - cy) * z - ry;
            // as much of the move as keeps the window's corners inside the turned, zoomed picture
            double zw = w * z, zh = h * z;
            if (!fits(0, 0, turn, w, h, zw, zh)) turn = shrinkTurn(turn, w, h, zw, zh);
            double lo = 0, hi = 1;
            if (fits(dx, dy, turn, w, h, zw, zh)) lo = 1;
            else for (int k = 0; k < 20; k++) { double m = (lo + hi) / 2; if (fits(dx * m, dy * m, turn, w, h, zw, zh)) lo = m; else hi = m; }
            c[i][0] = dx * lo;
            c[i][1] = dy * lo;
            c[i][2] = turn;
        }
        return c;
    }

    /** Whether a w x h window moved by (dx, dy) shows only picture once the zw x zh picture is turned by {@code turn}. */
    static boolean fits(double dx, double dy, double turn, int w, int h, double zw, double zh) {
        double cos = Math.cos(turn), sin = Math.sin(turn);
        for (int sx = -1; sx <= 1; sx += 2) for (int sy = -1; sy <= 1; sy += 2) {
            double px = -dx + sx * w / 2.0, py = -dy + sy * h / 2.0;
            // back through the turn to the picture as it was
            double ux = px * cos + py * sin, uy = -px * sin + py * cos;
            if (Math.abs(ux) > zw / 2 + 1e-6 || Math.abs(uy) > zh / 2 + 1e-6) return false;
        }
        return true;
    }

    private static double shrinkTurn(double turn, int w, int h, double zw, double zh) {
        double lo = 0, hi = 1;
        for (int k = 0; k < 20; k++) { double m = (lo + hi) / 2; if (fits(0, 0, turn * m, w, h, zw, zh)) lo = m; else hi = m; }
        return turn * lo;
    }

    // ── Crop follows the face ──

    /**
     * Crop follows the face: each frame's crop corner {x, y} for a cw x ch window that keeps the face (a little
     * below the eyes) in the middle, as calm as a camera operator ({@code calmS} seconds of smoothing) and never past
     * the picture's edge.
     */
    public static int[][] follow(double[][] eyes, int w, int h, int cw, int ch, double calmS, double fps) {
        int n = eyes.length;
        double[][] want = new double[n][2];
        for (int i = 0; i < n; i++) {
            want[i][0] = eyes[i][0] - cw / 2.0;
            // eyes sit about 40% down a well-framed head-and-shoulders shot
            want[i][1] = eyes[i][1] - ch * 0.4;
        }
        double[][] s = smooth(want, Math.max(0, calmS * fps));
        int[][] o = new int[n][2];
        for (int i = 0; i < n; i++) {
            o[i][0] = (int) Math.round(Math.max(0, Math.min(w - cw, s[i][0])));
            o[i][1] = (int) Math.round(Math.max(0, Math.min(h - ch, s[i][1])));
        }
        return o;
    }

    /** sendcmd lines that move a fixed {@code crop@ff} window, a little before each frame. */
    public static String followCommands(double[] times, int[][] xy) {
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < Math.min(times.length, xy.length); i++) {
            double t = i == 0 ? 0 : (times[i - 1] + times[i]) / 2;
            b.append(String.format(Locale.ROOT, "%.4f crop@ff x %d, crop@ff y %d;%n", t, xy[i][0], xy[i][1]));
        }
        return Steer.both(b.toString());
    }

    /** The picture filter for Crop follows the face. */
    public static String followFilter(String cmdFile, int cw, int ch, int x0, int y0) {
        return "sendcmd=f='" + SteadyPath.escape(cmdFile) + "',crop@ff=w=" + cw + ":h=" + ch + ":x=" + x0 + ":y=" + y0;
    }
}
