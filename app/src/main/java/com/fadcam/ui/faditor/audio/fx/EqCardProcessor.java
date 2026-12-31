package com.fadcam.ui.faditor.audio.fx;

import androidx.media3.common.C;

import com.fadcam.ui.faditor.waveform.Fft;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.ShortBuffer;

/**
 * The EQ card's sound (EQ-1), the same in preview and export.
 *
 * <ul>
 *   <li><b>Natural:</b> up to eight {@link EqBand}s in series. Every 64 samples the bands glide towards their new values
 *       (pitch and width by ratio, gain in dB), so a dragged point never clicks or steps. A band changing its kind fades
 *       from the old filters to the new.</li>
 *   <li><b>Linear phase:</b> one long filter with the same curve that moves nothing in time. Its delay is taken out
 *       again (the first half-filter of output is dropped, the last is played out at the end), so the sound stays in
 *       step with the picture. A new curve fades in.</li>
 *   <li>Flat = untouched, bit for bit.</li>
 * </ul>
 */
public final class EqCardProcessor extends TailAudioProcessor {
    static final int BLOCK = 64;
    /** The linear filter's length and its delay. */
    static final int TAPS = 8192, HOP = 4096, FFT = 16384, DELAY = TAPS / 2;
    private static final int KIND_FADE = 1024;

    private volatile EqBand[] target = flatBands();
    private volatile boolean linear;
    private volatile EqLive live;

    private int rate, channels;
    // natural
    private Cascade now, old;
    private int fadeLeft;
    /** Where in its 64-sample block the sound is: blocks run on across buffers of any size. */
    private int phase;
    // loudness of what goes in and comes out, for the matched compare
    private double inPower, outPower, matched = 1;
    // linear
    private boolean linearRunning;
    private float[][] hist, pend;
    private int fill, drop, owed;
    private float[] kRe, kIm, kRe2, kIm2;
    private EqBand[] kernelOf;
    // hear one band
    private Cascade solo;
    private int soloOf = -1;

    private static EqBand[] flatBands() {
        EqBand[] b = new EqBand[EqBand.MAX];
        for (int i = 0; i < b.length; i++) b[i] = new EqBand(EqBand.PEAK, false, 1000, 0, 1);
        return b;
    }

    void setCard(AudioFxCard card) { keyed = null; keys = null; set(EqBand.all(card), card.get("linear") > 0.5f, card.live); }

    // keys: the card, the clip's clock where the next sample falls, and how far one sample moves it
    private AudioFxCard keyed;
    private EqKeys keys;
    private double keyMs, keyPerFrame;

    /** For a card with keys, before every buffer. */
    void clock(AudioFxCard card, double clipMs, double msPerFrame) {
        if (keyed != card || keys == null) keys = new EqKeys(card);
        keyed = card;
        keyMs = clipMs;
        keyPerFrame = msPerFrame;
    }

    void set(EqBand[] bands, boolean linear, EqLive live) {
        this.target = bands;
        this.linear = linear;
        this.live = live;
    }

    @Override protected AudioFormat onConfigure(AudioFormat f) throws UnhandledAudioFormatException {
        if (f.encoding != C.ENCODING_PCM_16BIT) throw new UnhandledAudioFormatException(f);
        rate = f.sampleRate;
        channels = Math.max(1, f.channelCount);
        return f;
    }

    /** The filters of all bands for every channel, with the values they are gliding through. */
    private static final class Cascade {
        final int channels;
        final double rate;
        final EqBand[] at;
        final boolean[] runs;
        final double[][] c = new double[EqBand.MAX][5];
        /** While a band glides, its filter moves a little every sample instead of a step every block. */
        final double[][] step = new double[EqBand.MAX][5];
        final boolean[] moving = new boolean[EqBand.MAX];
        private final double[] want = new double[5];
        final double[][] s1, s2;

        Cascade(EqBand[] from, int channels, double rate) {
            this.channels = channels;
            this.rate = rate;
            at = new EqBand[EqBand.MAX];
            runs = new boolean[EqBand.MAX];
            s1 = new double[channels][EqBand.MAX];
            s2 = new double[channels][EqBand.MAX];
            for (int i = 0; i < at.length; i++) {
                at[i] = from[i].copy();
                if (!at[i].on && !EqBand.isCut(at[i].type)) at[i].gainDb = 0;
                retune(i);
            }
        }

