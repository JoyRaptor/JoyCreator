package com.fadcam.ui.faditor.audio.fx;

import androidx.media3.common.C;
import androidx.media3.common.audio.AudioProcessor;

import com.fadcam.ui.faditor.waveform.Fft;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.Locale;
import java.util.Random;

/** EQ-1: the drawn curve is the heard one, bands add up, a drag never clicks, Linear phase stays in step. */
public final class EqCardTest {
    static final int SR = 48000;
    static int pass, fail;
    static void check(boolean ok, String what) { System.out.println((ok ? "PASS  " : "FAIL  ") + what); if (ok) pass++; else fail++; }
    static String f(String s, Object... a) { return String.format(Locale.US, s, a); }

    static AudioFxCard card(boolean linear, EqBand... b) {
        AudioFxCard c = new AudioFxStack().add(AudioFxTypes.EQ);
        for (int i = 0; i < b.length; i++) b[i].to(c, i);
        c.set("linear", linear ? 1 : 0);
        return c;
    }

    static EqCardProcessor proc(AudioFxCard c, int ch) throws Exception {
        EqCardProcessor p = new EqCardProcessor();
        p.setCard(c);
        p.configure(new AudioProcessor.AudioFormat(SR, ch, C.ENCODING_PCM_16BIT));
        p.flush();
        return p;
    }

    interface Each { void at(int sample); }

    static short[] run(AudioProcessor p, short[] in, int ch, Each each) {
        java.io.ByteArrayOutputStream all = new java.io.ByteArrayOutputStream();
        int[] sizes = {960, 331, 2048, 64};
        for (int off = 0, k = 0; off < in.length; k++) {
            int n = Math.min(sizes[k % sizes.length] * ch, in.length - off);
            if (each != null) each.at(off / ch);
            ByteBuffer b = ByteBuffer.allocateDirect(n * 2).order(ByteOrder.nativeOrder());
            b.asShortBuffer().put(in, off, n);
            p.queueInput(b);
            take(p, all);
            off += n;
        }
        p.queueEndOfStream();
        take(p, all);
        short[] out = new short[all.size() / 2];
        ByteBuffer.wrap(all.toByteArray()).order(ByteOrder.nativeOrder()).asShortBuffer().get(out);
        return out;
    }

    static void take(AudioProcessor p, java.io.ByteArrayOutputStream all) {
        ByteBuffer o = p.getOutput();
        byte[] x = new byte[o.remaining()];
        o.get(x);
        all.write(x, 0, x.length);
    }

    /** What the processor does to a steady tone, dB (measured well after it settles). */
    static double toneDb(AudioFxCard c, double hz) throws Exception {
        int n = SR * 2;
        short[] in = new short[n];
        for (int i = 0; i < n; i++) in[i] = (short) Math.round(12000 * Math.sin(2 * Math.PI * hz * i / SR));
        short[] out = run(proc(c, 1), in, 1, null);
        return 20 * Math.log10(level(out, hz, SR / 2, SR) / level(in, hz, SR / 2, SR));
    }

    static double level(short[] x, double hz, int from, int len) {
        double re = 0, im = 0;
        for (int i = 0; i < len; i++) {
            double w = 0.5 - 0.5 * Math.cos(2 * Math.PI * i / len), a = 2 * Math.PI * hz * i / SR;
            re += w * x[from + i] * Math.cos(a);
            im += w * x[from + i] * Math.sin(a);
        }
        return Math.sqrt(re * re + im * im);
    }

    static final EqBand[] MIX = {new EqBand(EqBand.LOW_SHELF, true, 150, 5, 0.7), new EqBand(EqBand.PEAK, true, 420, -6, 1.4),
            new EqBand(EqBand.PEAK, true, 3100, 4.5, 2.2), new EqBand(EqBand.HIGH_SHELF, true, 9000, -4, 0.7),
            new EqBand(EqBand.LOW_CUT, true, 60, 0, 0.9), new EqBand(EqBand.HIGH_CUT, true, 15000, 0, 0.707)};
    static final double[] TONES = {45.3, 90.7, 151.1, 303.7, 421.3, 703.3, 1507.9, 3109.7, 5003.3, 9007.1, 13009.3, 17011.7};

