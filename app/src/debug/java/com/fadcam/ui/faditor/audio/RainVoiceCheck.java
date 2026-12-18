package com.fadcam.ui.faditor.audio;

import androidx.media3.common.C;
import androidx.media3.common.audio.AudioProcessor;

import com.fadcam.ui.faditor.audio.fx.FxChain;
import com.fadcam.ui.faditor.audio.fx.NoiseSuppressProcessor;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * PERF-a / AUD-RAIN on Android itself (debug builds): the live Voice chain ("Enhance voice", the one preview and export
 * both run) must not make speech in rain worse, and must be cheap enough to run live. The control is the same chain
 * without the noise suppressor (the chain as it was before PERF-a), scored in the same run.
 *
 * <p>The fixture is {@code tools/jvm-harness/run-rainvoice.sh}'s: a synthetic talker at peak 14,000 under the PERF-4
 * audit's rain (LCG seed 20261119) at +5 dB, scored by scale-invariant SDR against the dry voice after the chain's delay.
 * Run by the debug door ({@code -e room rain-voice}, phone queue) and by {@code RainVoiceEmuTest}.</p>
 */
public final class RainVoiceCheck {
    private static final int SR = 48000;

    private RainVoiceCheck() {}

    /** One finished check: the scores, the cost, and whether it passed. */
    public static final class Result {
        public final double in, out, oldOut, percentOfRealTime;
        public final boolean pass;
        public final String line;

        Result(double in, double out, double oldOut, double rt) {
            this.in = in; this.out = out; this.oldOut = oldOut; this.percentOfRealTime = rt;
            this.pass = out >= in && rt < 25;
            this.line = String.format(Locale.US, "rain-voice: in %+.2f dB, Voice chain out %+.2f dB (without the suppressor, as before PERF-a: %+.2f dB);"
                    + " %.1f%% of real time -> %s", in, out, oldOut, rt, pass ? "PASS" : "FAIL");
        }
    }

    /** Runs the check (a few seconds of work: call it off the main thread). */
    public static Result run() throws Exception {
        double[] dryD = scalePeak(talker(), 14000);
        for (int i = 0; i < dryD.length; i++) dryD[i] = Math.round(dryD[i]);
        short[] mixed = mix(dryD, rain(dryD.length), 5.0);
        System.gc();
        double in = sisdr(dryD, mixed, 0);
        long t0 = System.nanoTime();
        short[] out = drive(FxChain.createVoiceChain(SR), mixed);
        double ms = (System.nanoTime() - t0) / 1e6, secs = mixed.length / (double) SR;
        double o = sisdr(dryD, out, 4000);
        out = null;
        System.gc();
        double old = sisdr(dryD, drive(withoutSuppressor(), mixed), 4000);
        return new Result(in, o, old, 100 * ms / (1000 * secs));
    }

    /** The Voice chain as it was before PERF-a: the same processors, no noise suppressor. */
    static FxChain withoutSuppressor() {
        FxChain now = FxChain.createVoiceChain(SR);
        List<AudioProcessor> keep = new ArrayList<>(now.getProcessors());
        FxChain old = new FxChain();
        for (AudioProcessor p : keep) if (!(p instanceof NoiseSuppressProcessor)) old.addProcessor(p);
        return old;
    }

    // -- the fixture (as RainVoiceTest) ------------------------------------------------------------------------------
    static double[] rain(int n) {
        long s = 20261119L;
        double low = 0, drop = 0;
        double[] out = new double[n];
        for (int i = 0; i < n; i++) {
            s = (1664525L * s + 1013904223L) & 0xFFFFFFFFL; double u1 = s / 4294967296.0;
            s = (1664525L * s + 1013904223L) & 0xFFFFFFFFL; double u2 = s / 4294967296.0;
            double z = 2 * u1 - 1;
            low += .14 * (z - low);
            drop = .992 * drop + (u2 < .0008 ? .8 : 0);
            out[i] = (z - low) * (.28 + drop) + low;
        }
        return out;
    }

