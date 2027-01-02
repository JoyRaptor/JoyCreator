package cc.joycreator.tape;

import com.fadcam.ui.faditor.model.BandedWaveformData;
import com.fadcam.ui.faditor.waveform.BandEnvelopeShaper;
import com.fadcam.ui.faditor.waveform.ShapedTape;

import java.util.concurrent.locks.ReentrantLock;

/**
 * The tape of a long sound while it is read: which stretch comes next (the one in sight, then outwards from there), what is read
 * already, and the tape of that, to be drawn at once. Reading goes on several threads; the screen only looks. No Android in here.
 *
 * <p>The bands of a stretch are as high as the loudest of what is read so far says. When a louder stretch comes, those that are
 * drawn are worked out again; the last word is had when the whole is read ({@code BandEnvelopeShaper.shapeToTape}).</p>
 *
 * <p>With {@link #over} it begins as another tape of the same sound and each stretch takes the place of the old one as it is read:
 * how a sound is heard through its cards, over how it was recorded. Both are drawn against the same loudness ({@link Beside}).</p>
 */
public final class TapeGrowth {
    /** Where one looks, asked anew before each stretch: {from, to} in ms of the source, or null when the sound is not in sight. */
    public interface Look { long[] at(); }

    /** One stretch, and how many may be read in one go away from what is in sight. */
    private static final int PIECE_MS = 5_000, IN_A_GO = 16;
    /** A louder stretch than this against the loudest so far, and what is drawn is worked out again. */
    private static final float LOUDER = 1.05f;
    /** Read before a stretch so that its first moments follow on from the ones before, as frames. */
    private static final int LEAD = 350;

    private static final byte FREE = 0, TAKEN = 1, READ = 2;

    /** All of the sound; what is not read yet is silence in here ({@link #has}). */
    public final BandedWaveformData raw;
    public final ShapedTape tape;
    private final PeakLine peaks;
    private final int frames;
    /** How many frames a stretch has; what was read of one only in part is not kept. */
    public final int per;
    private final long startMs;
    private final byte[] state;
    private final boolean[] drawn;
    private int left;
    private long got;
    private boolean sound = true;

    private final ReentrantLock shaping = new ReentrantLock();
    private final float[] high = new float[BandedWaveformData.BAND_COUNT], used = new float[BandedWaveformData.BAND_COUNT];
    private float smooth = -1, contrast;
    private boolean perBand;

    public TapeGrowth(int frames, float rate, long startMs, long durationMs, int[] splits, boolean presenceOn) {
        this.frames = frames;
        this.startMs = startMs;
        per = Math.max(1, Math.round(PIECE_MS * rate / 1000f));
        state = new byte[(frames + per - 1) / per];
        drawn = new boolean[state.length];
        left = state.length;
        float[][] rms = new float[BandedWaveformData.BAND_COUNT][];
        for (int b = 0; b < rms.length; b++) rms[b] = b == BandedWaveformData.BAND_PRESENCE && !presenceOn ? null : new float[frames];
        peaks = new PeakLine(new float[frames]);
        raw = new BandedWaveformData(rms, rate, durationMs, startMs, splits, presenceOn, false, peaks, this);
        tape = ShapedTape.build(rms);
    }

    // ── over another tape ──

    /** What two tapes of one sound are drawn against, so that what a card takes away or adds can be seen: the recording's own bands. */
    public static final class Beside {
        final float[] bands;
        final float loud;

        /** @param all the recording's tape, all of it that is read */
        public Beside(BandedWaveformData all) {
            bands = BandEnvelopeShaper.peaks(all);
            loud = all.peaks == null ? 0 : all.peaks.loudest();
        }

        /** The bands' full height for a sound whose loudest sample is {@code by} times the recording's. */
        public float[] bands(float by) {
            float[] b = bands.clone();
            for (int i = 0; i < b.length; i++) b[i] *= by;
            return b;
        }
    }

