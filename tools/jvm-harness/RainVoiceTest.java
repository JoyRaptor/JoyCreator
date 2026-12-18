import androidx.media3.common.C;
import androidx.media3.common.audio.AudioProcessor;
import com.fadcam.ui.faditor.audio.fx.FxChain;
import com.fadcam.ui.faditor.audio.fx.NoiseSuppressProcessor;

import java.io.DataInputStream;
import java.io.File;
import java.io.FileInputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.ArrayList;
import java.util.List;

/**
 * PERF-a / AUD-RAIN (PERF-4 audit, round 4, 2026-11-19): the live "Enhance voice" chain must not make speech in
 * rain worse than it came in.
 *
 * <p>The audit's fixture: speech at peak 14,000, its rain-like noise (an LCG, seed 20261119, a low-passed hiss with
 * random drops) at +5 dB speech-to-noise, scored by scale-invariant SDR against the dry speech after removing the
 * chain's delay. The audit measured +4.91 dB in and +1.24 dB out: the Voice preset took 3.7 dB OFF. Before the
 * fix this test fails all three of its rain checks (synthetic talker +5.00 -> +3.10 dB; Windows' voice +4.96 ->
 * +2.24 dB).</p>
 *
 * <p>Speech: a synthetic talker built here (voiced syllables on a gliding pitch, formant-shaped, breathy onsets,
 * short gaps between words and longer ones between sentences), so the test runs on any machine. Pass a 48 kHz
 * mono 16-bit WAV as the first argument to score real speech too (the audit used Windows' own voice).</p>
 */
public class RainVoiceTest {
    static final int SR = 48000;
    static int pass = 0, fail = 0;

    static void check(String name, boolean ok) {
        if (ok) pass++; else fail++;
        System.out.println((ok ? "PASS  " : "FAIL  ") + name);
    }

    // -- the audit's rain ------------------------------------------------------------------------------------------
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

    // -- a synthetic talker ----------------------------------------------------------------------------------------
    static double[] talker() {
        // syllable lengths (ms), 0 = a gap between words, -1 = a gap between sentences
        int[] plan = {180, 140, 0, 220, 160, 0, 120, 200, 170, -1, 150, 0, 210, 130, 190, 0, 140, 0, 230, 160, -1,
                      170, 150, 0, 200, 0, 140, 180, 0, 160, 220, 150, -1};
        double[][] vowels = {{730, 1090, 2440}, {270, 2290, 3010}, {300, 870, 2240}, {530, 1840, 2480}, {640, 1190, 2390}};
        List<Double> out = new ArrayList<>();
        long seed = 7;
        double phase = 0;
        int syl = 0;
        for (int p : plan) {
            int len = (p > 0 ? p : p == 0 ? 90 : 420) * SR / 1000;
            if (p <= 0) { for (int i = 0; i < len; i++) out.add(0.0); continue; }
            double[] f = vowels[syl++ % vowels.length];
            double f0a = 110 + 25 * Math.sin(syl * 1.7), f0b = f0a * (0.85 + 0.1 * Math.cos(syl));
            for (int i = 0; i < len; i++) {
                double t = (double) i / len;
                double env = Math.max(0, Math.sin(Math.PI * Math.min(1, t * 1.15))) * (t < 0.12 ? t / 0.12 : 1);
                double f0 = f0a + (f0b - f0a) * t;
                phase += 2 * Math.PI * f0 / SR;
                double v = 0;
                for (int h = 1; h * f0 < 5000; h++) {          // harmonics weighted by three formants
                    double hz = h * f0, g = 0;
                    for (int k = 0; k < 3; k++) { double d = (hz - f[k]) / (60 + 40 * k); g += Math.exp(-d * d) / (k + 1); }
                    v += (g + 0.02 / h) * Math.sin(h * phase);
                }
                seed = (seed * 6364136223846793005L + 1442695040888963407L);
                double breath = ((seed >>> 11) / (double) (1L << 53) - 0.5) * (t < 0.1 ? 0.6 : 0.05);
                out.add(env * (v + breath));
            }
        }
        double[] r = new double[out.size()];
        for (int i = 0; i < r.length; i++) r[i] = out.get(i);
        return r;
    }

    static double[] readWav(String path) throws Exception {
        byte[] all;
        try (DataInputStream in = new DataInputStream(new FileInputStream(path))) {
            all = new byte[(int) new File(path).length()];
            in.readFully(all);
        }
        ByteBuffer b = ByteBuffer.wrap(all).order(ByteOrder.LITTLE_ENDIAN);
        int pos = 12, dataAt = -1, dataLen = 0;
        while (pos + 8 <= all.length) {
            String id = new String(all, pos, 4, "US-ASCII");
            int len = b.getInt(pos + 4);
            if (id.equals("data")) { dataAt = pos + 8; dataLen = Math.min(len, all.length - dataAt); break; }
            pos += 8 + len + (len & 1);
        }
        double[] r = new double[dataLen / 2];
        for (int i = 0; i < r.length; i++) r[i] = b.getShort(dataAt + 2 * i);
        return r;
    }