    /** The synthetic talker, straight into a plain array (the emulator's app heap is 16 MB: no boxed lists). */
    static double[] talker() {
        int[] plan = {180, 140, 0, 220, 160, 0, 120, 200, 170, -1, 150, 0, 210, 130, 190, 0, 140, 0, 230, 160, -1,
                      170, 150, 0, 200, 0, 140, 180, 0, 160, 220, 150, -1};
        double[][] vowels = {{730, 1090, 2440}, {270, 2290, 3010}, {300, 870, 2240}, {530, 1840, 2480}, {640, 1190, 2390}};
        int total = 0;
        for (int p : plan) total += (p > 0 ? p : p == 0 ? 90 : 420) * SR / 1000;
        double[] out = new double[total];
        int at = 0;
        long seed = 7;
        double phase = 0;
        int syl = 0;
        for (int p : plan) {
            int len = (p > 0 ? p : p == 0 ? 90 : 420) * SR / 1000;
            if (p <= 0) { at += len; continue; }
            double[] f = vowels[syl++ % vowels.length];
            double f0a = 110 + 25 * Math.sin(syl * 1.7), f0b = f0a * (0.85 + 0.1 * Math.cos(syl));
            for (int i = 0; i < len; i++) {
                double t = (double) i / len;
                double env = Math.max(0, Math.sin(Math.PI * Math.min(1, t * 1.15))) * (t < 0.12 ? t / 0.12 : 1);
                double f0 = f0a + (f0b - f0a) * t;
                phase += 2 * Math.PI * f0 / SR;
                double v = 0;
                for (int h = 1; h * f0 < 5000; h++) {
                    double hz = h * f0, g = 0;
                    for (int k = 0; k < 3; k++) { double d = (hz - f[k]) / (60 + 40 * k); g += Math.exp(-d * d) / (k + 1); }
                    v += (g + 0.02 / h) * Math.sin(h * phase);
                }
                seed = (seed * 6364136223846793005L + 1442695040888963407L);
                double breath = ((seed >>> 11) / (double) (1L << 53) - 0.5) * (t < 0.1 ? 0.6 : 0.05);
                out[at++] = env * (v + breath);
            }
        }
        return out;
    }

    static double[] scalePeak(double[] x, double peak) {
        double m = 0; for (double v : x) m = Math.max(m, Math.abs(v));
        for (int i = 0; i < x.length; i++) x[i] = x[i] * peak / m;   // in place: the emulator's heap is small
        return x;
    }

    static double power(double[] x) { double s = 0; for (double v : x) s += v * v; return s / x.length; }

    static short[] mix(double[] speech, double[] noise, double snrDb) {
        double k = Math.sqrt(power(speech) / (power(noise) * Math.pow(10, snrDb / 10)));
        short[] r = new short[speech.length];
        for (int i = 0; i < r.length; i++) r[i] = (short) Math.max(-32768, Math.min(32767, Math.round(speech[i] + k * noise[i])));
        return r;
    }

    static short[] drive(AudioProcessor p, short[] in) throws Exception {
        p.configure(new AudioProcessor.AudioFormat(SR, 1, C.ENCODING_PCM_16BIT));
        p.flush();
        short[] out = new short[in.length + 4096];
        int n = 0;
        for (int off = 0; off < in.length; ) {
            int len = Math.min(997, in.length - off);
            ByteBuffer b = ByteBuffer.allocateDirect(len * 2).order(ByteOrder.nativeOrder());
            for (int i = 0; i < len; i++) b.putShort(in[off + i]);
            b.flip();
            p.queueInput(b);
            ByteBuffer o = p.getOutput().order(ByteOrder.nativeOrder());
            while (o.remaining() > 1 && n < out.length) out[n++] = o.getShort();
            off += len;
        }
        p.queueEndOfStream();
        ByteBuffer o = p.getOutput().order(ByteOrder.nativeOrder());
        while (o.remaining() > 1 && n < out.length) out[n++] = o.getShort();
        short[] r = new short[n];
        System.arraycopy(out, 0, r, 0, n);
        return r;
    }

    static double sisdr(double[] ref, short[] est, int maxLag) {
        int best = 0; double bestC = -1e300;
        for (int lag = 0; lag <= maxLag; lag++) {
            double c = 0;
            for (int i = 0; i + lag < est.length && i < ref.length; i += 4) c += ref[i] * est[i + lag];
            if (c > bestC) { bestC = c; best = lag; }
        }
        int n = Math.min(ref.length, est.length - best);
        double mr = 0, me = 0;
        for (int i = 0; i < n; i++) { mr += ref[i]; me += est[i + best]; }
        mr /= n; me /= n;
        double dot = 0, rr = 0;
        for (int i = 0; i < n; i++) { double r = ref[i] - mr; dot += r * (est[i + best] - me); rr += r * r; }
        double a = dot / rr, sig = 0, err = 0;
        for (int i = 0; i < n; i++) {
            double t = a * (ref[i] - mr), e = (est[i + best] - me) - t;
            sig += t * t; err += e * e;
        }
        return 10 * Math.log10(sig / err);
    }

    static double[] fromShort(short[] s) { double[] r = new double[s.length]; for (int i = 0; i < s.length; i++) r[i] = s[i]; return r; }

    static short[] toShort(double[] d) { short[] r = new short[d.length]; for (int i = 0; i < r.length; i++) r[i] = (short) Math.round(d[i]); return r; }
}