    public static void main(String[] args) throws Exception {
        // the drawn curve against the processor
        for (boolean linear : new boolean[]{false, true}) {
            double worst = 0, wrong = 0;
            EqBand[] off = MIX.clone();
            off[1] = new EqBand(EqBand.PEAK, true, 420, -6, 2.8);   // the control: one band drawn too narrow
            for (double hz : TONES) {
                double heard = toneDb(card(linear, MIX), hz);
                worst = Math.max(worst, Math.abs(heard - EqBand.sumDb(MIX, hz, SR)));
                wrong = Math.max(wrong, Math.abs(heard - EqBand.sumDb(off, hz, SR)));
            }
            check(worst < 0.1, f("%s: the curve drawn is the curve heard at 12 tones (worst %.3f dB, need 0.1)", linear ? "Linear phase" : "Natural", worst));
            check(wrong > 0.5, f("control: a curve with one band too narrow is told apart (%.2f dB)", wrong));
        }
        double one = 0;
        for (int t = 0; t < EqBand.TYPES; t++) for (double hz : new double[]{101.3, 1003.7, 8011.9}) {
            EqBand b = new EqBand(t, true, 900, 7, 1.1);
            double[] c = new double[5];
            b.coefs(SR, c);
            one = Math.max(one, Math.abs(toneDb(card(false, b), hz) - EqBand.db(c, hz, SR)));
        }
        check(one < 0.1, f("each of the five shapes is heard as drawn (worst %.3f dB)", one));
        check(Math.abs(new EqBand(EqBand.PEAK, true, 1000, 6, 1).db(1000, SR) - 6) < 1e-6
                && Math.abs(new EqBand(EqBand.LOW_SHELF, true, 1000, 6, 0.707).db(20, SR) - 6) < 0.01
                && Math.abs(new EqBand(EqBand.HIGH_SHELF, true, 1000, 6, 0.707).db(20000, SR) - 6) < 0.05
                && Math.abs(new EqBand(EqBand.LOW_CUT, true, 1000, 0, 0.7071).db(1000, SR) + 3.01) < 0.02, "a 6 dB point is 6 dB; a cut is 3 dB down at its corner");
        double prod = 1;
        for (EqBand b : MIX) prod *= Math.pow(10, b.db(500, SR) / 20);
        check(Math.abs(20 * Math.log10(prod) - EqBand.sumDb(MIX, 500, SR)) < 1e-9, "the sum line is the bands multiplied together");

        // untouched when flat
        short[] noise = new short[SR];
        Random r = new Random(4);
        for (int i = 0; i < noise.length; i++) noise[i] = (short) (r.nextGaussian() * 9000);
        check(java.util.Arrays.equals(noise, run(proc(card(false), 2), noise, 2, null)), "a fresh EQ card changes nothing, bit for bit (stereo)");

        // stereo stays stereo
        short[] left = new short[SR];
        for (int i = 0; i < left.length; i += 2) left[i] = noise[i];
        short[] ls = run(proc(card(false, MIX), 2), left, 2, null);
        boolean leak = false;
        for (int i = 1; i < ls.length; i += 2) leak |= ls[i] != 0;
        check(!leak, "the left side never leaks into the right");

        // linear phase: same length, nothing moved in time
        short[] click = new short[SR];
        click[20000] = 20000;
        short[] lin = run(proc(card(true, MIX), 1), click, 1, null);
        int at = peak(lin);
        double lop = 0;
        for (int i = 1; i < 800; i++) lop = Math.max(lop, Math.abs(lin[20000 - i] - lin[20000 + i]));
        check(lin.length == click.length && at == 20000 && lop <= 2, f("Linear phase: as long as it was (%d), a click stays put (%d) and is even on both sides (%.0f)", lin.length, at, lop));
        AudioFxStack st = new AudioFxStack();
        AudioFxCard c = st.add(AudioFxTypes.EQ);
        for (int i = 0; i < MIX.length; i++) MIX[i].to(c, i);
        c.set("linear", 1);
        AudioFxCardChain chain = new AudioFxCardChain(st);
        chain.configure(new AudioProcessor.AudioFormat(SR, 1, C.ENCODING_PCM_16BIT));
        chain.flush();
        short[] through = run(chain, click, 1, null);
        check(through.length == click.length && peak(through) == 20000, "through a clip's card chain too, its end played out (" + through.length + ")");

        // Linear to Natural while playing: not a sample lost
        AudioFxCard sw = card(true, MIX);
        EqCardProcessor sp = proc(sw, 1);
        short[] switched = run(sp, noise, 1, i -> { if (i > SR / 2) { sw.set("linear", 0); sp.setCard(sw); } });
        check(switched.length == noise.length, "switched to Natural mid-sound: no sample lost (" + switched.length + " of " + noise.length + ")");

        // a dragged point: a steady tone while a loud bell sweeps 20 Hz to 20 kHz, no clicks
        double glide = clicks(true), jump = clicks(false);
        check(glide < 0.02, f("a point swept 20 Hz to 20 kHz in a second never clicks (worst step %.4f)", glide));
        check(jump > glide * 4, f("control: the same sweep without the glide does (%.4f)", jump));

        // listening aids
        AudioFxCard lc = card(false, new EqBand(EqBand.PEAK, true, 1000, 12, 0.5));
        lc.live = new EqLive();
        EqCardProcessor lp = proc(lc, 1);
        short[] pink = new short[SR * 6];
        for (int i = 0; i < pink.length; i++) pink[i] = (short) (r.nextGaussian() * 1500);
        short[] cmp = run(lp, pink, 1, i -> { lc.live.beat(); lc.live.before = i > SR * 4; });
        double boosted = rms(cmp, SR * 3, SR * 4), matched = rms(cmp, SR * 5, SR * 6), dry = rms(pink, SR * 5, SR * 6);
        check(Math.abs(20 * Math.log10(matched / boosted)) < 0.7 && boosted > dry * 1.3, f("Before plays at After's loudness (%.2f dB apart; the EQ itself added %.1f dB)",
                20 * Math.log10(matched / boosted), 20 * Math.log10(boosted / dry)));
        lc.live.before = false;
        lc.live.solo = 0;
        EqCardProcessor sp2 = proc(lc, 1);
        short[] tones = new short[SR * 2];
        for (int i = 0; i < tones.length; i++) tones[i] = (short) (4000 * Math.sin(2 * Math.PI * 1000.0 * i / SR) + 4000 * Math.sin(2 * Math.PI * 9000.0 * i / SR));
        short[] alone = run(sp2, tones, 1, i -> lc.live.beat());
        double inBand = level(alone, 1000, SR, SR / 2) / level(tones, 1000, SR, SR / 2), outBand = level(alone, 9000, SR, SR / 2) / level(tones, 9000, SR, SR / 2);
        check(inBand > 0.7 && outBand < 0.1, f("hearing one band keeps its stretch (%.2f) and drops the rest (%.3f)", inBand, outBand));
        AudioFxCard left2 = card(false, new EqBand(EqBand.PEAK, true, 1000, 12, 0.5));
        left2.live = new EqLive();
        left2.live.before = true;
        left2.live.solo = 0;
        check(java.util.Arrays.equals(run(proc(left2, 1), noise, 1, null), run(proc(card(false, new EqBand(EqBand.PEAK, true, 1000, 12, 0.5)), 1), noise, 1, null)),
                "with the card closed (no beat), compare and hear-one-band do nothing");
        float[] seen = new float[2048];
        lc.live.latest(false, seen);
        boolean fed = false;
        for (float v : seen) fed |= v != 0;
        check(fed && !new String(lc.toJson().toString()).contains("live") && lc.copy().live == lc.live && lc.copy().equals(card2(lc)), "the spectrum is fed; the wire is shared by copies, never saved or compared");

        keys();
        System.out.println("EqCardTest: " + pass + " passed, " + fail + " failed");
        if (fail > 0) System.exit(1);
    }

