package com.fadcam.ui.faditor.audio.fx;

import androidx.media3.common.C;
import androidx.media3.common.audio.AudioProcessor;

import com.fadcam.ui.faditor.waveform.Fft;

import java.util.Random;

/** GEN-1: the Tone card's pitch, evenness, clean corners, keys to the sample, cover, and its place among the other cards. */
public final class ToneCardTest {
    static final int SR = 48000;
    static int pass, fail;
    static void check(boolean ok, String what) { System.out.println((ok ? "PASS  " : "FAIL  ") + what); if (ok) pass++; else fail++; }
    static String f(String s, Object... a) { return String.format(java.util.Locale.US, s, a); }

    static AudioFxCard tone(AudioFxStack s, int wave, double hz, double level, double cover) {
        AudioFxCard c = s.add(AudioFxTypes.TONE);
        c.set("wave", wave);
        c.set("hz", (float) hz);
        c.set("level", (float) level);
        c.set("cover", (float) cover);
        return c;
    }

    static short[] play(AudioFxStack s, short[] in, int ch) throws Exception {
        AudioFxCardChain c = new AudioFxCardChain(s);
        c.configure(new AudioProcessor.AudioFormat(SR, ch, C.ENCODING_PCM_16BIT));
        c.flush();
        return EqCardTest.run(c, in, ch, null);
    }

    static double rms(short[] x, int a, int b) { return EqCardTest.rms(x, a, b); }

    /** The strongest thing that is not a harmonic of {@code hz}, against the fundamental, dB. */
    static double whistle(short[] x, double hz) {
        int n = 32768;
        float[] re = new float[n], im = new float[n];
        for (int i = 0; i < n; i++) re[i] = (float) (x[4800 + i] * (0.42 - 0.5 * Math.cos(2 * Math.PI * i / n) + 0.08 * Math.cos(4 * Math.PI * i / n)));
        Fft.transform(re, im);
        double main = 0, other = 0;
        for (int k = 20; k < n / 2; k++) {
            double m = Math.hypot(re[k], im[k]), at = k * (double) SR / n, near = Math.abs(at - Math.round(at / hz) * hz);
            if (near < 8 && at > hz / 2) main = Math.max(main, m);
            else if (at < hz * 0.93) other = Math.max(other, m);   // below the note: nothing belongs there
        }
        return 20 * Math.log10(other / main);
    }