    /** The loudest may change by this much before all that is drawn is worked out again (1.5 dB). */
    private static final float OTHER = 1.19f;
    private Beside beside;
    /** The loudest sample of the recording in this stretch of it, and how many times as loud what is drawn was made for. */
    private float was, by = 1;
    /** Stretches that show something though they are not read: the tape this one lies over had them. */
    private boolean[] stands;

    /**
     * A tape that lies over the recording's, frames {@code from} to {@code to} of it.
     *
     * @param shape the recording's tape as it is drawn, made with these three settings
     */
    public static TapeGrowth over(BandedWaveformData rec, ShapedTape shape, Beside beside, int from, int to, float smooth, float contrast, boolean perBand) {
        float[] peaks = rec.peaks == null ? new float[to - from] : java.util.Arrays.copyOfRange(rec.peaks.pieces(), from, to);
        TapeGrowth g = new TapeGrowth(rec, shape.cut(from, to), new PeakLine(peaks), from, to);
        g.beside = beside;
        g.was = g.peaks.loudest();
        g.smooth = smooth;
        g.contrast = contrast;
        g.perBand = perBand;
        java.util.Arrays.fill(g.drawn, true);
        g.stands = new boolean[g.state.length];
        for (int i = 0; i < g.stands.length; i++) g.stands[i] = rec.growing == null || rec.growing.has(g.startMs + Math.round((i + 0.5) * g.per * 1000 / rec.envRate));
        g.full();
        return g;
    }

    /** The same over a tape that was made this way and is whole: another card was moved. */
    public static TapeGrowth over(TapeGrowth last) {
        TapeGrowth g = new TapeGrowth(last.raw, last.tape.cut(0, last.frames), new PeakLine(last.peaks.pieces().clone()), 0, last.frames);
        g.beside = last.beside;
        g.was = last.was;
        g.by = last.by;
        g.smooth = last.smooth;
        g.contrast = last.contrast;
        g.perBand = last.perBand;
        java.util.Arrays.fill(g.drawn, true);
        g.full();
        return g;
    }

    private TapeGrowth(BandedWaveformData rec, ShapedTape shape, PeakLine peaks, int from, int to) {
        frames = to - from;
        startMs = rec.startOffsetMs + Math.round(from * 1000.0 / rec.envRate);
        per = Math.max(1, Math.round(PIECE_MS * rec.envRate / 1000f));
        state = new byte[(frames + per - 1) / per];
        drawn = new boolean[state.length];
        left = state.length;
        float[][] rms = new float[BandedWaveformData.BAND_COUNT][];
        for (int b = 0; b < rms.length; b++) if (rec.band(b) != null) rms[b] = java.util.Arrays.copyOfRange(rec.band(b), from, to);
        this.peaks = peaks;
        raw = new BandedWaveformData(rms, rec.envRate, rec.durationMs, startMs, rec.crossoversHz, rec.presenceOn, false, peaks, this);
        tape = shape;
    }

    /** All of it is to be read anew, through other cards; until then what is there stays. Nobody may be reading. */
    public synchronized void again() {
        if (stands != null) for (int i = 0; i < state.length; i++) stands[i] |= state[i] == READ;
        java.util.Arrays.fill(state, FREE);
        left = state.length;
        got = 0;
        sound = true;
    }

    /** What was kept of the whole of it, instead of reading. False when it is of another length. */
    public boolean put(float[][] rms, float[] peak) {
        if (peak.length != frames) return false;
        for (int b = 0; b < rms.length; b++) if ((rms[b] == null) != (raw.band(b) == null) || rms[b] != null && rms[b].length != frames) return false;
        again();
        put(0, frames, rms, peak, frames, 0, true);
        return true;
    }

    private void full() { if (beside.loud > 0) peaks.full(beside.loud * by); }

    public int frames() { return frames; }

