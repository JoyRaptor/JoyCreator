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