    public static void main(String[] args) throws Exception {
        nudges();
        short[] silence = new short[SR * 2];
        double[] loud = new double[ToneProcessor.WAVES];
        for (int w = 0; w < ToneProcessor.WAVES; w++) {
            AudioFxStack s = new AudioFxStack();
            tone(s, w, 440, 0.5, 0);
            short[] x = play(s, silence, 1);
            loud[w] = 20 * Math.log10(rms(x, SR / 2, SR * 3 / 2) / 32768);
            if (w > ToneProcessor.SAW) continue;
            int turns = 0;
            for (int i = SR / 2 + 1; i <= SR * 3 / 2; i++) if (x[i - 1] < 0 && x[i] >= 0) turns++;
            check(Math.abs(turns - 440) <= 1, f("wave %d at 440 Hz turns 440 times a second (%d)", w, turns));
        }
        double lo = 99, hi = -99;
        for (double v : loud) { lo = Math.min(lo, v); hi = Math.max(hi, v); }
        check(hi - lo < 3, f("all six waves are about as loud (within %.1f dB): %s", hi - lo, java.util.Arrays.toString(loud)));

        AudioFxStack saw = new AudioFxStack();
        tone(saw, ToneProcessor.SAW, 4300, 0.5, 0);
        double clean = whistle(play(saw, silence, 1), 4300);
        short[] naive = new short[SR * 2];
        for (int i = 0; i < naive.length; i++) naive[i] = (short) (14000 * (2 * ((i * 4300.0 / SR) % 1) - 1));
        double rough = whistle(naive, 4300);
        check(clean < -35 && clean < rough - 12, f("a high saw does not whistle (%.0f dB; without rounded corners %.0f)", clean, rough));

        // over the clip, and in place of it
        short[] clip = new short[SR * 2];
        Random r = new Random(2);
        for (int i = 0; i < clip.length; i++) clip[i] = (short) (r.nextGaussian() * 4000);
        AudioFxStack off = new AudioFxStack();
        tone(off, 0, 1000, 0, 0);
        check(java.util.Arrays.equals(clip, play(off, clip, 2)), "at volume 0 the clip passes untouched, bit for bit");
        AudioFxStack over = new AudioFxStack(), cover = new AudioFxStack();
        tone(over, 0, 1000, 0.3, 0);
        tone(cover, 0, 1000, 0.3, 1);
        short[] o = play(over, clip, 1), c = play(cover, clip, 1), bare = play(cover, silence, 1);
        double worst = 0;
        for (int i = 0; i < clip.length; i++) worst = Math.max(worst, Math.abs(o[i] - clip[i] - bare[i]));
        check(worst <= 1, f("laid over the clip: clip plus tone, sample for sample (off by %.0f)", worst));
        check(java.util.Arrays.equals(c, bare), "covering the clip: only the tone is left");

        // keys to the sample: silent, then a bleep from 500.0 to 900.0 ms with 2 ms edges
        AudioFxStack b = new AudioFxStack();
        AudioFxCard k = tone(b, 0, 1000, 0, 0);
        k.addKey(500);
        k.addKey(502);
        k.setAt("level", 0.5f, 502 + 100);
        k.removeKey(602);
        for (long[] at : new long[][]{{502, 1}, {898, 1}, {900, 0}}) { k.addKey(at[0]); }
        put(k, 500, 0, 0);
        put(k, 502, 0.5f, 1);
        put(k, 898, 0.5f, 1);
        put(k, 900, 0, 0);
        short[] x = play(b, clip, 1);
        boolean before = true, after = true;
        for (int i = 0; i < 500 * 48; i++) before &= x[i] == clip[i];
        for (int i = 900 * 48 + 16; i < clip.length; i++) after &= x[i] == clip[i];
        check(before && after, "a bleep starts and stops on its keys: every sample outside it is the clip's own");
        double in = EqCardTest.level(x, 1000, 510 * 48, 380 * 48), want = EqCardTest.level(bare, 1000, 510 * 48, 380 * 48) * 0.5 / 0.3;
        check(Math.abs(20 * Math.log10(in / want)) < 0.05, f("inside it is the tone at its volume (%.3f dB off)", 20 * Math.log10(in / want)));
        AudioFxStack g = new AudioFxStack();
        AudioFxCard sweep = tone(g, 0, 200, 0.5, 0);
        sweep.addKey(0);
        sweep.addKey(1600);
        sweep.setAt("hz", 3200, 1600);
        short[] sw = play(g, silence, 1);
        double turnsAt = 0;
        for (int i = 780 * 48; i < 820 * 48; i++) if (sw[i - 1] < 0 && sw[i] >= 0) turnsAt++;
        check(Math.abs(turnsAt / 0.04 - 800) <= 26, f("half-way through a sweep from 200 to 3200 Hz it sounds 800 (%.0f)", turnsAt / 0.04));

        // order: what is above feeds what is below
        AudioFxStack te = new AudioFxStack(), et = new AudioFxStack();
        tone(te, 0, 1000, 0.3, 1);
        AudioFxCard eq1 = te.add(AudioFxTypes.EQ);
        new EqBand(EqBand.PEAK, true, 1000, -18, 0.7).to(eq1, 0);
        AudioFxCard eq2 = et.add(AudioFxTypes.EQ);
        new EqBand(EqBand.PEAK, true, 1000, -18, 0.7).to(eq2, 0);
        tone(et, 0, 1000, 0.3, 1);
        double under = 20 * Math.log10(rms(play(te, silence, 1), SR / 2, SR) / rms(play(et, silence, 1), SR / 2, SR));
        check(Math.abs(under + 18) < 0.3, f("a tone above an EQ goes through it; below it, it does not (%.1f dB)", under));

        AudioFxStack lit = new AudioFxStack();
        AudioFxCard lc = tone(lit, 0, 500, 0.5, 0);
        lc.live = new EqLive();
        lc.live.beat();
        play(lit, silence, 1);
        float peak = lc.live.takeLoudest();
        check(Math.abs(peak - 0.5f) < 0.02f && lc.live.takeLoudest() == 0, f("a card on screen knows how loud it is (%.2f)", peak));

        bleeps(clip);
        System.out.println("ToneCardTest: " + pass + " passed, " + fail + " failed");
        if (fail > 0) System.exit(1);
    }

