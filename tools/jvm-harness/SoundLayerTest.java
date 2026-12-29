package com.fadcam.ui.faditor.audio.fx;

import android.net.Uri;

import androidx.media3.common.C;
import androidx.media3.common.audio.AudioProcessor;

import com.fadcam.ui.faditor.audio.bus.SoundLayers;
import com.fadcam.ui.faditor.model.AdjustmentLayer;
import com.fadcam.ui.faditor.model.AudioClip;
import com.fadcam.ui.faditor.model.Clip;
import com.fadcam.ui.faditor.model.Timeline;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Random;

/**
 * GEN-1: adjustment layers for sound. A layer on each sound equals the layer on their mix, touches nothing outside its span,
 * reaches only what is beneath it, and its keys stay on their sound through trims and cuts. EQ-1b: the timeline's key marks.
 */
public final class SoundLayerTest {
    static final int SR = 48000;
    static int pass, fail;
    static void check(boolean ok, String what) { System.out.println((ok ? "PASS  " : "FAIL  ") + what); if (ok) pass++; else fail++; }
    static String f(String s, Object... a) { return String.format(java.util.Locale.US, s, a); }

    static short[] noise(long seed, int n, double level) {
        Random r = new Random(seed);
        short[] x = new short[n];
        double a = 0;
        for (int i = 0; i < n; i++) { a += (r.nextGaussian() - a) * 0.3; x[i] = (short) Math.max(-32768, Math.min(32767, a * level)); }
        return x;
    }

    static short[] run(AudioProcessor p, short[] in) throws Exception {
        p.configure(new AudioProcessor.AudioFormat(SR, 1, C.ENCODING_PCM_16BIT));
        p.flush();
        return EqCardTest.run(p, in, 1, null);
    }

    static AudioFxStack three() {
        AudioFxStack s = new AudioFxStack();
        AudioFxCard eq = s.add(AudioFxTypes.EQ);
        new EqBand(EqBand.PEAK, true, 700, 7, 1).to(eq, 0);
        new EqBand(EqBand.LOW_CUT, true, 120, 0, 0.7).to(eq, 1);
        s.add(AudioFxTypes.ECHO).set("delayMs", 180);
        s.add(AudioFxTypes.REVERB).set("mix", 0.4f);
        return s;
    }

    static double worst(short[] a, short[] b, int from, int to) {
        double w = 0;
        for (int i = from; i < to; i++) w = Math.max(w, Math.abs(a[i] - b[i]));
        return w;
    }

    static List<SoundLayerChain.Span> one(AudioFxStack s, long from, long to) {
        return Collections.singletonList(new SoundLayerChain.Span(SoundLayerChain.runnable(s), from, to, from));
    }

