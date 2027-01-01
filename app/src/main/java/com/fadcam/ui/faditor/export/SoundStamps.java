package com.fadcam.ui.faditor.export;

import androidx.annotation.NonNull;

import java.util.Arrays;

/**
 * When each piece of a film's sound is really heard (STU-bunchcut). Our recorders from before 2026-12-24 read the microphone in large
 * blocks (cameras 32 pieces, 64 with one channel; screen and webcam 8) and every piece of a block was stamped the moment the block was handed over: a bunch
 * within a few ms, then a jump. Only the first of a bunch has its right time. Whoever goes by the stamps throws the whole bunch away
 * at a cut, and the clip's voice runs up to that much ahead of the picture.
 *
 * <p>A bunch is no hole and a hole no bunch: a film is taken for bunched only when nearly all of it is, in runs of one length, whose own
 * sound fills the jump to the next. What is still open then is a true hole and stays open, for {@link SoundHoles}. The times of any
 * other film come back as they are.</p>
 */
final class SoundStamps {
    private static final int SAMPLES = 1024, LEAST_RUNS = 4, LEAST_LONG = 4;

    private SoundStamps() { }

    /**
     * @param pts the start of every 1024-sample piece by the file, us, in order
     * @return the same array when the film is not bunched; else a new one, each time no earlier than the file's
     */
    @NonNull
    static long[] right(@NonNull long[] pts, int rate) {
        int n = pts.length;
        if (n < LEAST_RUNS * LEAST_LONG || rate <= 0) return pts;
        double one = SAMPLES * 1e6 / rate;
        int[] run = new int[n + 1];     // where each run begins, and the end
        int runs = 0;
        for (int k = 0; k < n; k++) if (k == 0 || pts[k] - pts[k - 1] >= one / 2) run[runs++] = k;
        run[runs] = n;
        if (!bunched(pts, run, runs, one)) return pts;
        long[] right = pts.clone();
        for (int r = 0; r < runs; r++) {
            int from = run[r], to = run[r + 1];
            double apart = to < n ? Math.min(one, (pts[to] - pts[from]) / (double) (to - from)) : one;
            for (int k = from + 1; k < to; k++) right[k] = Math.max(pts[k], pts[from] + Math.round((k - from) * apart));
        }
        return right;
    }

    private static boolean bunched(long[] pts, int[] run, int runs, double one) {
        int m = runs - 2;       // the first and the last may be cut short
        if (m < LEAST_RUNS) return false;
        int[] length = new int[m];
        double[] filled = new double[m];
        int pieces = 0, inLong = 0;
        for (int i = 0; i < m; i++) {
            int from = run[i + 1], to = run[i + 2];
            length[i] = to - from;
            filled[i] = (to - from) * one / (pts[to] - pts[from]);
            pieces += length[i];
            if (length[i] >= LEAST_LONG) inLong += length[i];
        }
        if (inLong < 0.9 * pieces) return false;
        int[] byLength = length.clone();
        Arrays.sort(byLength);
        int usual = byLength[m / 2], alike = 0;
        // Only runs as long as our recorders' blocks were: a film from elsewhere with a pattern of its own stays as it is.
        if (Math.abs(usual - 8) > 1 && Math.abs(usual - 32) > 1 && Math.abs(usual - 64) > 1) return false;
        for (int l : length) if (Math.abs(l - usual) <= 1) alike++;
        if (alike < 0.8 * m) return false;
        Arrays.sort(filled);
        return Math.abs(filled[m / 2] - 1) <= 0.1;
    }
}
