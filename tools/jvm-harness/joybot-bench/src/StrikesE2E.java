import com.fadcam.ui.faditor.model.AudioClip;
import com.fadcam.ui.faditor.model.Clip;
import com.fadcam.ui.faditor.project.ProjectStorage;
import com.fadcam.ui.faditor.transcript.NamedTranscript;
import com.fadcam.ui.faditor.transcript.Transcript;
import com.fadcam.ui.faditor.transcript.TranscriptWord;

import java.io.File;
import java.util.ArrayList;
import java.util.List;

/**
 * STU-botstrike: "strike the words old house" through the real chat loop. He answers that they are skipped when it plays, so they are
 * cut out of the clip or the sound as the same words struck by hand are, a silence cut before stays cut, and brought back they are in.
 *
 * Run: bash tools/jvm-harness/run-joybot-bench.sh --strikes
 */
final class StrikesE2E {
    private static Transcript words(Object[]... w) {
        Transcript t = new Transcript();
        for (Object[] x : w) t.words.add(new TranscriptWord((String) x[0], ((Integer) x[1]).longValue(), ((Integer) x[2]).longValue()));
        return t;
    }

    private static Object[] w(String word, int from, int to) { return new Object[]{word, from, to}; }

    /** "Cut the ums" in a clip of four seconds that says these words: cut as the same words struck by hand, and told as it is. */
    private static String ums(String what, float speed, Transcript says, String cuts, String told) throws Exception {
        String p = TroubleE2E.project();
        EffectsE2E.person(p, x -> {
            Clip c = x.getTimeline().getClip(0);
            c.setInPointMs(0);
            c.setOutPointMs(4000);
            c.setSpeedMultiplier(speed);
            c.addTranscript(new NamedTranscript("t-beach", "Whisper", "whisper", says));
        });
        umsIn(p, what, cuts, told);
        return p;
    }

    private static TroubleE2E.Told umsIn(String p, String what, String cuts, String told) throws Exception {
        long was = EffectsE2E.clip(p, "c-beach").getEffectiveDurationMs();
        TroubleE2E.Told t = EffectsE2E.ask(p, "cut the ums", "cut_all_fillers", "{\"clipId\":\"c-beach\"}");
        is(what, cuts(p, false), cuts);
        String gone = String.format(java.util.Locale.US, " (%.1f s)", (was - EffectsE2E.clip(p, "c-beach").getEffectiveDurationMs()) / 1000.0);
        TroubleE2E.check(what + ": he says " + told + gone, last(t).contains("Cut " + told + gone), last(t));
        return t;
    }

    private static Transcript talk() {
        Transcript t = new Transcript();
        Object[][] w = {{"Well,", 0, 500}, {"the", 500, 800}, {"old", 800, 1200}, {"house", 1200, 2000}, {"um", 2100, 2400}, {"the", 2500, 2700}, {"dog.", 3600, 4000}};
        for (Object[] x : w) t.words.add(new TranscriptWord((String) x[0], ((Integer) x[1]).longValue(), ((Integer) x[2]).longValue()));
        return t;
    }

    private static String spoken(boolean voice) throws Exception {
        String p = TroubleE2E.project();
        EffectsE2E.person(p, x -> {
            List<long[]> silence = new ArrayList<>();
            silence.add(new long[]{3000, 3300});
            if (!voice) {
                Clip c = x.getTimeline().getClip(0);
                c.addTranscript(new NamedTranscript("t-beach", "Whisper", "whisper", talk()));
                c.setRemovedSpans(silence);
                return;
            }
            AudioClip a = new AudioClip(android.net.Uri.parse("file:///bench/media/voice.wav"), 8000);
            a.setOffsetMs(5000);
            a.setLabel("voice");
            a.setSpeed(2f);
            a.addTranscript(new NamedTranscript("t-voice", "Whisper", "whisper", talk()));
            a.setRemovedSpans(silence);
            x.getTimeline().addAudioClip(a, false);
        });
        return p;
    }

