package com.fadcam.ui.player.edit;

import java.util.List;
import java.util.Locale;

/**
 * PTK-16 Add music: the music's level over time. Studio's Ducker decides where the voice is and how far the music
 * steps back (a few points); this turns those points into small level steps FFmpeg follows. Pure.
 */
public final class MusicBed {

    /** The voice is measured in slices this long, this many a second. */
    static final int SLICES_A_SECOND = 20;
    private static final double STEP_S = 0.04;

    private MusicBed() {}

    /** The multiplier at {@code t} seconds between points {seconds, multiplier}; the ends hold; no points is 1. */
    public static double at(List<double[]> points, double t) {
        if (points.isEmpty()) return 1;
        if (t <= points.get(0)[0]) return points.get(0)[1];
        for (int i = 1; i < points.size(); i++) {
            double[] a = points.get(i - 1), b = points.get(i);
            if (t <= b[0]) return b[0] - a[0] < 1e-9 ? b[1] : a[1] + (b[1] - a[1]) * (t - a[0]) / (b[0] - a[0]);
        }
        return points.get(points.size() - 1)[1];
    }

    /** asendcmd lines for {@code volume@bed}: {@code level} times the duck, only while it moves. */
    public static String commands(List<double[]> points, double level, double lengthS) {
        StringBuilder b = new StringBuilder();
        double was = -1;
        for (int i = 0; i * STEP_S <= lengthS + STEP_S; i++) {
            double v = level * at(points, i * STEP_S);
            if (was >= 0 && Math.abs(v - was) < 1e-4) continue;
            b.append(String.format(Locale.ROOT, "%.3f volume@bed volume %.4f;%n", i * STEP_S, v).replace("\r", ""));
            was = v;
        }
        return Steer.both(b.toString());
    }

    /** Loudness (RMS) of 16-bit little-endian mono sound, one number for each {@code slice} samples. */
    public static int[] envelope(byte[] pcm, int slice) {
        int n = pcm.length / 2 / slice;
        int[] out = new int[n];
        for (int i = 0; i < n; i++) {
            double e = 0;
            for (int k = 0; k < slice; k++) {
                int at = (i * slice + k) * 2;
                double s = (short) ((pcm[at] & 0xff) | pcm[at + 1] << 8);
                e += s * s;
            }
            out[i] = (int) Math.round(Math.sqrt(e / slice));
        }
        return out;
    }
}