    public static void main(String[] args) throws Exception {
        int n = SR * 3;
        short[] voice = noise(1, n, 9000), music = noise(2, n, 7000), both = new short[n];
        for (int i = 0; i < n; i++) both[i] = (short) (voice[i] + music[i]);
        List<SoundLayerChain.Span> span = one(three(), 1000, 2200);

        short[] v = run(SoundLayerChain.fixed(span, 0), voice), m = run(SoundLayerChain.fixed(span, 0), music), b = run(SoundLayerChain.fixed(span, 0), both);
        double off = 0, changed = 0;
        for (int i = 0; i < n; i++) { off = Math.max(off, Math.abs(v[i] + m[i] - b[i])); changed = Math.max(changed, Math.abs(b[i] - both[i])); }
        check(off <= 6 && changed > 3000, f("EQ, echo and room on each sound add up to the same as on the mix (off by %.0f of 32768; the layer moves it by %.0f)", off, changed));
        AudioFxStack tone = new AudioFxStack();
        tone.add(AudioFxTypes.TONE).set("level", 0.3f);
        short[] t = run(new AudioFxCardChain(tone), voice), t2 = run(new AudioFxCardChain(tone), music), tb = run(new AudioFxCardChain(tone), both);
        check(Math.abs(EqCardTest.rms(add(t, t2), 0, n) - EqCardTest.rms(tb, 0, n)) > 500, "control: a tone does not (it would be made once per sound), which is why a layer does not offer it");
        check(SoundLayerChain.runnable(tone).isEmpty(), "and one that got onto a layer is left out");

        check(worst(v, voice, 0, SR) == 0 && worst(v, voice, (int) (2.206 * SR), n) == 0, "outside the layer every sample is the sound's own");
        short[] low = new short[n];
        for (int i = 0; i < n; i++) low[i] = (short) Math.round(8000 * Math.sin(2 * Math.PI * 110 * i / SR));
        AudioFxStack lift = new AudioFxStack();
        new EqBand(EqBand.PEAK, true, 110, 9, 1).to(lift.add(AudioFxTypes.EQ), 0);
        short[] in = run(SoundLayerChain.fixed(one(lift, 1003, 2207), 0), low), hard = low.clone(), whole = run(SoundLayerChain.fixed(one(lift, 0, 9000), 0), low);
        for (int i = 1003 * 48; i < 2207 * 48; i++) hard[i] = whole[i];
        check(jolt(in) < 60 && jolt(hard) > 10 * jolt(in), f("it comes in and goes out without a click (%.0f; switched hard it would be %.0f)", jolt(in), jolt(hard)));

        // a piece that starts part-way in hears the same layer, and buffers of any size make no difference
        short[] late = run(SoundLayerChain.fixed(span, 700), Arrays.copyOfRange(voice, 700 * 48, n));
        check(worst(late, Arrays.copyOfRange(v, 700 * 48, n), 0, late.length) == 0, "a piece that starts 0.7 s in gets the layer in the same place, sample for sample");

        // keys on the layer's own clock
        AudioFxStack keyed = new AudioFxStack();
        AudioFxCard k = keyed.add(AudioFxTypes.EQ);
        new EqBand(EqBand.PEAK, true, 1000, 0, 1).to(k, 0);
        k.addKey(0);
        new EqBand(EqBand.PEAK, true, 1000, 12, 1).to(k, 0, 2000);
        short[] sine = new short[n];
        for (int i = 0; i < n; i++) sine[i] = (short) Math.round(4000 * Math.sin(2 * Math.PI * 1000 * i / SR));
        short[] ks = run(SoundLayerChain.fixed(one(keyed, 500, 2900), 0), sine);
        double bad = 0;
        for (int ms = 700; ms <= 2300; ms += 200) {
            double heard = 20 * Math.log10(EqCardTest.level(ks, 1000, ms * 48 - 960, 1920) / EqCardTest.level(sine, 1000, ms * 48 - 960, 1920));
            bad = Math.max(bad, Math.abs(heard - (ms - 500) * 12 / 2000.0));
        }
        check(bad < 0.25, f("its keys count from the layer's start (worst %.2f dB)", bad));

        // a knob moved while playing does not restart the echo
        List<List<SoundLayerChain.Span>> now = new java.util.ArrayList<>(Collections.singletonList(span));
        SoundLayerChain live = new SoundLayerChain(() -> now.get(0), null);
        live.configure(new AudioProcessor.AudioFormat(SR, 1, C.ENCODING_PCM_16BIT));
        live.flush();
        AudioFxStack moved = three();
        moved.get(1).set("mix", 0.36f);
        short[] lv = EqCardTest.run(live, voice, 1, i -> { if (i > 1.5 * SR) now.set(0, movedSpan(moved)); });
        check(lv.length == n && worst(lv, v, 0, (int) (1.45 * SR)) == 0 && EqCardTest.rms(lv, (int) (1.6 * SR), 2 * SR) > 0.9 * EqCardTest.rms(v, (int) (1.6 * SR), 2 * SR),
                "a knob moved while it plays carries on, echo and all");

        // the playhead-driven preview (the film's player)
        long[] head = {0};
        SoundLayerChain film = new SoundLayerChain(() -> span, () -> head[0]);
        film.configure(new AudioProcessor.AudioFormat(SR, 1, C.ENCODING_PCM_16BIT));
        film.flush();
        short[] fl = EqCardTest.run(film, voice, 1, i -> head[0] = i / 48);
        double inside = EqCardTest.rms(sub(fl, voice), (int) (1.3 * SR), 2 * SR), outside = EqCardTest.rms(sub(fl, voice), 0, (int) (0.9 * SR));
        check(outside == 0 && inside > 500, "told by the playhead it is heard inside the layer and not before");

        model();
        marks();
        System.out.println("SoundLayerTest: " + pass + " passed, " + fail + " failed");
        if (fail > 0) System.exit(1);
    }

    /** The sharpest corner in a smooth sound. */
    static double jolt(short[] x) {
        double w = 0;
        for (int i = 2; i < x.length; i++) w = Math.max(w, Math.abs(x[i] - 2.0 * x[i - 1] + x[i - 2]));
        return w;
    }

    static List<SoundLayerChain.Span> movedCache;
    static List<SoundLayerChain.Span> movedSpan(AudioFxStack s) { if (movedCache == null) movedCache = one(s, 1000, 2200); return movedCache; }
    static short[] add(short[] a, short[] b) { short[] o = new short[a.length]; for (int i = 0; i < o.length; i++) o[i] = (short) (a[i] + b[i]); return o; }
    static short[] sub(short[] a, short[] b) { short[] o = new short[b.length]; for (int i = 0; i < o.length; i++) o[i] = (short) (a[i] - b[i]); return o; }

    // ── the layer in a project ──

