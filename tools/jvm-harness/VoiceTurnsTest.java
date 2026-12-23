package com.fadcam.ui.faditor.audio.fx;

import androidx.media3.common.C;
import androidx.media3.common.audio.AudioProcessor;

import com.fadcam.ui.faditor.transcript.PeopleNames;
import com.fadcam.ui.faditor.transcript.Transcript;
import com.fadcam.ui.faditor.transcript.TranscriptParagraphs;
import com.fadcam.ui.faditor.transcript.TranscriptWord;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Random;

/** W1-P014 (pick F3): two voices: who talks when, the quiet one brought up, a volume for each name; names stay on their words. */
public final class VoiceTurnsTest {
    static final int SR = 48000;
    static int pass, fail;
    static void check(boolean ok, String what) { System.out.println((ok ? "PASS  " : "FAIL  ") + what); if (ok) pass++; else fail++; }
    static String f(String s, Object... a) { return String.format(java.util.Locale.US, s, a); }

    /** The host talks 0 to 4 s, the guest, 12 dB quieter, 5 to 9 s, the host 9.2 to 12 s; the room hisses under it. */
    static final double[][] TALK = {{0, 4, 0.2}, {5, 9, 0.05}, {9.2, 12, 0.2}};

    static short[] sound(double[][] talk, double seconds) {
        Random r = new Random(5);
        short[] x = new short[(int) (seconds * SR)];
        for (int i = 0; i < x.length; i++) {
            double t = i / (double) SR, a = 0.0008;
            for (double[] k : talk) if (t >= k[0] && t < k[1] && (t - k[0]) % 0.4 < 0.32) a = k[2];   // words, with little gaps
            x[i] = (short) Math.round(Math.max(-1, Math.min(1, r.nextGaussian() * a)) * 32767);
        }
        return x;
    }

    static float[] levels(short[] x) {
        int n = SR * VoiceTurns.STEP_MS / 1000;
        float[] out = new float[(x.length + n - 1) / n];
        for (int i = 0; i < out.length; i++) {
            double s = 0;
            int to = Math.min(x.length, (i + 1) * n);
            for (int k = i * n; k < to; k++) s += (x[k] / 32768.0) * (x[k] / 32768.0);
            out[i] = VoiceTurns.db(s / (to - i * n));
        }
        return out;
    }

    static double db(short[] x, double fromS, double toS) {
        double s = 0;
        int a = (int) (fromS * SR), b = Math.min(x.length, (int) (toS * SR));
        for (int i = a; i < b; i++) s += (x[i] / 32768.0) * (x[i] / 32768.0);
        return 10 * Math.log10(s / (b - a));
    }

    static List<VoiceTurns.Turn> people(Object... p) {
        List<VoiceTurns.Turn> out = new ArrayList<>();
        for (int i = 0; i < p.length; i += 3) out.add(new VoiceTurns.Turn((Integer) p[i], (Integer) p[i + 1], 0, (String) p[i + 2]));
        return out;
    }

    static AudioFxStack stack(List<VoiceTurns.Turn> turns, boolean even) {
        AudioFxStack s = new AudioFxStack();
        AudioFxCard c = s.add(AudioFxTypes.VOICES);
        c.turns = turns;
        c.turnsOf = 7;
        if (even) c.set("even", 1);
        return s;
    }

    static short[] play(AudioFxStack s, long inMs, float speed, short[] in) throws Exception {
        AudioFxCardChain c = new AudioFxCardChain(s.onClip(inMs, speed));
        c.configure(new AudioProcessor.AudioFormat(SR, 1, C.ENCODING_PCM_16BIT));
        c.setSourceRate(speed);
        c.flush();
        return EqCardTest.run(c, in, 1, null);
    }

    static Transcript words(int n, long eachMs) {
        Transcript t = new Transcript();
        for (int i = 0; i < n; i++) t.words.add(new TranscriptWord("w" + i, i * eachMs, i * eachMs + eachMs - 50));
        return t;
    }