    // -- mixing, driving, scoring ----------------------------------------------------------------------------------
    static double[] scalePeak(double[] x, double peak) {
        double m = 0; for (double v : x) m = Math.max(m, Math.abs(v));
        double[] r = new double[x.length]; for (int i = 0; i < x.length; i++) r[i] = x[i] * peak / m;
        return r;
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
        short[] out = new short[in.length + SR];
        int n = 0;
        for (int off = 0; off < in.length; ) {
            int len = Math.min(997, in.length - off);
            ByteBuffer b = ByteBuffer.allocate(len * 2).order(ByteOrder.LITTLE_ENDIAN);
            for (int i = 0; i < len; i++) b.putShort(in[off + i]);
            b.flip();
            p.queueInput(b);
            ByteBuffer o = p.getOutput();
            while (o.remaining() > 1 && n < out.length) out[n++] = o.getShort();
            off += len;
        }
        p.queueEndOfStream();
        ByteBuffer o = p.getOutput();
        while (o.remaining() > 1 && n < out.length) out[n++] = o.getShort();
        short[] r = new short[n];
        System.arraycopy(out, 0, r, 0, n);
        return r;
    }

    /** Zero-mean SI-SDR of {@code est} against {@code ref}, with est shifted by the best lag in [0, maxLag]. */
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

    /** Scores one talker: input, Voice chain out vs dry, and vs clean speech through the same chain. */
    static double[] score(String name, double[] speech) throws Exception {
        short[] dry = toShort(scalePeak(speech, 14000));
        double[] dryD = fromShort(dry);
        short[] mixed = mix(dryD, rain(dryD.length), 5.0);
        double in = sisdr(dryD, mixed, 0);
        short[] out = drive(FxChain.createVoiceChain(SR), mixed);
        double o = sisdr(dryD, out, 4000);
        // the intended tone change: the same chain on clean speech is the second reference
        short[] cleanOut = drive(FxChain.createVoiceChain(SR), dry);
        double o2 = sisdr(fromShort(cleanOut), out, 64);
        System.out.printf("      %s: in %+.2f dB, Voice chain out %+.2f dB vs dry, %+.2f dB vs clean speech through the chain%n",
                name, in, o, o2);
        return new double[]{in, o, o2};
    }

    public static void main(String[] args) throws Exception {
        double[] syn = score("synthetic talker", talker());
        check(String.format("synthetic talker in rain: the Voice chain does not make it worse (%+.2f -> %+.2f dB)", syn[0], syn[1]),
                syn[1] >= syn[0]);
        check(String.format("synthetic talker in rain: against its own clean take the chain gains (%+.2f -> %+.2f dB)", syn[0], syn[2]),
                syn[2] >= syn[0] + 1.0);

        // -- the suppressor alone: clean speech passes, stereo stays together, it is cheap --------------------------
        short[] dry = toShort(scalePeak(talker(), 14000));
        double cleanThrough = sisdr(fromShort(dry), drive(new NoiseSuppressProcessor(), dry), 2048);
        check(String.format("clean speech through the suppressor comes back as it went in (%.1f dB SI-SDR, at least 20)", cleanThrough),
                cleanThrough >= 20);

        short[] mixed = mix(fromShort(dry), rain(dry.length), 5.0);
        NoiseSuppressProcessor two = new NoiseSuppressProcessor();
        two.configure(new AudioProcessor.AudioFormat(SR, 2, C.ENCODING_PCM_16BIT));
        two.flush();
        ByteBuffer b = ByteBuffer.allocate(mixed.length * 4).order(ByteOrder.LITTLE_ENDIAN);
        for (short v : mixed) { b.putShort(v); b.putShort(v); }
        b.flip();
        long t0 = System.nanoTime();
        two.queueInput(b);
        ByteBuffer o2 = two.getOutput();
        double ms = (System.nanoTime() - t0) / 1e6, secs = mixed.length / (double) SR;
        int diff = 0, n2 = o2.remaining() / 4;
        for (int i = 0; i < n2; i++) if (o2.getShort() != o2.getShort()) diff++;
        check("a stereo pair with the same sound on both sides stays the same on both sides (" + diff + " samples differ)",
                diff == 0 && n2 == mixed.length);
        System.out.printf("      cost: %.1f s of stereo in %.0f ms on this PC (%.1f%% of real time, first run, no warm-up)%n",
                secs, ms, 100 * ms / (1000 * secs));

        // -- the limit, measured and stated: a sound held perfectly still is taken for noise after a while ----------
        // two seconds of quiet room (-50 dB hiss), then a note at -12 dB held for ten seconds
        double[] room = rain(SR * 12);
        double[] tone = new double[SR * 12];
        double rk = 100 / Math.sqrt(power(room));
        for (int i = 0; i < tone.length; i++)
            tone[i] = rk * room[i] + (i >= 2 * SR ? 8000 * Math.sin(2 * Math.PI * 440 * i / SR) : 0);
        short[] heldOut = drive(new NoiseSuppressProcessor(), toShort(tone));
        int survives = 0;
        for (int sec = 0; sec < 10; sec++) {
            double e = 0;
            for (int i = (sec + 2) * SR + 1024; i < (sec + 3) * SR + 512 && i < heldOut.length; i++) e += (double) heldOut[i] * heldOut[i];
            if (Math.sqrt(e / (SR - 512)) > 8000 / Math.sqrt(2) * 0.7) survives = sec + 1; else break;
        }
        System.out.println("      after quiet room tone, a perfectly steady 440 Hz note keeps its level for the first " + survives
                + " s, then is turned down (the stated limit)");
        check("a held note after room tone keeps its level for at least 5 s (" + survives + " s)", survives >= 5);

        if (args.length > 0) {
            double[] real = score("recorded speech " + new File(args[0]).getName(), readWav(args[0]));
            check(String.format("recorded speech in rain: the Voice chain does not make it worse (%+.2f -> %+.2f dB)", real[0], real[1]),
                    real[1] >= real[0]);
        }
        System.out.println((fail == 0 ? "ALL GREEN" : "FAILED") + " (" + pass + "/" + (pass + fail) + ")");
        if (fail != 0) System.exit(1);
    }
}