        private void retune(int i) {
            EqBand b = at[i];
            boolean run = EqBand.isCut(b.type) ? b.on : Math.abs(b.gainDb) >= 1e-4;
            if (run && runs[i]) {
                EqBand.coefs(b.type, b.hz, b.gainDb, b.q, rate, want);
                for (int j = 0; j < 5; j++) step[i][j] = (want[j] - c[i][j]) / BLOCK;
                moving[i] = true;
            } else if (run) EqBand.coefs(b.type, b.hz, b.gainDb, b.q, rate, c[i]);
            else if (runs[i]) for (int ch = 0; ch < channels; ch++) s1[ch][i] = s2[ch][i] = 0;
            runs[i] = run;
        }

        /** Needs new filters rather than a glide: a point changed its kind, or a cut came or went. */
        boolean differs(EqBand[] t) {
            for (int i = 0; i < at.length; i++) {
                boolean cut = EqBand.isCut(at[i].type) || EqBand.isCut(t[i].type);
                if (cut ? (at[i].type != t[i].type || at[i].on != t[i].on) : (at[i].type != t[i].type && !(flat(at[i]) && !t[i].on)))
                    return true;
            }
            return false;
        }

        private static boolean flat(EqBand b) { return Math.abs(b.gainDb) < 1e-4; }

        void glide(EqBand[] t, double k) {
            for (int i = 0; i < at.length; i++) {
                EqBand a = at[i], b = t[i];
                double g = b.on ? b.gainDb : 0;
                if (a.hz == b.hz && a.q == b.q && a.gainDb == g && a.on == b.on) {
                    if (moving[i]) { moving[i] = false; EqBand.coefs(a.type, a.hz, a.gainDb, a.q, rate, c[i]); }
                    continue;
                }
                a.on = b.on;
                a.hz = near(Math.log(a.hz), Math.log(b.hz), k, 1e-5) ? b.hz : a.hz * Math.exp((Math.log(b.hz) - Math.log(a.hz)) * k);
                a.q = near(Math.log(a.q), Math.log(b.q), k, 1e-4) ? b.q : a.q * Math.exp((Math.log(b.q) - Math.log(a.q)) * k);
                a.gainDb = near(a.gainDb, g, k, 1e-3) ? g : a.gainDb + (g - a.gainDb) * k;
                retune(i);
            }
        }

        private static boolean near(double a, double b, double k, double eps) { return Math.abs(a - b) < eps; }

        /** One sample on: call once per sample, after its channels. */
        void tick() {
            for (int i = 0; i < moving.length; i++) if (moving[i]) for (int j = 0; j < 5; j++) c[i][j] += step[i][j];
        }

        boolean idle() {
            for (boolean r : runs) if (r) return false;
            return true;
        }

        double run(int ch, double x) {
            double[] p = s1[ch], q = s2[ch];
            for (int i = 0; i < runs.length; i++) {
                if (!runs[i]) continue;
                double[] f = c[i];
                double y = f[0] * x + p[i];
                p[i] = f[1] * x - f[3] * y + q[i];
                q[i] = f[2] * x - f[4] * y;
                x = y;
            }
            return x;
        }
    }

    @Override public void queueInput(ByteBuffer input) {
        int bytes = input.remaining();
        if (bytes == 0) return;
        int held = linearRunning && !linear ? owed : 0;
        ShortBuffer in = input.order(ByteOrder.nativeOrder()).asShortBuffer();
        int frames = bytes / (2 * channels);
        EqLive l = live;
        if (l != null && l.watched()) { if (l.mine(this)) { l.rate = rate; l.fed = System.nanoTime(); } } else l = null;
        ByteBuffer out = replaceOutputBuffer(bytes + (linear || held > 0 ? (held + HOP) * 2 * channels : 0));
        out.order(ByteOrder.nativeOrder());
        ShortBuffer o = out.asShortBuffer();
        if (held > 0) playOut(o);   // switched to Natural mid-sound: what Linear still held comes first, so nothing slips
        if (linear != linearRunning) startOver();
        if (linearRunning) linear(in, frames, o, l);
        else natural(in, frames, o, l);
        input.position(input.limit());
        out.limit(o.position() * 2);
    }

    // ── natural ──

    private void natural(ShortBuffer in, int frames, ShortBuffer o, EqLive l) {
        double k = 1 - Math.exp(-BLOCK / (0.012 * rate));   // about 12 ms to follow a finger
        EqBand[] t = keyed != null ? keys.at(keyMs) : target;
        if (now == null) now = new Cascade(t, channels, rate);
        short[] s = new short[channels];
        for (int f = 0; f < frames; ) {
            if (keyed != null && phase == 0) t = keys.at(keyMs + f * keyPerFrame);
            if (old == null && now.differs(t)) { old = now; now = new Cascade(t, channels, rate); fadeLeft = KIND_FADE; }
            if (phase == 0) now.glide(t, k);
            boolean idle = now.idle() && old == null;
            Compare cmp = compare(l, t);
            int n = Math.min(BLOCK - phase, frames - f);
            phase = (phase + n) % BLOCK;
            for (int j = 0; j < n; j++, f++) {
                float dry = 0, wet = 0;
                for (int ch = 0; ch < channels; ch++) {
                    s[ch] = in.get();
                    double x = s[ch] / 32768.0, y = idle ? x : now.run(ch, x);
                    if (old != null) {
                        double was = old.run(ch, x);
                        y += (was - y) * fadeLeft / KIND_FADE;
                    }
                    dry += x;
                    wet += y;
                    o.put(idle && cmp == null ? s[ch] : finish(cmp, ch, x, y));
                }
                now.tick();
                if (cmp != null && cmp.solo != null) cmp.solo.tick();
                if (old != null && --fadeLeft <= 0) old = null;
                if (l != null) measure(l, dry / channels, wet / channels);
            }
        }
    }