    /** Words bleeped out and brought back, one card for all of them. */
    static void bleeps(short[] clip) throws Exception {
        AudioFxStack s = new AudioFxStack();
        check(Bleep.toggle(s, 400, 700) && Bleep.toggle(s, 1200, 1500) && s.size() == 1, "two words bleeped: one card");
        check(Bleep.at(s, 550) && !Bleep.at(s, 300) && !Bleep.at(s, 900) && Bleep.at(s, 1300) && !Bleep.at(s, 1600), "bleeped where the words are, clear between");
        short[] x = play(s, clip, 1);
        boolean own = true;
        for (int i = 0; i < clip.length; i++) {
            double ms = i / 48.0;
            if (ms < 397.5 || (ms > 702.5 && ms < 1197.5) || ms > 1502.5) own &= x[i] == clip[i];
        }
        double left = 0;
        for (int i = 410 * 48; i < 690 * 48; i++) left += x[i] == clip[i] ? 1 : 0;
        check(own && left < 100, "every sample outside the words is the recording's own; inside, none of the recording is left");
        check(EqCardTest.level(x, 1000, 420 * 48, 240 * 48) > 100 * EqCardTest.level(clip, 1000, 420 * 48, 240 * 48) / 100, "a 1 kHz tone stands in for it");
        Bleep.toggle(s, 700, 1200);
        check(Bleep.at(s, 701) && Bleep.at(s, 1199) && Bleep.at(s, 700), "the word between two bleeped ones joins up");
        Bleep.toggle(s, 700, 1200);
        check(!Bleep.at(s, 950) && Bleep.at(s, 690) && Bleep.at(s, 1210), "clearing it leaves its neighbours bleeped");
        Bleep.toggle(s, 400, 700);
        check(!Bleep.at(s, 550) && s.size() == 1, "one word back");
        Bleep.toggle(s, 1200, 1500);
        check(s.isEmpty() && java.util.Arrays.equals(play(s, clip, 1), clip), "all words back: the card is gone and the clip is as it was");
        AudioFxStack t = new AudioFxStack();
        Bleep.toggle(t, 0, 300);
        AudioFxStack cut = t.copy();
        cut.moveKeys(200);
        check(Bleep.at(t, 0) && Bleep.at(cut, 50) && !Bleep.at(cut, 150), "a bleep at the very start, and after a cut, stays on its word");
    }

    /** The preview's clock as the player drives it: seek(), then nudge() for the drift lock's change of speed. */
    static final class Clock implements com.fadcam.ui.faditor.export.VolumeAudioProcessor.StreamClock {
        boolean seeking = true;
        long us;
        @Override public long nextInputClipUs() { return us; }
        @Override public boolean carriesOn() { return !seeking; }
    }

    /** Plays {@code in} through {@code c} in 1024s, with the player's drain and flush after sample {@code at}. */
    static short[] nudged(AudioProcessor c, Clock k, short[] in, int at, boolean seek) throws Exception {
        java.io.ByteArrayOutputStream all = new java.io.ByteArrayOutputStream();
        c.configure(new AudioProcessor.AudioFormat(SR, 1, C.ENCODING_PCM_16BIT));
        c.flush();
        for (int i = 0; i < in.length; i += 1024) {
            if (i == at) {
                c.queueEndOfStream();
                take(c, all);
                k.seeking = seek;
                k.us = i * 1_000_000L / SR;
                c.flush();
                k.seeking = false;
            }
            int n = Math.min(1024, in.length - i);
            java.nio.ByteBuffer b = java.nio.ByteBuffer.allocateDirect(n * 2).order(java.nio.ByteOrder.nativeOrder());
            b.asShortBuffer().put(in, i, n);
            c.queueInput(b);
            k.seeking = false;
            take(c, all);
        }
        c.queueEndOfStream();
        take(c, all);
        short[] x = new short[all.size() / 2];
        java.nio.ByteBuffer.wrap(all.toByteArray()).order(java.nio.ByteOrder.nativeOrder()).asShortBuffer().get(x);
        return x;
    }

