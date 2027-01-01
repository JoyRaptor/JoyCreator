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

        /** How many samples of silence belong behind the own samples past {@code after}, up to and with {@code to}. */
        public long between(long after, long to) {
            long all = 0;
            for (int i = 0; i < at.length && at[i] <= to; i++) if (at[i] > after) all += length[i];
            return all;
        }

        public int rate() { return rate; }

        public boolean none() { return at.length == 0 && lead == 0; }

        public long silenceMs() { return silenceUs() / 1000; }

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

    /** How FFmpeg reads the sound of such a film, which would close the holes by itself: from where, and through what. */
    public static final class Read {
        /** Where to start reading, s ({@code -ss} before the input). */
        public final double fromS;
        /** The first filters: what comes out counts its time from {@link #fromS}, silence where sound is missing. */
        @NonNull public final String filters;

        Read(double fromS, String filters) { this.fromS = fromS; this.filters = filters; }
    }

    /**
     * For a stretch of the film from {@code inMs} to {@code outMs}: read from a piece some {@code spareMs} before it, whose time is
     * known, and count from there, so a late stretch of a long film is not read from the film's start.
     */
    @NonNull
    public Read read(long inMs, long outMs, long spareMs) {
        int k = nearly(Math.max(0, inMs - spareMs) * 1000);
        // Of a bunch the first piece has the right time; of pieces with times of their own it does not matter which.
        double one = SAMPLES * 1e6 / rate, most = Double.NEGATIVE_INFINITY;
        int from = k, to = Math.min(pts.length, k + BUNCH);
        if (k > 0) for (int i = k; i < to; i++) if (pts[i] - i * one > most + 1000 && (i == k || pts[i] < inMs * 1000)) { most = pts[i] - i * one; from = i; }
        int n = 0;
        long[] at = new long[piece.length], length = new long[piece.length];
        for (int h = 0; h < piece.length && pts[piece[h]] < outMs * 1000; h++) {
            if (piece[h] <= from) continue;
            at[n] = (piece[h] - from) * (long) SAMPLES;
            length[n++] = samples(us[h]);
        }
        return new Read(from == 0 ? 0 : pts[from] / 1e6, filters(at, length, n, from == 0 ? Math.max(0, samples(pts[0])) : 0));
    }

    /**
     * For a copy made while the holes were still closed: {@code inMs} to {@code outMs} of the film at 48 kHz, on the film's clock.
     * Lays into it what it lacks.
     */
    @NonNull
    public String filling(long inMs, long outMs) {
        Fill f = of(inMs, outMs);
        int more = f.lead > 0 ? 1 : 0, n = f.at.length + more;
        long[] at = new long[n], length = new long[n];
        if (more > 0) length[0] = f.lead * 48_000 / rate;
        if (more > 0) at[0] = inMs * 48;
        for (int i = more; i < n; i++) {
            at[i] = inMs * 48 + f.at[i - more] * 48_000 / rate;
            length[i] = f.length[i - more] * 48_000 / rate;
        }
        return "aresample=48000," + filters(at, length, n, 0);
    }

    /** Samples the sound takes to go down before a silence and to come up after it. */
    private static final int FADE = 192;

    /** The sound is parted where something is missing; each part goes down, gets its silence, and the next comes up. {@code at} rises. */
    private static String filters(long[] at, long[] length, int n, long base) {
        int first = 0;
        while (first < n && at[first] <= 0) base += length[first++];    // nothing sounds before it
        String start = "asetpts=N/SR/TB", lead = base > 0 ? ",adelay=delays=" + base + "S:all=1" : "";
        if (first == n) return start + lead;
        StringBuilder cuts = new StringBuilder("asegment=samples=");
        StringBuilder outs = new StringBuilder(), parts = new StringBuilder(), ins = new StringBuilder();
        for (int i = first; i <= n; i++) {
            if (i < n) cuts.append(i > first ? "|" : "").append(at[i]);
            outs.append("[hp").append(i).append(']');
            ins.append("[hq").append(i).append(']');
            parts.append("[hp").append(i).append(']').append(start);
            if (i > first) parts.append(",afade=t=in:ss=0:ns=").append(FADE);
            if (i < n) {
                long held = at[i] - (i > first ? at[i - 1] : 0), down = Math.max(1, Math.min(FADE, held / 2));
                parts.append(",afade=t=out:ss=").append(held - down).append(":ns=").append(down).append(",apad=pad_len=").append(length[i]);
            }
            parts.append("[hq").append(i).append("];");
        }
        return cuts.append(outs).append(';').append(parts).append(ins).append("concat=n=").append(n - first + 1).append(":v=0:a=1").append(lead).toString();
    }

    /** A piece no later than the first that sounds after {@code at}. */
    private int nearly(long at) {
        int i = Arrays.binarySearch(pts, at);
        return Math.max(0, (i < 0 ? -i - 1 : i) - BUNCH);
    }

    private long samples(long us) { return (us * rate + 500_000) / 1_000_000; }
}