    /** The next that are not read, in one go to the end: for a sound that can only be read from its start. */
    public synchronized int[] rest() {
        int from = 0;
        while (from < state.length && state[from] != FREE) from++;
        if (from == state.length) return null;
        for (int i = from; i < state.length; i++) if (state[i] == FREE) state[i] = TAKEN;
        return new int[]{from * per, frames};
    }

    /** As {@link #next}, with what is in sight shared out among {@code many} readers: each has to listen in before it begins. */
    public synchronized int[] next(long[] look, int many) {
        if (!wants(look)) return next(look);
        int from = piece(look[0]), last = piece(look[1]), free = 0;
        for (int i = from; i <= last; i++) if (state[i] == FREE) free++;
        while (state[from] != FREE) from++;
        int to = from;
        for (int most = Math.min(IN_A_GO, Math.max(1, (free + many - 1) / many)); to <= last && state[to] == FREE && to - from < most; to++) state[to] = TAKEN;
        return new int[]{from * per, Math.min(frames, to * per)};
    }

    // ── which next ──────────────────────────────────────────────────────────────────────────────────────────────

    /** The next stretch to read as {from, to} in frames, and it is taken; null when none is left. */
    public synchronized int[] next(long[] look) {
        int first = 0, last = 0;
        if (look != null) {
            first = piece(look[0]);
            last = piece(look[1]);
        }
        float middle = (first + last) / 2f;
        int best = -1;
        for (int i = 0; i < state.length; i++) {
            if (state[i] == FREE && (best < 0 || Math.abs(i - middle) < Math.abs(best - middle))) best = i;
        }
        if (best < 0) return null;
        int from = best, to = best + 1;
        // Out of sight more at a time costs less; and so it does when a great deal is in sight.
        int many = look == null || best < first || best > last ? IN_A_GO : Math.max(1, Math.min(IN_A_GO, (last - first + 1) / 8));
        if (best < middle) while (from > 0 && state[from - 1] == FREE && to - from < many) from--;
        else while (to < state.length && state[to] == FREE && to - from < many) to++;
        for (int i = from; i < to; i++) state[i] = TAKEN;
        return new int[]{from * per, Math.min(frames, to * per)};
    }

    private int piece(long ms) {
        return Math.max(0, Math.min(state.length - 1, frame(ms) / per));
    }

    private int frame(long ms) { return (int) Math.max(0, Math.min(frames, (ms - startMs) * (double) raw.envRate / 1000)); }

    /** Whether all of a look is read; nothing to look at is all of it. */
    public synchronized boolean has(long[] look) {
        if (look == null) return true;
        for (int i = piece(look[0]); i <= piece(look[1]); i++) if (state[i] != READ) return false;
        return true;
    }

    /** Whether something of a look is not read, and nobody is at it. */
    public synchronized boolean wants(long[] look) {
        if (look == null) return false;
        for (int i = piece(look[0]); i <= piece(look[1]); i++) if (state[i] == FREE) return true;
        return false;
    }

    /** Frames that {@link #next} gave and that were not read after all. */
    public synchronized void back(int from, int to) {
        for (int i = from / per; i * per < to; i++) if (state[i] == TAKEN) state[i] = FREE;
    }

    /** Whether the frames from {@code from} up to {@code to} touch a look. */
    public boolean seen(long[] look, int from, int to) { return look != null && frame(look[0]) < to && frame(look[1]) >= from; }

    private boolean shown(int i) { return state[i] == READ || beside != null && (stands == null || stands[i]); }

    /** From this moment to where there is something to see all along, or nothing: the end of that stretch, in ms of the source. */
    public synchronized long until(long ms) {
        int i = piece(ms);
        boolean read = shown(i);
        while (i < state.length && shown(i) == read) i++;
        return i == state.length ? Long.MAX_VALUE : startMs + (long) Math.ceil(i * (double) per * 1000 / raw.envRate);
    }

