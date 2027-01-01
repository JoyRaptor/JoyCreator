package com.fadcam.ui.faditor.export;

import androidx.annotation.NonNull;

import java.util.Arrays;

/**
 * Where a film's sound has holes: its recorder lost blocks, and the pieces after them kept their right times (STU-exportholes). Our
 * screen recorder of before 12-24 dropped 171 ms each time its encoder was busy. Whoever lays the pieces end to end, as the export,
 * FFmpeg and everything that reads a film's sound in one go do, closes the holes, and the voice runs ahead of the picture from
 * there on. This tells where silence has to stand and how much; {@link HoleFill} lays it.
 *
 * <p>Reckoned from the pieces' times alone. What is no hole: a clock that runs a little slow or fast (a fraction of a ms a piece,
 * {@link ClockFit}'s work); times that are uneven by a few ms (a phone's own camera); pieces stamped many at a time, with a jump
 * between the bunches (our old recorders): of every stretch longer than a bunch the earliest piece counts, and a bunch has one.</p>
 */
public final class SoundHoles {
    /** Less than this missing is left alone: nearly two pieces, heard by nobody against a picture. Small ones add up to it. */
    static final long LEAST_US = 40_000;
    /** A hole is a sudden one: a smaller step from one piece to the next is a clock's, and is never added up. */
    private static final long SUDDEN_US = 12_000;
    /** More pieces than any bunch: the old camera recorder stamped up to 64 at once. */
    static final int BUNCH = 80;
    private static final int SAMPLES = 1024;

    private final long[] pts;
    private final int rate;
    /** The pieces that have silence before them, and how much (us). */
    private final int[] piece;
    private final long[] us;

    private SoundHoles(long[] pts, int rate, int[] piece, long[] us) {
        this.pts = pts;
        this.rate = rate;
        this.piece = piece;
        this.us = us;
    }

    /** @param pts the start of every 1024-sample piece, us, in order */
    @NonNull
    public static SoundHoles in(@NonNull long[] pts, int rate) {
        int n = pts.length, found = 0;
        int[] piece = new int[8];
        long[] us = new long[8];
        if (n < 2 || rate <= 0) return new SoundHoles(pts, Math.max(1, rate), new int[0], new long[0]);
        // How late each piece is against pieces laid end to end, and the least of that from each on through a stretch.
        double one = SAMPLES * 1e6 / rate;
        double[] least = new double[n];
        int[] line = new int[n];      // the pieces that can still be the least, the furthest on first
        int head = 0, tail = 0;
        for (int k = n - 1; k >= 0; k--) {
            double late = pts[k] - k * one;
            while (tail > head && pts[line[tail - 1]] - line[tail - 1] * one >= late) tail--;
            line[tail++] = k;
            while (line[head] >= k + BUNCH) head++;
            least[k] = pts[line[head]] - line[head] * one;
        }
        double owed = 0;
        int since = 0;
        for (int k = 1; k < n; k++) {
            double step = least[k] - least[k - 1];
            if (Math.abs(step) < SUDDEN_US) continue;
            int from = Math.max(since, k - BUNCH);
            since = k;
            // Up: as long a stretch before it as after it, or uneven times would make every hole a little too small.
            if (step > 0) step = least[k] - edge(pts, one, from, k, false);
            if (Math.abs(step) < SUDDEN_US) continue;
            owed += step;             // a step back (pieces that overlap) is counted against the next hole
            if (step < 0 || owed < LEAST_US) continue;
            // The last bunch may be a short one, and then its earliest piece is late by what it lacks; its first piece is not.
            if (k > n - BUNCH && edge(pts, one, k, n, true) - edge(pts, one, Math.max(0, k - BUNCH), k, true) < Math.max(LEAST_US, owed / 2)) continue;
            if (found == piece.length) {
                piece = Arrays.copyOf(piece, found * 2);
                us = Arrays.copyOf(us, found * 2);
            }
            piece[found] = k;
            us[found++] = Math.round(owed);
            owed = 0;
        }
        return new SoundHoles(pts, rate, Arrays.copyOf(piece, found), Arrays.copyOf(us, found));
    }

    /** The least, or the most, that the pieces {@code from} to {@code to} are late. */
    private static double edge(long[] pts, double one, int from, int to, boolean most) {
        double e = pts[from] - from * one;
        for (int k = from + 1; k < to; k++) {
            double late = pts[k] - k * one;
            if (most ? late > e : late < e) e = late;
        }
        return e;
    }
    public boolean none() { return piece.length == 0; }

    public int count() { return piece.length; }

    /** Everything missing in the file, us. */
    public long missingUs() {
        long all = 0;
        for (long l : us) all += l;
        return all;
    }

    /** What to lay into the sound of one clip's piece, in samples of the file's own rate. */
    public static final class Fill {
        /** After how many samples of the piece's own sound each silence comes, and how long it is. */
        final long[] at, length;
        final int rate;
        /**
         * The piece begins in a hole, or before the file's sound does: so much silence comes first. Apart from the others because Media3
         * keeps it by itself for the first clip of a row (by the first piece's time), and only for that one.
         */
        final long lead;

        Fill(long[] at, long[] length, int rate, long lead) {
            this.at = at;
            this.length = length;
            this.rate = rate;
            this.lead = lead;
        }

        public boolean none() { return at.length == 0 && lead == 0; }

        /** All of it, us. */
        long silenceUs() {
            long all = lead;
            for (long l : length) all += l;
            return all * 1_000_000L / rate;
        }
    }

    /**
     * For the piece of a clip from {@code inMs} to {@code outMs} of the file. Counts the samples as the export gets them: a piece of
     * sound that begins before the clip loses what lies before it, by its own time.
     */
    @NonNull
    public Fill of(long inMs, long outMs) {
        long in = inMs * 1000, out = outMs * 1000;
        long[] at = new long[piece.length], length = new long[piece.length];
        long held = 0, lead = 0;
        int n = 0, h = 0;
        boolean begun = false;
        int k = nearly(in);
        while (h < piece.length && piece[h] < k) h++;
        for (; k < pts.length && pts[k] < out; k++) {
            long gone = Math.max(0, in - pts[k]);
            long kept = SAMPLES - Math.min(SAMPLES, (gone * rate + 500_000) / 1_000_000);
            boolean hole = h < piece.length && piece[h] == k;
            if (kept > 0) {
                if (!begun) {
                    // what the clip has of a hole it begins in; a jump between two bunches alone is none
                    long first = Math.max(0, pts[k] - in);
                    first = hole ? Math.min(first, us[h]) : k > 0 ? 0 : first;
                    lead = first < LEAST_US ? 0 : samples(first);
                    begun = true;
                } else if (hole) {
                    at[n] = held;
                    length[n++] = samples(us[h]);
                }
                held += kept;
            }
            if (hole) h++;
        }
        return new Fill(Arrays.copyOf(at, n), Arrays.copyOf(length, n), rate, lead);
    }

    /** A piece no later than the first that sounds after {@code at}. */
    private int nearly(long at) {
        int i = Arrays.binarySearch(pts, at);
        return Math.max(0, (i < 0 ? -i - 1 : i) - BUNCH);
    }

    private long samples(long us) { return (us * rate + 500_000) / 1_000_000; }
}