    // ── the listening aids, only while the card is on screen ──

    private static final class Compare { boolean before; Cascade solo; double gain; }
    private final Compare cmp = new Compare();

    private Compare compare(EqLive l, EqBand[] t) {
        int one = l == null ? -1 : l.solo;
        boolean before = l != null && l.before;
        if (one < 0) { solo = null; soloOf = -1; }
        if (!before && one < 0) return null;
        if (one >= 0) {
            EqBand b = t[one];
            EqBand[] only = flatBands();
            // the band's own stretch of the sound, cut out on both sides
            double wide = Math.pow(2, Math.max(0.25, Math.min(1.5, 0.75 / b.q)));
            boolean lowEnd = b.type == EqBand.LOW_SHELF || b.type == EqBand.LOW_CUT, highEnd = b.type == EqBand.HIGH_SHELF || b.type == EqBand.HIGH_CUT;
            if (!lowEnd) only[0] = only[2] = new EqBand(EqBand.LOW_CUT, true, highEnd ? b.hz : b.hz / wide, 0, 0.707);
            if (!highEnd) only[1] = only[3] = new EqBand(EqBand.HIGH_CUT, true, lowEnd ? b.hz : b.hz * wide, 0, 0.707);
            if (solo == null || soloOf != one || solo.differs(only)) solo = new Cascade(only, channels, rate);
            else if (phase == 0) solo.glide(only, 0.5);
            soloOf = one;
        }
        cmp.before = before;
        cmp.solo = one >= 0 ? solo : null;
        cmp.gain = matched;
        return cmp;
    }

    private static short finish(Compare c, int ch, double x, double y) {
        if (c == null) return SoftLimit.toPcm16((float) y);
        if (c.solo != null) return SoftLimit.toPcm16((float) c.solo.run(ch, x));
        return SoftLimit.toPcm16((float) (x * c.gain));
    }

    private void measure(EqLive l, float dry, float wet) {
        if (l.mine(this)) l.feed(dry, wet);
        double k = 1.0 / (rate * 1.5);
        inPower += (dry * dry - inPower) * k;
        outPower += (wet * wet - outPower) * k;
        // held near silence, where the ratio means nothing
        if (inPower > 1e-7) matched = Math.max(0.1, Math.min(8, Math.sqrt(outPower / inPower)));
    }

    // ── linear phase ──

    private void startOver() {
        linearRunning = linear;
        now = old = null;
        phase = 0;
        if (linearRunning) {
            hist = new float[channels][FFT];
            pend = new float[channels][HOP];
            fill = 0;
            drop = DELAY;
            owed = 0;
            kRe = null;
            kernelOf = null;
        } else {
            hist = pend = null;
        }
    }

    private void linear(ShortBuffer in, int frames, ShortBuffer o, EqLive l) {
        for (int f = 0; f < frames; f++) {
            for (int ch = 0; ch < channels; ch++) pend[ch][fill] = in.get() / 32768f;
            owed++;
            if (++fill == HOP) {
                if (keyed != null) target = keys.at(keyMs + (f - DELAY - HOP / 2) * keyPerFrame);
                convolve(o, l);
            }
        }
    }