    /** Whether there is something to see at a moment. */
    public synchronized boolean has(long ms) { return shown(piece(ms)); }

    /** How much of it is read, 0 to 1. */
    public synchronized float part() { return state.length == 0 ? 1 : 1 - left / (float) state.length; }

    public synchronized boolean whole() { return left == 0; }

    /** Whether every stretch was read to its end, and together they are as long as the sound says it is. */
    public synchronized boolean sound() { return left == 0 && sound && got >= frames * 0.95; }

    // ── what was read ───────────────────────────────────────────────────────────────────────────────────────────

    /**
     * A stretch that {@link #next} gave, read.
     *
     * @param env  each band from the stretch's start; null for one that is not made
     * @param n    how many frames there are; fewer than the stretch is long at the sound's end
     * @param late frames that the sound itself starts after the stretch does
     */
    public void put(int from, int to, float[][] env, float[] peak, int n, int late, boolean toItsEnd) {
        int at = Math.min(to, from + Math.max(0, late)), many = Math.min(n, to - at);
        for (int b = 0; b < env.length; b++) {
            float[] all = raw.band(b);
            if (env[b] == null || all == null) continue;
            System.arraycopy(env[b], 0, all, at, many);
            float m = 0;
            for (int i = 0; i < many; i++) m = Math.max(m, env[b][i]);
            synchronized (this) { high[b] = Math.max(high[b], m); }
        }
        float[] p = new float[many];
        System.arraycopy(peak, 0, p, 0, many);
        synchronized (peaks) { peaks.put(at, p); }
        synchronized (this) {
            for (int i = from / per; i * per < to; i++) if (state[i] != READ) {
                state[i] = READ;
                drawn[i] = false;
                left--;
            }
            got += many + (at - from);
            sound &= toItsEnd;
        }
    }

    /** Works out the tape of what is read and not drawn yet. False when another thread is at it: that one's next time has it. */
    public boolean shape(float smooth, float contrast, boolean perBand) {
        if (!shaping.tryLock()) return false;
        try {
            boolean all = smooth != this.smooth || contrast != this.contrast || perBand != this.perBand;
            this.smooth = smooth;
            this.contrast = contrast;
            this.perBand = perBand;
            byte[] now;
            float[] top;
            boolean[] old;
            synchronized (this) {
                now = state.clone();
                top = high.clone();
                old = drawn.clone();
                for (int i = 0; i < now.length; i++) drawn[i] |= now[i] == READ;
            }
            if (beside != null) {
                float loud;
                synchronized (peaks) { loud = peaks.loudest(); }
                float x = was > 0 && loud > 0 ? loud / was : 1;
                if (x > by * OTHER || x * OTHER < by || all) {
                    by = x;
                    all = true;
                }
                top = beside.bands(by);
            }
            float most = 0;
            for (float t : top) most = Math.max(most, t);
            for (int b = 0; b < top.length; b++) {
                if (raw.band(b) == null) continue;
                float ref = perBand ? top[b] : most;
                boolean again = all || beside == null && ref > used[b] * LOUDER;
                if (again || beside != null) used[b] = ref;
                for (int i = 0; i < now.length; i++) {
                    if (beside == null && now[i] != READ || old[i] && !again) continue;
                    int from = i * per, to = Math.min(frames, from + per);
                    tape.put(b, from, BandEnvelopeShaper.part(raw, b, i > 0 && (beside != null || now[i - 1] == READ) ? Math.max(0, from - LEAD) : from, from, to, used[b], smooth, contrast));
                }
            }
            if (beside != null) full();
            return true;
        } finally {
            shaping.unlock();
        }
    }

    /** What was read, once it is the whole: as if it had been read in one go. */
    public BandedWaveformData done() {
        return new BandedWaveformData(raw.rms, raw.envRate, raw.durationMs, raw.startOffsetMs, raw.crossoversHz, raw.presenceOn, sound(), peaks);
    }
}