    static void take(AudioProcessor c, java.io.ByteArrayOutputStream into) {
        java.nio.ByteBuffer b = c.getOutput();
        byte[] x = new byte[b.remaining()];
        b.get(x);
        into.write(x, 0, x.length);
    }

    /** Found on the Note 9 (12-22): the preview's drift lock nudges the speed, the player flushes, and the tone began again. */
    static void nudges() throws Exception {
        short[] clip = new short[1024 * 96];
        Random r = new Random(3);
        for (int i = 0; i < clip.length; i++) clip[i] = (short) (6000 * Math.sin(i * 0.02) * ((i / 12000) % 2) + 300 * r.nextGaussian());
        String[] names = {"a sliding tone", "pink noise", "an EQ", "an echo", "a room"};
        for (int w = 0; w < names.length; w++) {
            short[][] got = new short[3][];
            for (int run = 0; run < 3; run++) {
                AudioFxStack s = new AudioFxStack();
                if (w == 0) { AudioFxCard c = tone(s, 0, 300, 0.4, 0); c.addKey(500); c.setAt("hz", 1800, 1900); }
                if (w == 1) tone(s, ToneProcessor.PINK, 300, 0.4, 0);
                if (w == 2) new EqBand(EqBand.PEAK, true, 300, 12, 4).to(s.add(AudioFxTypes.EQ), 0);
                if (w == 3) s.add(AudioFxTypes.ECHO);
                if (w == 4) s.add(AudioFxTypes.REVERB);
                AudioFxCardChain c = new AudioFxCardChain(s);
                Clock k = new Clock();
                c.setStreamClock(k);
                got[run] = nudged(c, k, clip, run == 0 ? -1 : 1024 * 48, run == 2);
            }
            check(java.util.Arrays.equals(got[0], got[1]), names[w] + " goes on through a speed nudge without a seam, sample for sample");
            if (w == 3) check(!java.util.Arrays.equals(got[0], got[2]), "after a seek its old echoes are gone, as before");
        }
        AudioFxStack lin = new AudioFxStack();
        AudioFxCard q = lin.add(AudioFxTypes.EQ);
        q.set("linear", 1);
        new EqBand(EqBand.PEAK, true, 300, 6, 1).to(q, 0);
        AudioFxCardChain c = new AudioFxCardChain(lin);
        Clock k = new Clock();
        c.setStreamClock(k);
        check(nudged(c, k, clip, 1024 * 48, false).length == clip.length, "Linear phase plays out what it held and starts again: nothing lost or added");
        // the layers above
        short[][] got = new short[2][];
        for (int run = 0; run < 2; run++) {
            AudioFxStack s = new AudioFxStack();
            s.add(AudioFxTypes.ECHO);
            java.util.List<SoundLayerChain.Span> over = java.util.List.of(new SoundLayerChain.Span(s, 200, 1800, 200));
            SoundLayerChain l = new SoundLayerChain(() -> over, null);
            Clock m = new Clock();
            l.place(0, 1f, m);
            got[run] = nudged(l, m, clip, run == 0 ? -1 : 1024 * 48, false);
        }
        check(java.util.Arrays.equals(got[0], got[1]) && !java.util.Arrays.equals(got[0], clip), "nor does an adjustment layer's echo stop");
    }

    static void put(AudioFxCard c, long ms, float level, float cover) {
        c.putKey(ms, java.util.Map.of("level", level, "cover", cover));
    }
}
