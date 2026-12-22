package com.fadcam.ui.player.edit;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * PTK-18 Blur faces: the faces found in each frame become up to {@link #MAX_FACES} square blur windows that follow
 * them. A window holds through a missed look ({@link #HOLD_S}) and covers a face a moment before it is first seen, so a
 * face is never uncovered by a detector's blink; it parks off the picture once its face has really gone. FFmpeg crops
 * each window out, blurs it and lays it back, moved every frame by sendcmd. Pure.
 */
public final class FaceBlur {

    public static final int MAX_FACES = 4;
    /** A window stays this long (seconds) after its face was last seen. */
    static final double HOLD_S = 0.6;
    /** A window appears this long (seconds) before its face is first seen. */
    static final double LEAD_S = 0.25;
    /** A window is this much bigger than the face box (forehead to chin, ear to ear). */
    static final double GROW = 1.4;

    private FaceBlur() {}

    /** One analysed frame: its time and the face boxes found in it, {x0, y0, x1, y1} in picture pixels. */
    public static final class Frame {
        public final double t;
        public final List<double[]> boxes;

        public Frame(double t, List<double[]> boxes) {
            this.t = t;
            this.boxes = boxes == null ? new ArrayList<>() : boxes;
        }
    }

    /** The windows: {@code size[k]} is window k's side; {@code xy[k][frame]} = {x, y, shown 0/1}. */
    public static final class Plan {
        public final double[] times;
        public final int[] size;
        public final int[][][] xy;

        Plan(double[] times, int[] size, int[][][] xy) {
            this.times = times;
            this.size = size;
            this.xy = xy;
        }

        public int faces() { return size.length; }
    }

    /** Matches faces frame to frame (nearest centre), then places each window. */
    public static Plan plan(List<Frame> frames, int w, int h) {
        int n = frames.size();
        double[] times = new double[n];
        for (int i = 0; i < n; i++) times[i] = frames.get(i).t;
        // tracks: each a centre and side per frame (NaN where not seen)
        List<double[][]> tracks = new ArrayList<>();
        List<double[]> last = new ArrayList<>();      // {cx, cy, side, lastSeenT}
        for (int i = 0; i < n; i++) {
            List<double[]> boxes = biggest(frames.get(i).boxes, MAX_FACES);
            boolean[] taken = new boolean[tracks.size()];
            for (double[] b : boxes) {
                double cx = (b[0] + b[2]) / 2, cy = (b[1] + b[3]) / 2, side = Math.max(b[2] - b[0], b[3] - b[1]);
                int best = -1;
                double bestD = Double.MAX_VALUE;
                for (int k = 0; k < tracks.size(); k++) {
                    if (taken[k]) continue;
                    double[] l = last.get(k);
                    double d = Math.hypot(cx - l[0], cy - l[1]);
                    if (d < Math.max(l[2], side) * 1.2 && times[i] - l[3] <= HOLD_S * 2 && d < bestD) { bestD = d; best = k; }
                }
                if (best < 0) {
                    if (tracks.size() >= MAX_FACES) continue;
                    double[][] tr = new double[n][];
                    tracks.add(tr);
                    last.add(new double[4]);
                    boolean[] grown = new boolean[tracks.size()];
                    System.arraycopy(taken, 0, grown, 0, taken.length);
                    taken = grown;
                    best = tracks.size() - 1;
                }
                taken[best] = true;
                tracks.get(best)[i] = new double[]{cx, cy, side};
                last.set(best, new double[]{cx, cy, side, times[i]});
            }
        }
        int m = tracks.size();
        int[] size = new int[m];
        int[][][] xy = new int[m][n][3];
        for (int k = 0; k < m; k++) {
            double[][] tr = tracks.get(k);
            double big = 0;
            for (double[] s : tr) if (s != null) big = Math.max(big, s[2]);
            size[k] = Math.max(16, FrameMath.even(Math.min(Math.min(w, h), big * GROW)));
            for (int i = 0; i < n; i++) {
                double[] at = nearest(tr, times, i);
                if (at == null) { xy[k][i] = new int[]{0, 0, 0}; continue; }
                int x = (int) Math.round(Math.max(0, Math.min(w - size[k], at[0] - size[k] / 2.0)));
                // the face box's middle sits a little above the head's middle: forehead and hair count too
                int y = (int) Math.round(Math.max(0, Math.min(h - size[k], at[1] - size[k] / 2.0)));
                xy[k][i] = new int[]{x, y, 1};
            }
        }
        return new Plan(times, size, xy);
    }

    /** The face seen at frame i, or the nearest sighting within the hold (after) or the lead (before); else null. */
    private static double[] nearest(double[][] tr, double[] times, int i) {
        if (tr[i] != null) return tr[i];
        for (int j = i - 1; j >= 0 && times[i] - times[j] <= HOLD_S; j--) if (tr[j] != null) return tr[j];
        for (int j = i + 1; j < tr.length && times[j] - times[i] <= LEAD_S; j++) if (tr[j] != null) return tr[j];
        return null;
    }

    private static List<double[]> biggest(List<double[]> boxes, int max) {
        List<double[]> out = new ArrayList<>(boxes);
        out.sort((a, b) -> Double.compare((b[2] - b[0]) * (b[3] - b[1]), (a[2] - a[0]) * (a[3] - a[1])));
        return out.size() > max ? new ArrayList<>(out.subList(0, max)) : out;
    }

    /** sendcmd lines, a little before each frame, only when a window moved; a hidden window is laid just off the picture. */
    public static String commands(Plan p, int w) {
        StringBuilder b = new StringBuilder();
        int n = p.times.length;
        int[][] was = new int[p.faces()][];
        for (int i = 0; i < n; i++) {
            StringBuilder line = new StringBuilder();
            for (int k = 0; k < p.faces(); k++) {
                int[] at = p.xy[k][i];
                if (was[k] != null && was[k][0] == at[0] && was[k][1] == at[1] && was[k][2] == at[2]) continue;
                if (line.length() > 0) line.append(", ");
                line.append(String.format(Locale.ROOT, "crop@fb%d x %d, crop@fb%d y %d, overlay@fo%d x %d, overlay@fo%d y %d",
                        k, at[0], k, at[1], k, at[2] == 1 ? at[0] : w + 2, k, at[1]));
                was[k] = at;
            }
            if (line.length() == 0) continue;
            double t = i == 0 ? 0 : (p.times[i - 1] + p.times[i]) / 2;
            b.append(String.format(Locale.ROOT, "%.4f ", t)).append(line).append(";\n");
        }
        return Steer.both(b.toString());
    }

    /** One picture filter: split, crop and blur each window, lay each back where its face is. {@code strength} 0..1. */
    public static String filter(String cmdFile, Plan p, double strength) {
        int m = p.faces();
        StringBuilder b = new StringBuilder("sendcmd=f=").append(EditRecipe.filterPath(cmdFile)).append(",split=").append(m + 1).append("[fbm]");
        for (int k = 0; k < m; k++) b.append("[fbc").append(k).append(']');
        b.append(';');
        double s = Math.max(0.2, Math.min(1, strength));
        for (int k = 0; k < m; k++) {
            int side = p.size[k];
            int r = Math.max(2, Math.min(side / 2 - 1, (int) Math.round(side * s / 6)));
            b.append("[fbc").append(k).append("]crop@fb").append(k).append("=w=").append(side).append(":h=").append(side)
                    .append(":x=0:y=0,boxblur=").append(r).append(":3[fbb").append(k).append("];");
        }
        String base = "fbm";
        for (int k = 0; k < m; k++) {
            b.append('[').append(base).append("][fbb").append(k).append("]overlay@fo").append(k).append("=x=-").append(p.size[k] + 2)
                    .append(":y=0:eval=frame");
            if (k < m - 1) {
                base = "fbo" + k;
                b.append('[').append(base).append("];");
            }
        }
        return b.toString();
    }
}
