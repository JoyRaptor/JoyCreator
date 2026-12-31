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

    /** From this moment to where it is all read, or all not read: the end of that stretch, in ms of the source. */
    public synchronized long until(long ms) {
        int i = piece(ms);
        boolean read = state[i] == READ;
        while (i < state.length && (state[i] == READ) == read) i++;
        return i == state.length ? Long.MAX_VALUE : startMs + (long) Math.ceil(i * (double) per * 1000 / raw.envRate);
    }

    /** Whether a moment is read. */
    public synchronized boolean has(long ms) { return state[piece(ms)] == READ; }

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
            synchronized (this) {
                now = state.clone();
                top = high.clone();
            }
            float most = 0;
            for (float t : top) most = Math.max(most, t);
            for (int b = 0; b < top.length; b++) {
                if (raw.band(b) == null) continue;
                float ref = perBand ? top[b] : most;
                boolean again = all || ref > used[b] * LOUDER;
                if (again) used[b] = ref;
                for (int i = 0; i < now.length; i++) {
                    if (now[i] != READ || drawn[i] && !again) continue;
                    int from = i * per, to = Math.min(frames, from + per);
                    tape.put(b, from, BandEnvelopeShaper.part(raw, b, i > 0 && now[i - 1] == READ ? Math.max(0, from - LEAD) : from, from, to, used[b], smooth, contrast));
                }
            }
            for (int i = 0; i < now.length; i++) drawn[i] |= now[i] == READ;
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