    // ── EQ-1b: keys ──

    static void keys() throws Exception {
        AudioFxStack st = new AudioFxStack();
        AudioFxCard c = st.add(AudioFxTypes.EQ);
        new EqBand(EqBand.PEAK, true, 200, -12, 1).to(c, 0);
        c.addKey(1000);
        new EqBand(EqBand.PEAK, true, 3200, 12, 4).to(c, 0, 3000);
        check(c.keyTimes().equals(java.util.Arrays.asList(1000L, 3000L)), "changing a card with a key, elsewhere, makes the next key");
        EqBand mid = EqBand.all(c, 2000)[0], early = EqBand.all(c, 0)[0], late = EqBand.all(c, 9000)[0];
        check(Math.abs(mid.hz - 800) < 1 && Math.abs(mid.gainDb) < 0.01 && Math.abs(mid.q - 2) < 0.01,
                f("half-way in time is half-way by ear: 200 to 3200 Hz passes 800, -12 to +12 passes 0, Q 1 to 4 passes 2 (%.0f, %.2f, %.2f)", mid.hz, mid.gainDb, mid.q));
        check(Math.abs(early.hz - 200) < 0.1 && Math.abs(late.hz - 3200) < 0.1, "before the first and after the last it holds");
        check(AudioFxCard.fromJson(c.toJson()).equals(c) && c.copy().equals(c) && !AudioFxCard.fromJson(c.at(2000).toJson()).equals(c), "keys are saved, loaded and copied");
        AudioFxCard cut = c.copy();
        cut.moveKeys(2000);
        check(cut.keyTimes().equals(java.util.Arrays.asList(0L, 1000L)) && Math.abs(EqBand.all(cut, 0)[0].hz - 800) < 1 && Math.abs(EqBand.all(cut, 500)[0].hz - EqBand.all(c, 2500)[0].hz) < 1,
                "cut at 2 s: the second half starts where the sweep was and carries on");
        AudioFxCard one = c.copy();
        one.removeKey(3000);
        one.removeKey(1000);
        check(!one.hasKeys() && Math.abs(EqBand.of(one, 0).hz - 200) < 0.1, "taking the last key away leaves its setting, not a jump");

        // the sound: a 1 kHz tone while a deep notch-like dip sweeps past it; heard as the graph says at each moment
        AudioFxStack s2 = new AudioFxStack();
        AudioFxCard k = s2.add(AudioFxTypes.EQ);
        new EqBand(EqBand.PEAK, true, 1000, 0, 1).to(k, 0);
        k.addKey(0);
        new EqBand(EqBand.PEAK, true, 1000, 12, 1).to(k, 0, 4000);
        for (int mode = 0; mode < 3; mode++) {
            AudioFxCardChain ch = new AudioFxCardChain(s2);
            if (mode == 1) ch.setStartMs(1000);
            k.set("linear", mode == 2 ? 1 : 0);
            if (mode == 2) ch = new AudioFxCardChain(s2);
            ch.configure(new AudioProcessor.AudioFormat(SR, 1, C.ENCODING_PCM_16BIT));
            ch.flush();
            short[] tone = new short[SR * 3];
            for (int i = 0; i < tone.length; i++) tone[i] = (short) Math.round(4000 * Math.sin(2 * Math.PI * 1000 * i / SR));
            short[] out = run(ch, tone, 1, null);
            double worst = 0;
            for (int ms = 400; ms <= 2600; ms += 200) {
                int at = ms * 48 - 960;
                double heard = 20 * Math.log10(level(out, 1000, at, 1920) / level(tone, 1000, at, 1920));
                worst = Math.max(worst, Math.abs(heard - (ms + (mode == 1 ? 1000 : 0)) * 12 / 4000.0));
            }
            check(worst < 0.25, f("%s: the sound follows the keys (worst %.2f dB from the graph)", mode == 0 ? "a clip" : mode == 1 ? "a piece that starts 1 s in" : "Linear phase", worst));
        }
        // 20 Hz to 20 kHz between two keys, a second apart, with no clicks
        AudioFxCard sw = card(false, new EqBand(EqBand.PEAK, true, 20, 12, 2));
        sw.addKey(500);
        new EqBand(EqBand.PEAK, true, 20000, 12, 2).to(sw, 0, 1500);
        AudioFxStack s3 = new AudioFxStack();
        AudioFxCard c3 = s3.add(AudioFxTypes.EQ);
        for (int i = 0; i < EqBand.MAX; i++) EqBand.of(sw, i).to(c3, i);
        c3.copyKeys(sw);
        AudioFxCardChain ch = new AudioFxCardChain(s3);
        ch.configure(new AudioProcessor.AudioFormat(SR, 1, C.ENCODING_PCM_16BIT));
        ch.flush();
        short[] in = new short[SR * 2];
        for (int i = 0; i < in.length; i++) in[i] = (short) Math.round(4000 * Math.sin(2 * Math.PI * 200 * i / SR));
        short[] out = run(ch, in, 1, null);
        double jolt = 0;
        for (int i = 3; i < out.length; i++) jolt = Math.max(jolt, Math.abs(out[i] - 3.0 * out[i - 1] + 3.0 * out[i - 2] - out[i - 3]) / 4000);
        check(jolt < 0.02, f("a keyed sweep from 20 Hz to 20 kHz in a second has no clicks (%.4f)", jolt));
        // a reverb's mix can be keyed too
        AudioFxStack s4 = new AudioFxStack();
        AudioFxCard e = s4.add(AudioFxTypes.ECHO);
        e.set("mix", 0);
        e.addKey(0);
        e.setAt("mix", 1, 2000);
        AudioFxCardChain ec = new AudioFxCardChain(s4);
        ec.configure(new AudioProcessor.AudioFormat(SR, 1, C.ENCODING_PCM_16BIT));
        ec.flush();
        short[] clicks = new short[SR * 2];
        clicks[2400] = clicks[SR + 24000] = 10000;
        short[] eo = run(ec, clicks, 1, null);
        int d = 300 * 48;
        check(Math.abs(eo[2400 + d]) < 2300 && Math.abs(eo[SR + 24000 + d]) > 8000, "an echo keyed from none to full grows (" + eo[2400 + d] + " then " + eo[SR + 24000 + d] + ")");
    }