    /** One hop: slide it in, multiply by the curve, and write the part that is whole. */
    private void convolve(ShortBuffer o, EqLive l) {
        EqBand[] t = target;
        boolean fresh = false;
        if (kRe == null) { float[][] k = kernel(t, rate); kRe = k[0]; kIm = k[1]; kernelOf = copy(t); }
        else if (!same(kernelOf, t)) { float[][] k = kernel(t, rate); kRe2 = k[0]; kIm2 = k[1]; kernelOf = copy(t); fresh = true; }
        float[][] made = new float[channels][], dry = new float[channels][];
        for (int ch = 0; ch < channels; ch++) {
            System.arraycopy(hist[ch], HOP, hist[ch], 0, FFT - HOP);
            System.arraycopy(pend[ch], 0, hist[ch], FFT - HOP, HOP);
            made[ch] = through(hist[ch], kRe, kIm);
            if (fresh) {
                float[] next = through(hist[ch], kRe2, kIm2);
                for (int i = 0; i < HOP; i++) made[ch][i] += (next[i] - made[ch][i]) * (0.5f - 0.5f * (float) Math.cos(Math.PI * i / HOP));
            }
            dry[ch] = java.util.Arrays.copyOfRange(hist[ch], FFT - HOP - DELAY, FFT - DELAY);
        }
        if (fresh) { kRe = kRe2; kIm = kIm2; }
        fill = 0;
        Compare c = compare(l, t);
        for (int i = 0; i < HOP; i++) {
            if (drop > 0) { drop--; continue; }
            if (owed <= 0) break;
            owed--;
            float d = 0, w = 0;
            for (int ch = 0; ch < channels; ch++) {
                d += dry[ch][i];
                w += made[ch][i];
                o.put(finish(c, ch, dry[ch][i], made[ch][i]));
            }
            if (l != null) measure(l, d / channels, w / channels);
        }
    }

    private static float[] through(float[] block, float[] kr, float[] ki) {
        float[] re = block.clone(), im = new float[FFT];
        Fft.transform(re, im);
        for (int i = 0; i < FFT; i++) {
            float r = re[i] * kr[i] - im[i] * ki[i];
            // conjugate, so the forward transform below runs backwards
            im[i] = -(re[i] * ki[i] + im[i] * kr[i]);
            re[i] = r;
        }
        Fft.transform(re, im);
        float[] out = new float[HOP];
        for (int i = 0; i < HOP; i++) out[i] = re[FFT - HOP + i] / FFT;
        return out;
    }

    /** The curve as one symmetrical filter, windowed, already transformed. */
    static float[][] kernel(EqBand[] bands, int rate) {
        float[] re = new float[FFT], im = new float[FFT];
        double[][] c = new double[bands.length][5];
        for (int b = 0; b < bands.length; b++) if (!bands[b].flat()) bands[b].coefs(rate, c[b]);
        for (int i = 0; i <= FFT / 2; i++) {
            double db = 0, f = Math.max(0.5, i * (double) rate / FFT);
            for (int b = 0; b < bands.length; b++) if (!bands[b].flat()) db += EqBand.db(c[b], f, rate);
            re[i] = (float) Math.pow(10, Math.max(-160, db) / 20);
            if (i > 0 && i < FFT / 2) re[FFT - i] = re[i];
        }
        Fft.transform(re, im);   // real and even: its own inverse but for the scale
        float[] kr = new float[FFT], ki = new float[FFT];
        for (int i = 0; i < TAPS; i++) {
            int from = (i - DELAY + FFT) % FFT;
            double w = 0.5 - 0.5 * Math.cos(2 * Math.PI * i / TAPS);
            kr[i] = (float) (re[from] / FFT * w);
        }
        Fft.transform(kr, ki);
        return new float[][]{kr, ki};
    }

    private static EqBand[] copy(EqBand[] b) {
        EqBand[] c = new EqBand[b.length];
        for (int i = 0; i < c.length; i++) c[i] = b[i].copy();
        return c;
    }

    private static boolean same(EqBand[] a, EqBand[] b) {
        for (int i = 0; i < a.length; i++) {
            if (a[i].flat() && b[i].flat()) continue;
            if (a[i].type != b[i].type || a[i].on != b[i].on || a[i].hz != b[i].hz || a[i].gainDb != b[i].gainDb || a[i].q != b[i].q) return false;
        }
        return true;
    }

    /** Play out what the linear filter still holds, so the sound is as long as it was. */
    @Override protected void onQueueEndOfStream() {
        if (!linearRunning || owed <= 0) return;
        int most = owed;
        ByteBuffer out = endBuffer((most + HOP) * 2 * channels);
        out.order(ByteOrder.nativeOrder());
        ShortBuffer o = out.asShortBuffer();
        playOut(o);
        out.limit(o.position() * 2);
    }

    private void playOut(ShortBuffer o) {
        while (owed > 0) {
            for (int ch = 0; ch < channels; ch++) java.util.Arrays.fill(pend[ch], fill, HOP, 0f);
            convolve(o, null);
        }
    }

    /** Linear phase keeps some of the sound back while it runs. */
    boolean holdsBack() { return linear || linearRunning; }

    @Override protected void onFlush() {
        super.onFlush();
        linearRunning = !linear;   // the next sound starts over
        inPower = outPower = 0;
        solo = null;
    }

    @Override protected void onReset() { onFlush(); now = old = null; hist = pend = null; }
}
