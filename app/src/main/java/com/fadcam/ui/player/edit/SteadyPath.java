package com.fadcam.ui.player.edit;

import java.io.DataInputStream;
import java.io.EOFException;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * PTK-11 Steady it: from the picture's own movement (see {@link ShakeTracker}) to a calm camera path, and from that
 * to the per-frame shift and turn FFmpeg applies. The camera path is smoothed with a Gaussian; each frame is moved
 * from where the shaking put it to where the calm path says it should be, never further than the trimmed edge
 * allows. Pure Java: the phone and the PC tests run the same maths.
 */
public final class SteadyPath {

    private SteadyPath() {}

    /** Analysis frames are this wide (height keeps the shape, even). */
    public static final int ANALYSE_W = 320;

    public static int analyseH(int w, int h) { return Math.max(2, (int) Math.round(ANALYSE_W * (double) h / w) & ~1); }

    /** Reads grey frames of {@code w}x{@code h} from {@code in} and returns each frame's movement from the one before (first is zero). */
    public static List<double[]> track(InputStream in, int w, int h) throws IOException { return track(in, w, h, null); }

    /** As {@link #track(InputStream, int, int)}, telling {@code frames} each frame count as it goes. */
    public static List<double[]> track(InputStream in, int w, int h, java.util.function.IntConsumer frames) throws IOException {
        DataInputStream d = new DataInputStream(in);
        List<double[]> out = new ArrayList<>();
        byte[] prev = null;
        while (true) {
            byte[] f = new byte[w * h];
            try { d.readFully(f); } catch (EOFException e) { break; }
            double[] m = prev == null ? new double[3] : ShakeTracker.motion(prev, f, w, h);
            // a turn of more than about a degree between two frames is a mis-read, not a hand
            m[2] = Math.max(-0.02, Math.min(0.02, m[2]));
            out.add(m);
            prev = f;
            if (frames != null) frames.accept(out.size());
        }
        return out;
    }

    /**
     * The correction for each frame, in analysis pixels and radians: {dx, dy, turn} to apply so the content sits on
     * the calm path.
     *
     * @param amount    0..1, how calm: the Gaussian spans 0.25 s to 1.25 s of frames
     * @param fps       frames per second
     * @param marginPx  how far a frame may move (the trimmed edge), in analysis pixels
     * @param marginRad how far a frame may turn
     */
    public static double[][] corrections(List<double[]> motion, double amount, double fps, double marginPx, double marginRad) {
        return corrections(motion, amount, fps, marginPx, marginPx, marginRad);
    }

    /** As above with separate sideways and up-down limits (a wide picture has more room sideways). */
    public static double[][] corrections(List<double[]> motion, double amount, double fps, double marginX, double marginY,
                                         double marginRad) {
        int n = motion.size();
        double[][] traj = new double[n][3];
        for (int i = 1; i < n; i++) for (int k = 0; k < 3; k++) traj[i][k] = traj[i - 1][k] + motion.get(i)[k];
        double sigma = Math.max(1, fps * (0.25 + 1.0 * Math.max(0, Math.min(1, amount))));
        int r = (int) Math.ceil(3 * sigma);
        double[] wts = new double[r + 1];
        for (int j = 0; j <= r; j++) wts[j] = Math.exp(-0.5 * j * j / (sigma * sigma));
        double[][] c = new double[n][3];
        for (int i = 0; i < n; i++) {
            for (int k = 0; k < 3; k++) {
                double s = 0, ws = 0;
                for (int j = -r; j <= r; j++) {
                    int q = Math.max(0, Math.min(n - 1, i + j));     // the ends hold still
                    double wj = wts[Math.abs(j)];
                    s += wj * traj[q][k];
                    ws += wj;
                }
                double lim = k == 2 ? marginRad : k == 0 ? marginX : marginY;
                c[i][k] = Math.max(-lim, Math.min(lim, s / ws - traj[i][k]));
            }
        }
        return c;
    }

    /**
     * FFmpeg sendcmd lines that move and turn each frame: {@code rotate@st} turns about the middle, {@code crop@st}
     * picks the window ({@code margin} pixels in from each edge when still).
     *
     * @param times  each frame's time, seconds, in display order
     * @param scale  output pixels per analysis pixel (after the zoom)
     */
    public static String commands(double[] times, double[][] c, double scale, int marginX, int marginY) {
        StringBuilder b = new StringBuilder();
        int n = Math.min(times.length, c.length);
        for (int i = 0; i < n; i++) {
            // a little before the frame, so uneven phone frame times still land on the right frame
            double t = i == 0 ? 0 : (times[i - 1] + times[i]) / 2;
            int x = (int) Math.round(marginX - c[i][0] * scale), y = (int) Math.round(marginY - c[i][1] * scale);
            x = Math.max(0, Math.min(2 * marginX, x));
            y = Math.max(0, Math.min(2 * marginY, y));
            b.append(String.format(Locale.ROOT, "%.4f rotate@st a %.5f, crop@st x %d, crop@st y %d;%n", t, c[i][2], x, y));
        }
        return Steer.both(b.toString());
    }

    /**
     * Everything from the tracked movement to the sendcmd text for a w x h video: the zoom for {@code amount} sets
     * how far a frame may move; a turn is held under about 0.9 degrees.
     */
    public static String plan(List<double[]> motion, double[] times, int w, int h, double amount, double fps) {
        double z = FrameMath.steadyZoom(amount);
        int zw = FrameMath.even(w * z), zh = FrameMath.even(h * z);
        int mx = (zw - w) / 2, my = (zh - h) / 2;
        double scale = zw / (double) ANALYSE_W;
        double[][] c = corrections(motion, amount, fps > 1 ? fps : 30, mx / scale, my / scale, 0.015);
        return commands(times, c, scale, mx, my);
    }

    /** Frame times from ffprobe's "packet=pts_time" lines (decode order), sorted into display order. */
    public static double[] times(String probeOutput) {
        List<Double> t = new ArrayList<>();
        for (String l : (probeOutput == null ? "" : probeOutput).split("[\\s,]+")) {
            try { t.add(Double.parseDouble(l)); } catch (NumberFormatException ignored) { }
        }
        java.util.Collections.sort(t);
        double[] a = new double[t.size()];
        for (int i = 0; i < a.length; i++) a[i] = t.get(i);
        return a;
    }

    /** A file path made safe inside a filter's quoted option. */
    static String escape(String path) {
        return path.replace("\\", "/").replace("'", "\\'").replace(":", "\\:");
    }

    /** The picture filter that applies {@code cmdFile}: zoom by {@code z}, turn, then the moving window of w x h. */
    public static String filter(String cmdFile, int w, int h, double z) {
        int zw = FrameMath.even(w * z), zh = FrameMath.even(h * z);
        return "scale=" + zw + ":" + zh + ",sendcmd=f='" + escape(cmdFile) + "',rotate@st=a=0:c=black,crop@st=w=" + w + ":h=" + h + ":x=" + (zw - w) / 2 + ":y=" + (zh - h) / 2;
    }
}