    static AudioFxCard card2(AudioFxCard c) { return AudioFxCard.fromJson(c.toJson()); }

    static int peak(short[] x) { int b = 0; for (int i = 0; i < x.length; i++) if (Math.abs(x[i]) > Math.abs(x[b])) b = i; return b; }
    static double rms(short[] x, int a, int b) { double s = 0; for (int i = a; i < b; i++) s += (double) x[i] * x[i]; return Math.sqrt(s / (b - a)); }

    /** Worst high-frequency jolt (the third difference) of a 200 Hz tone under a sweeping bell, against its level. */
    static double clicks(boolean smooth) throws Exception {
        int n = SR * 2;
        short[] in = new short[n];
        for (int i = 0; i < n; i++) in[i] = (short) Math.round(4000 * Math.sin(2 * Math.PI * 200 * i / SR));
        short[] out;
        if (smooth) {
            AudioFxCard c = card(false, new EqBand(EqBand.PEAK, true, 20, 12, 2));
            EqCardProcessor p = proc(c, 1);
            out = run(p, in, 1, i -> { c.set("f0", (float) (20 * Math.pow(1000, Math.max(0, Math.min(1, (i - SR / 2.0) / SR))))); p.setCard(c); });
        } else {
            out = new short[n];
            double[] k = new double[5];
            double s1 = 0, s2 = 0;
            for (int i = 0; i < n; i++) {
                if (i % 2048 == 0) new EqBand(EqBand.PEAK, true, 20 * Math.pow(1000, Math.max(0, Math.min(1, (i - SR / 2.0) / SR))), 12, 2).coefs(SR, k);
                double y = k[0] * in[i] + s1;
                s1 = k[1] * in[i] - k[3] * y + s2;
                s2 = k[2] * in[i] - k[4] * y;
                out[i] = (short) Math.round(y);
            }
        }
        double worst = 0;
        for (int i = 3; i < n; i++) worst = Math.max(worst, Math.abs(out[i] - 3.0 * out[i - 1] + 3.0 * out[i - 2] - out[i - 3]));
        return worst / 4000;
    }
}