    private static String cuts(String p, boolean voice) {
        List<long[]> is = null;
        if (!voice) is = EffectsE2E.clip(p, "c-beach").getRemovedSpans();
        else for (AudioClip a : EffectsE2E.tl(p).getAudioClips()) if ("voice".equals(a.getLabel())) is = a.getRemovedSpans();
        StringBuilder b = new StringBuilder();
        for (long[] s : is) b.append(s[0]).append('-').append(s[1]).append(' ');
        return b.toString().trim();
    }

    private static void is(String what, String got, String want) { TroubleE2E.check(what, got.equals(want), "cut out: " + got + "; by hand: " + want); }

    /** His tool's last answer alone: the talk before it is in there too. */
    private static String last(TroubleE2E.Told t) {
        String all = EffectsE2E.answer(t);
        all = all.substring(Math.max(0, all.lastIndexOf("\"role\":\"tool\"")));
        int end = all.indexOf("\"max_tokens\"");   // what he may do next is told after it
        return end < 0 ? all : all.substring(0, end);
    }

    public static void main(String[] a) throws Exception {
        File dir = new File("tools/jvm-harness/out-joybot-runs/strikes");
        TroubleE2E.wipe(dir);
        TroubleE2E.ctx = new android.content.Context(new File(dir, "files"), new File(System.getProperty("bench.assets")));
        TroubleE2E.st = new ProjectStorage(TroubleE2E.ctx);
        TroubleE2E.fixture = JoybotBench.read(new File(JoybotBench.HOME, "fixtures/studio-basic.project.json"));
        for (boolean voice : new boolean[]{false, true}) {
            String on = voice ? " in a sound" : " in a film clip", p = spoken(voice);
            // By hand: from 70 ms before a struck word to 50 ms after it, those that touch in one.
            TroubleE2E.Told t = EffectsE2E.ask(p, "strike old house", "strike_words", "{\"words\":\"old house\"}");
            is("old house struck" + on, cuts(p, voice), "730-2050 3000-3300");
            TroubleE2E.check("old house struck" + on + ": one Undo takes it back", t.undone() && cuts(p, voice).equals("3000-3300"), cuts(p, voice));
            t = EffectsE2E.ask(p, "strike every the", "strike_words", "{\"words\":\"the\",\"each\":true}");
            is("every the struck" + on, cuts(p, voice), "430-850 2430-2750 3000-3300");
            t = EffectsE2E.ask(p, "bring the second the back", "strike_words", "{\"words\":\"the\",\"which\":2,\"restore\":true}");
            is("one of them brought back" + on, cuts(p, voice), "430-850 3000-3300");
            t = EffectsE2E.ask(p, "bring the back", "strike_words", "{\"words\":\"the\",\"restore\":true}");
            is("all brought back" + on, cuts(p, voice), "3000-3300");
        }
        // "Cut the ums" cuts them as the same words struck by hand: 70 ms before and 50 ms after each stayed to be heard.
        String ums = spoken(false);
        TroubleE2E.Told u = umsIn(ums, "the um cut", "2030-2450 3000-3300", "1 filler word");
        TroubleE2E.check("the um cut: one Undo takes it back", u.undone() && cuts(ums, false).equals("3000-3300"), cuts(ums, false));
        ums("an um right against a kept word", 1f, words(w("go", 0, 400), w("um", 500, 700), w("on", 700, 1100)), "430-750", "1 filler word");
        ums("two ums side by side", 1f, words(w("go", 0, 400), w("um", 500, 700), w("uh", 700, 900), w("on", 1200, 1500)), "430-950", "2 filler words");
        ums("two ums with a crumb between", 1f, words(w("go", 0, 400), w("um", 500, 700), w("uh", 880, 1000), w("on", 1200, 1500)), "430-1050", "2 filler words");
        ums("ums at the very start and end", 1f, words(w("um", 0, 200), w("go", 500, 900), w("uh", 3800, 4000)), "0-250 3730-4000", "2 filler words");
        ums("played twice as fast", 2f, words(w("go", 0, 400), w("um", 1000, 2000), w("on", 2500, 2900)), "930-2050", "1 filler word");
        // Struck already: by hand it is out and not counted again; only marked, by comparing two listens, it is still heard and goes now.
        String half = ums("one um", 1f, words(w("um", 500, 700), w("go", 1000, 1400)), "430-750", "1 filler word");
        EffectsE2E.person(half, x -> {
            x.getTimeline().getClip(0).getTranscript().words.add(new TranscriptWord("uh", 2000, 2200));
            x.getTimeline().getClip(0).getTranscript().words.add(new TranscriptWord("like", 3000, 3200, true));
        });
        umsIn(half, "one out already, one marked", "430-750 1930-2250 2930-3250", "2 filler words");
        // One that runs over the end of the clip goes as far as the clip does; one that the clip does not play is not his to count or strike.
        half = ums("over the edge, and beyond it", 1f, words(w("go", 0, 400), w("um", 1000, 1200), w("uh", 3900, 4200), w("um", 5000, 5200)), "930-1250 3900-4200", "2 filler words");
        TroubleE2E.check("the word the clip does not play is not struck", !EffectsE2E.clip(half, "c-beach").getTranscript().words.get(3).struck, "");
        // "house" runs over the end of the trimmed clip: by hand it is struck and stays heard, and he says so.
        String p = spoken(false);
        EffectsE2E.person(p, x -> x.getTimeline().getClip(0).setOutPointMs(1700));
        TroubleE2E.Told t = EffectsE2E.ask(p, "strike old house", "strike_words", "{\"words\":\"old house\"}");
        is("a word over the edge of the clip stays", cuts(p, false), "730-1250 3000-3300");
        TroubleE2E.check("and he says it is still heard", last(t).contains("Still heard") && last(t).contains("house"), last(t));
        EffectsE2E.person(p, x -> x.getTimeline().getClip(0).getTranscript().setStruckRange(3, 3, false));
        t = EffectsE2E.ask(p, "strike house", "strike_words", "{\"words\":\"house\"}");
        TroubleE2E.check("only that word: he does not say it is skipped", !last(t).contains("skipped") && last(t).contains("still heard"), last(t));
        // STU-botretime: words he sets to other times keep what they were, and a struck one takes its cut along.
        p = spoken(false);
        EffectsE2E.person(p, x -> {
            Transcript w = x.getTimeline().getClip(0).getTranscript();
            for (int i : new int[]{5, 6}) w.words.set(i, new TranscriptWord(w.words.get(i).text, w.words.get(i).startMs, w.words.get(i).endMs, false, true, true));
        });
        EffectsE2E.ask(p, "strike um", "strike_words", "{\"words\":\"um\"}");
        is("um struck", cuts(p, false), "2030-2450 3000-3300");
        for (String how : new String[]{"by-length", "even"}) {
            t = EffectsE2E.ask(p, "the um is at 2.2", "retime_words", "{\"clipId\":\"c-beach\",\"distribute\":\"" + how + "\",\"anchors\":[{\"index\":4,\"timeMs\":2200},{\"index\":6,\"timeMs\":3800}]}");
            List<TranscriptWord> now = EffectsE2E.clip(p, "c-beach").getTranscript().words;
            TroubleE2E.check("NOTHING PROVEN unless um is at 2200, " + how, now.get(4).startMs == 2200 && now.get(4).struck, now.get(4).startMs + "");
            is("um set to another time, " + how, cuts(p, false), "2130-2550 3000-3300");
            TroubleE2E.check("bold words stay bold, " + how, now.get(5).bold && now.get(6).bold, now.get(5).bold + ", " + now.get(6).bold);
            TroubleE2E.check("and their line ends stay, " + how, now.get(5).forceLineBreakAfter && now.get(6).forceLineBreakAfter, "");
            TroubleE2E.check("one Undo takes it back, " + how, com.fadcam.ui.faditor.ai.joybot.DirectRunner.undo(TroubleE2E.ctx, p) && TroubleE2E.json(p).equals(t.before), cuts(p, false));
        }
        for (String f : TroubleE2E.failed) System.out.println("FAILED: " + f);
        System.out.println("\n" + TroubleE2E.pass + " passed, " + TroubleE2E.fail + " failed");
        System.exit(TroubleE2E.fail == 0 ? 0 : 1);
    }
}