    public static void main(String[] a) throws Exception {
        short[] x = sound(TALK, 12);
        float[] lv = levels(x);

        // ── who talks when ──
        List<VoiceTurns.Turn> t = VoiceTurns.listen(lv, Collections.emptyList());
        check(t.size() == 3 && Math.abs(t.get(1).from - 5000) <= 100 && Math.abs(t.get(1).to - 9000) <= 150, "three turns, each where it is talked (" + t.size() + ")");
        check(Math.abs(t.get(0).db - t.get(1).db - 12) < 0.7, f("the guest is measured 12 dB quieter (%.1f)", t.get(0).db - t.get(1).db));
        List<VoiceTurns.Turn> named = VoiceTurns.listen(lv, people(0, 4500, "Joy", 4500, 9100, "Guest", 9100, 12000, "Joy"));
        check(named.size() == 3 && "Guest".equals(named.get(1).who) && "Joy".equals(named.get(2).who), "each turn has its name");
        check(VoiceTurns.listen(new float[0], Collections.emptyList()).isEmpty() && VoiceTurns.listen(levels(new short[SR]), Collections.emptyList()).isEmpty(), "silence: nobody talks");
        short[] on = sound(new double[][]{{0, 14, 0.2}, {14, 28, 0.06}}, 28);
        List<VoiceTurns.Turn> lon = VoiceTurns.listen(levels(on), Collections.emptyList());
        boolean gaps = true;
        for (VoiceTurns.Turn k : lon) gaps &= k.to - k.from <= 6000;
        check(gaps && lon.size() >= 5, "one who goes on and on is measured in parts of six seconds at most (" + lon.size() + ")");
        List<VoiceTurns.Turn> mid = VoiceTurns.listen(levels(on), people(0, 14000, "Joy", 14000, 28000, "Guest"));
        boolean at = false;
        for (VoiceTurns.Turn k : mid) at |= k.from == 14000 && "Guest".equals(k.who);
        check(at, "with no pause between them a turn still ends where the name does");

        // ── who is quieter ──
        VoiceTurns.Quieter q = VoiceTurns.quieter(named);
        check("Guest".equals(q.who) && Math.abs(q.byDb - 12) < 0.8, f("it says who is quieter, and by how much (%s %.1f)", q.who, q.byDb));
        check(VoiceTurns.quieter(t).who == null && Math.abs(VoiceTurns.quieter(t).byDb - 12) < 0.8, "without names: the quiet moments");
        check(VoiceTurns.quieter(VoiceTurns.listen(levels(sound(new double[][]{{0, 4, 0.2}, {5, 9, 0.2}}, 9)), Collections.emptyList())).byDb < 1, "an even talk is said to be even");

        // ── even out ──
        short[] y = play(stack(t, true), 0, 1, x);
        check(Math.abs(db(y, 0.2, 3.8) - db(y, 5.2, 8.8)) < 0.8, f("evened out, both are as loud (%.1f and %.1f)", db(y, 0.2, 3.8), db(y, 5.2, 8.8)));
        boolean same = true;
        for (int i = SR / 10; i < 3.9 * SR; i++) same &= x[i] == y[i];
        check(same, "the loud one is not touched, bit for bit");
        check(db(y, 4.3, 4.7) - db(x, 4.3, 4.7) < 0.1, "the room in the pause is not turned up");
        check(Arrays.equals(x, play(stack(t, false), 0, 1, x)), "the card with nothing set changes nothing, bit for bit");
        short[] far = sound(new double[][]{{0, 4, 0.3}, {5, 9, 0.0075}}, 9);
        List<VoiceTurns.Turn> ft = Arrays.asList(new VoiceTurns.Turn(0, 4000, -10, null), new VoiceTurns.Turn(5000, 9000, -42, null));
        check(db(play(stack(ft, true), 0, 1, far), 5.2, 8.8) - db(far, 5.2, 8.8) < 0.1, "what is 32 dB down is no talk: left alone");
        ft = Arrays.asList(new VoiceTurns.Turn(0, 4000, -10, null), new VoiceTurns.Turn(5000, 9000, -28, null));
        check(Math.abs(db(play(stack(ft, true), 0, 1, far), 5.2, 8.8) - db(far, 5.2, 8.8) - 12) < 0.3, "it comes up by 12 dB at most");

        // ── a volume for each ──
        AudioFxStack own = stack(named, false);
        own.get(0).setOwn("Guest", 6);
        y = play(own, 0, 1, x);
        check(Math.abs(db(y, 5.2, 8.8) - db(x, 5.2, 8.8) - 6) < 0.2 && Math.abs(db(y, 0.2, 3.8) - db(x, 0.2, 3.8)) < 0.02, "the guest up 6 dB, the host as before");
        own.get(0).setOwn("Joy", -12);
        y = play(own, 0, 1, x);
        check(Math.abs(db(y, 9.6, 11.8) - db(x, 9.6, 11.8) + 12) < 0.2, "the host down 12 dB, in every turn of theirs");
        own.get(0).set("even", 1);
        y = play(own, 0, 1, x);
        check(Math.abs(db(y, 5.2, 8.8) - db(y, 0.2, 3.8) - 18) < 0.8, "evened out first, then each by their own volume");
        own.get(0).setOwn("Joy", 0);
        check(!own.get(0).own().containsKey("Joy"), "a volume back at 0 is not kept");
        short[] hot = new short[SR];
        for (int i = 0; i < hot.length; i++) hot[i] = (short) (30000 * Math.sin(i * 0.05));
        AudioFxStack up = stack(Collections.singletonList(new VoiceTurns.Turn(0, 1000, -4, "Joy")), false);
        up.get(0).setOwn("Joy", 12);
        y = play(up, 0, 1, hot);
        int jump = 0;
        for (int i = 1; i < y.length; i++) if (Integer.signum(y[i]) * Integer.signum(y[i - 1]) < 0) jump = Math.max(jump, Math.abs(y[i] - y[i - 1]));
        check(jump < 32000, "turned up into the top it bends, it does not wrap round");

        // ── cuts, trims, speed ──
        short[] later = Arrays.copyOfRange(x, 5 * SR, 12 * SR);
        y = play(stack(t, true), 5000, 1, later);
        check(Math.abs(db(y, 0.2, 3.8) - db(later, 0.2, 3.8) - 12) < 0.8 && Math.abs(db(y, 4.6, 6.8) - db(later, 4.6, 6.8)) < 0.05, "a piece from the middle has its own turns");
        y = play(stack(t, true), 5000, 2, later);
        check(Math.abs(db(y, 0.2, 3.8) - db(later, 0.2, 3.8) - 12) < 0.8 && Math.abs(db(y, 4.6, 6.8) - db(later, 4.6, 6.8)) < 0.05, "at twice the speed too");

        // ── saved ──
        AudioFxStack s = stack(named, true);
        s.get(0).setOwn("Guest", 3.5f);
        AudioFxStack back = AudioFxStack.fromJson(com.google.gson.JsonParser.parseString(s.toJson().toString()).getAsJsonObject());
        check(back.equals(s) && back.get(0).turns.equals(named) && back.get(0).turnsOf == 7 && back.get(0).own().get("Guest") == 3.5f, "saved and opened: the same card, the same turns");
        check(Arrays.equals(play(s, 0, 1, x), play(back, 0, 1, x)), "and the same sound, with nothing measured again");
        AudioFxStack copy = s.copy();
        copy.get(0).setOwn("Guest", 0);
        check(!copy.equals(s) && s.get(0).own().containsKey("Guest"), "a copy is its own");
        AudioFxStack old = new AudioFxStack();
        old.add(AudioFxTypes.ECHO);
        check(!old.toJson().toString().contains("own") && !old.toJson().toString().contains("turns"), "other cards are saved as before");

        // ── names stay on their words ──
        Transcript w = words(60, 500);
        w.setParagraphSpeaker(0, "Joy");
        PeopleNames.name(w, 20, 34, "Guest");
        String[] who = PeopleNames.each(w);
        check("Joy".equals(who[19]) && "Guest".equals(who[20]) && "Guest".equals(who[34]) && "Joy".equals(who[35]) && "Joy".equals(who[59]), "a stretch of words gets another name, the rest keep theirs");
        check(TranscriptParagraphs.of(w).paragraphCount() == 3, "it is a paragraph of its own");
        check(PeopleNames.all(who).equals(Arrays.asList("Joy", "Guest")), "everybody, in the order they talk");
        w.setChapterTitle(1, "The question");
        PeopleNames.Kept kept = new PeopleNames.Kept(w);
        PeopleNames.toggleBreak(w, 9);
        check(Arrays.equals(who, PeopleNames.each(w)) && "The question".equals(w.getChapterTitle(2)) && w.getChapterTitle(1) == null, "a break before them moves no name and no chapter");
        PeopleNames.toggleBreak(w, 9);
        check(Arrays.equals(who, PeopleNames.each(w)) && "The question".equals(w.getChapterTitle(1)), "and taking it out moves none");
        PeopleNames.name(w, 0, 59, null);
        check(PeopleNames.all(PeopleNames.each(w)).isEmpty(), "every name taken off");
        kept.putBack();
        check(Arrays.equals(who, PeopleNames.each(w)) && "The question".equals(w.getChapterTitle(1)), "Undo puts them all back");

        System.out.println("VoiceTurnsTest: " + pass + " passed, " + fail + " failed");
        if (fail > 0) System.exit(1);
    }
}
