package com.fadcam.ui.player.edit;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

/**
 * Keeps some stretches of a file and closes up the rest, in one FFmpeg pass with no buffering (PTK-3 cut out a bit,
 * PTK-4 the silences): {@code select} drops the frames outside, and {@code setpts} moves each kept frame back by the
 * gaps before it, so the timing stays exact even for a phone's uneven frame times. Pure.
 */
public final class KeepCut {

    private KeepCut() {}

    /** Ranges in seconds, sorted, merged where they touch, clamped to [0, length]; slivers under 40 ms dropped. */
    public static List<double[]> tidy(List<double[]> ranges, double length) {
        List<double[]> s = new ArrayList<>();
        for (double[] r : ranges) {
            double a = Math.max(0, Math.min(length, Math.min(r[0], r[1])));
            double b = Math.max(0, Math.min(length, Math.max(r[0], r[1])));
            if (b - a >= 0.04) s.add(new double[]{a, b});
        }
        Collections.sort(s, (x, y) -> Double.compare(x[0], y[0]));
        List<double[]> out = new ArrayList<>();
        for (double[] r : s) {
            double[] last = out.isEmpty() ? null : out.get(out.size() - 1);
            if (last != null && r[0] <= last[1] + 0.001) last[1] = Math.max(last[1], r[1]);
            else out.add(r);
        }
        return out;
    }

    /** The stretches kept when {@code from}..{@code to} is cut out of a file {@code length} seconds long. */
    public static List<double[]> without(double from, double to, double length) {
        List<double[]> keep = new ArrayList<>();
        keep.add(new double[]{0, Math.min(from, to)});
        keep.add(new double[]{Math.max(from, to), length});
        return tidy(keep, length);
    }

    /** Seconds kept in all. */
    public static double kept(List<double[]> keep) {
        double t = 0;
        for (double[] r : keep) t += r[1] - r[0];
        return t;
    }

    /** {@code select='between(t,a,b)+...'} (or {@code aselect} for sound). */
    static String select(List<double[]> keep, boolean sound) {
        StringBuilder b = new StringBuilder(sound ? "aselect='" : "select='");
        for (int i = 0; i < keep.size(); i++) {
            if (i > 0) b.append('+');
            b.append("between(t,").append(n(keep.get(i)[0])).append(',').append(n(keep.get(i)[1])).append(')');
        }
        return b.append('\'').toString();
    }

    /** {@code setpts='PTS-STARTPTS-(gap1*gte(T,end1)+...)/TB'}: each kept frame moves back by the gaps before it. */
    static String retime(List<double[]> keep, boolean sound) {
        StringBuilder b = new StringBuilder(sound ? "asetpts='PTS-STARTPTS" : "setpts='PTS-STARTPTS");
        if (keep.size() > 1) {
            b.append("-(");
            for (int i = 1; i < keep.size(); i++) {
                if (i > 1) b.append('+');
                double gap = keep.get(i)[0] - keep.get(i - 1)[1];
                b.append(n(gap)).append("*gte(T,").append(n(keep.get(i)[0])).append(')');
            }
            b.append(")/TB");
        }
        return b.append('\'').toString();
    }

    /** The picture's filters for these stretches. */
    public static String video(List<double[]> keep) { return select(keep, false) + "," + retime(keep, false); }

    /** The sound's filters for these stretches. */
    public static String audio(List<double[]> keep) { return select(keep, true) + "," + retime(keep, true); }

    static String n(double v) { return String.format(Locale.ROOT, "%.3f", v); }
}