    static void model() {
        AdjustmentLayer a = new AdjustmentLayer();
        a.setStartMs(2000);
        a.setDurationMs(6000);
        AudioFxCard c = a.getAudioFx().add(AudioFxTypes.EQ);
        c.addKey(1000);
        c.setAt("g0", 9, 5000);
        AdjustmentLayer back = AdjustmentLayer.fromJson(a.toJson());
        check(back != null && back.getAudioFx().equals(a.getAudioFx()) && back.soundKeysFromMs() == 2000 && a.copy().getAudioFx().equals(a.getAudioFx())
                && a.copy().getAudioFx() != a.getAudioFx() && !new AdjustmentLayer().toJson().has("audioFx"), "saved, loaded and copied; a layer without sound cards saves as before");
        a.setStartMs(3000);
        check(a.soundKeysFromMs() == 3000, "moving the layer carries its keys along");
        a.trimStartMs(5000);
        check(a.soundKeysFromMs() == 3000 && a.getAudioFx().get(0).keyTimes().equals(Arrays.asList(1000L, 5000L))
                && AdjustmentLayer.fromJson(a.toJson()).soundKeysFromMs() == 3000, "trimming its front leaves them on their sound");
        a.trimStartMs(3000);
        check(a.soundKeysFromMs() == 3000 && a.getAudioFx().get(0).keyTimes().equals(Arrays.asList(1000L, 5000L)), "and undoing the trim is exact");
        a.trimStartMs(1000);
        check(a.soundKeysFromMs() + a.getAudioFx().get(0).keyTimes().get(0) == 4000, "pulled out to the left, still on their sound");
        for (long[] t : new long[][]{{3000, 500}, {3000, 4500}, {500, 0}}) {     // from here, to there; undone, it is as it was
            a.trimStartMs(t[0]);
            String was = a.toJson().toString();
            long keysFrom = a.soundKeysFromMs();
            a.trimStartMs(t[1]);
            a.restoreStartMs(t[0], keysFrom);
            check(a.toJson().toString().equals(was), "a trim from " + t[0] + " to " + t[1] + " undone leaves nothing behind");
        }
        AdjustmentLayer second = back.copy();
        second.trimStartMs(5000);
        check(second.soundKeysFromMs() == 2000 && Math.abs(second.getAudioFx().get(0).getAt("g0", 3000) - back.getAudioFx().get(0).getAt("g0", 3000)) < 1e-6, "cut in two, the second half carries on where the first left off");

        // who is beneath
        Timeline tl = new Timeline();
        Clip film = new Clip(Uri.EMPTY, 10_000);
        tl.addClip(film);
        tl.addAudioClip(new AudioClip(Uri.EMPTY, 10_000));
        check(SoundLayers.over(tl, null).isEmpty(), "no layer, nothing to run");
        AdjustmentLayer l = new AdjustmentLayer();
        l.setLayerId("lane-b");
        l.setStartMs(1000);
        l.setDurationMs(4000);
        tl.addAdjustmentLayer(l);
        check(SoundLayers.over(tl, null).isEmpty(), "a picture-only layer leaves sound alone");
        l.getAudioFx().add(AudioFxTypes.REVERB);
        check(SoundLayers.over(tl, null).size() == 1 && SoundLayers.over(tl, null).get(0).startMs == 1000 && SoundLayers.over(tl, null).get(0).endMs == 5000, "with a sound card it covers the film and the sound lanes, for its span");
        l.setHidden(true);
        check(SoundLayers.over(tl, null).isEmpty(), "hidden, it is not heard");
        l.setHidden(false);
        l.setDurationMs(0);
        check(SoundLayers.over(tl, null).get(0).endMs == Long.MAX_VALUE, "an open-ended layer runs to the end");
        List<SoundLayerChain.Span> s = SoundLayers.over(tl, null);
        List<AudioProcessor> chain = new java.util.ArrayList<>();
        SoundLayers.addTo(chain, s, 0, 900);
        check(chain.isEmpty(), "a piece the layer does not reach is built exactly as before");
        SoundLayers.addTo(chain, s, 500, 900);
        check(chain.size() == 1 && chain.get(0) instanceof SoundLayerChain, "one it reaches gets it");
        SoundLayers.Preview.sync(tl, 0);
        List<SoundLayerChain.Span> held = SoundLayers.Preview.beneathAll();
        SoundLayers.Preview.sync(tl, 50);
        check(held == SoundLayers.Preview.beneathAll() && held.size() == 1, "while nothing changes the players keep the same cards");
        l.getAudioFx().get(0).set("mix", 0.9f);
        SoundLayers.Preview.sync(tl, 100);
        check(held != SoundLayers.Preview.beneathAll(), "and hear a changed one at the next tick");
    }

    // ── what the timeline shows ──

    static void marks() {
        AudioFxStack s = new AudioFxStack();
        AudioFxCard e = s.add(AudioFxTypes.EQ), r = s.add(AudioFxTypes.REVERB);
        e.addKey(1000);
        e.addKey(4000);
        r.addKey(1040);
        r.addKey(6000);
        Bleep.toggle(s, 2000, 2400);
        Bleep.toggle(s, 3000, 3300);
        SoundKeyMarks m = SoundKeyMarks.of(s);
        check(m.keys.equals(Arrays.asList(1000L, 4000L, 6000L)), "one mark a moment, across a sound's cards " + m.keys);
        check(m.bleeps.size() == 2 && m.bleeps.get(0)[0] == 2000 && m.bleeps.get(0)[1] == 2402 && m.bleeps.get(1)[0] == 3000, "a bleeped word is one bar over the word, not four keys");
    }
}
