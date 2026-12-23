import com.fadcam.ui.faditor.model.AudioClip;
import com.fadcam.ui.faditor.model.Clip;
import com.fadcam.ui.faditor.model.TextOverlayItem;
import com.fadcam.ui.faditor.model.Timeline;
import com.fadcam.ui.faditor.sound.Seams;
import com.fadcam.ui.faditor.sound.StretchCut;
import com.fadcam.ui.faditor.transcript.NamedTranscript;
import com.fadcam.ui.faditor.transcript.Transcript;
import com.fadcam.ui.faditor.transcript.TranscriptWord;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;

/** See run-stretch.sh. */
public class StretchTest {
    static int pass = 0, fail = 0;
    static void check(boolean ok, String name) { if (ok) pass++; else { fail++; System.out.println("FAIL " + name); } }
    static void eq(long got, long want, String name) { check(got == want, name + "  (got " + got + ", want " + want + ")"); }

    static Timeline tl;
    static AudioClip voice, mic, music, later;
    static TextOverlayItem over, after, inside, whole;

    static AudioClip sound(long at, long dur, String lane) {
        AudioClip a = new AudioClip(null, dur);
        a.setOffsetMs(at);
        a.setLayerId(lane);
        return a;
    }

    static TextOverlayItem text(long s, long e) {
        TextOverlayItem t = new TextOverlayItem("Hi", 0xFFFFFFFF, 0.5f, 0.5f, 0.1f, 0f);
        t.setTimeRange(s, e);
        tl.addTextOverlay(t);
        return t;
    }

    /** Ten seconds of voice at 1 s, a second microphone from 0, music under both, one more sound at 12 s. */
    static void project() {
        tl = new Timeline();
        voice = sound(1000, 10_000, "v");
        mic = sound(0, 12_000, "g");
        music = sound(0, 20_000, "m");
        later = sound(12_000, 1000, "v");
        // Another recording: the last one is not a piece of the voice.
        later.setSourceUri(android.net.Uri.parse("file:///other.wav"));
        voice.setSourceUri(android.net.Uri.parse("file:///voice.wav"));
        mic.setSourceUri(android.net.Uri.parse("file:///mic.wav"));
        music.setSourceUri(android.net.Uri.parse("file:///music.wav"));
        for (AudioClip a : Arrays.asList(voice, mic, music, later)) tl.addAudioClip(a, false);
        over = text(2000, 3000);
        inside = text(4500, 4800);
        whole = text(2000, 9000);
        after = text(8000, 9000);
    }

    static long heard(String lane, long t) {
        for (AudioClip a : tl.getAudioClips()) {
            if (lane.equals(a.getLayerId()) && t >= a.getOffsetMs() && t < a.getEndOnTimelineMs()) return a.timelineToSourceMs(t);
        }
        return -1;
    }

    static List<long[]> spans(long... v) {
        List<long[]> out = new ArrayList<>();
        for (int i = 0; i < v.length; i += 2) out.add(new long[]{v[i], v[i + 1]});
        return out;
    }

    static String all() {
        StringBuilder b = new StringBuilder();
        for (AudioClip a : tl.getAudioClips()) {
            b.append(a.getLayerId()).append(a.getOffsetMs()).append(':').append(a.getInPointMs()).append('-').append(a.getOutPointMs()).append(' ');
        }
        for (TextOverlayItem t : tl.getTextOverlays()) b.append('t').append(t.getStartMs()).append('-').append(t.getEndMs()).append(' ');
        return b.toString();
    }

    static void cutAndBack() {
        project();
        String was = all();
        StretchCut c = StretchCut.cut(tl, voice, spans(4000, 6000), Collections.singletonList(mic));
        eq(c.savedMs, 2000, "two seconds gone");
        eq(heard("v", 3999), 2999, "the voice up to the cut");
        eq(heard("v", 4000), 5000, "carries straight on after it");
        eq(heard("g", 4000), 6000, "the second microphone is cut with it");
        eq(heard("m", 4500), 4500, "the music plays on");
        eq(heard("v", 10_000), 0, "a later sound comes along");
        eq(after.getStartMs(), 6000, "a title after it comes along");
        eq(over.getStartMs(), 2000, "a title before it stays");
        eq(whole.getEndMs(), 7000, "a title across it gets shorter");
        eq(inside.getStartMs(), 4000, "a title inside it stands at the seam");
        check(inside.getEndMs() > 4000, "and can still be seen");
        String now = all();
        c.undo();
        check(all().equals(was), "undo puts all back: " + all());
        check(tl.getAudioClips().contains(voice), "the same clip as before");
        c.apply();
        check(all().equals(now), "redo");

        List<Seams.Seam> seams = Seams.of(tl.getAudioClips(), c.next);
        eq(seams.size(), 1, "one seam on the voice");
        eq(Seams.of(tl.getAudioClips(), null).size(), 2, "and one on the microphone, none on the music");
        eq(seams.get(0).atMs, 4000, "where the cut was");
        eq(seams.get(0).goneMs, 2000, "as long as the cut");
        StretchCut b = StretchCut.back(tl, seams.get(0));
        eq(b.savedMs, -2000, "two seconds longer");
        eq(heard("v", 4500), 3500, "the words are back");
        eq(heard("g", 4500), 4500, "on both microphones");
        eq(heard("v", 12_000), 0, "the later sound is where it was");
        eq(after.getStartMs(), 8000, "so is the title");
        eq(whole.getEndMs(), 9000, "and the one across it");
        eq(Seams.of(tl.getAudioClips(), null).size(), 0, "no seam left");
        eq(tl.getAudioClips().size(), 4, "each recording is whole again");
        b.undo();
        check(all().equals(now), "undo of putting back");
    }

    static void severalAtOnce() {
        project();
        StretchCut c = StretchCut.cut(tl, voice, spans(8000, 9000, 3000, 4000, 4020, 5000), Collections.<AudioClip>emptyList());
        eq(c.savedMs, 3000, "stretches in any order; two that all but meet are one");
        eq(Seams.of(tl.getAudioClips(), c.next).size(), 2, "two seams");
        eq(heard("v", 3000), 4000, "after the first");
        eq(heard("v", 6000), 8000, "after the second");
        eq(after.getStartMs(), 6000, "a title inside the second stands at its seam");
        eq(heard("g", 9000), 9000, "a sound nobody named plays on");
        // Cut a second time, across the first seam: one seam that holds both.
        c = StretchCut.cut(tl, c.next, spans(2500, 3500), Collections.<AudioClip>emptyList());
        Seams.Seam s = Seams.of(tl.getAudioClips(), c.next).get(0);
        eq(s.atMs, 2500, "the two cuts are one seam");
        eq(s.goneMs, 3000, "that brings both back");
        StretchCut.back(tl, s);
        eq(heard("v", 3999), 2999, "and it does");
        eq(Seams.of(tl.getAudioClips(), voice).size(), 1, "the other seam is left alone");
    }

    static void edges() {
        project();
        check(StretchCut.cut(tl, voice, spans(500, 900), Collections.<AudioClip>emptyList()) == null, "nothing there: nothing done");
        StretchCut c = StretchCut.cut(tl, voice, spans(1040, 2000), Collections.<AudioClip>emptyList());
        eq(c.savedMs, 1000, "no 40 ms of sound left on its own at the front");
        eq(heard("v", 1000), 1000, "the voice starts later in the recording, at its old place");
        eq(Seams.of(tl.getAudioClips(), c.next).size(), 0, "an end taken off is no seam");
        c.undo();
        c = StretchCut.cut(tl, voice, spans(0, 11_500), Collections.<AudioClip>emptyList());
        eq(c.savedMs, 10_000, "all of it: only as long as the sound was");
        eq(tl.getAudioClips().size(), 3, "it is gone");
        check(c.next == null, "nothing of it to select");
        eq(heard("v", 2000), 0, "the later sound moved up");
        c.undo();
        eq(heard("v", 5000), 4000, "undo brings it back");
        // A lone lane with a film: the layers stay on their footage, the voice closes up as one recording.
        project();
        tl.addClip(0, new Clip(android.net.Uri.parse("file:///film.mp4"), 20_000));
        StretchCut one = StretchCut.cut(tl, voice, spans(8000, 9000), Collections.<AudioClip>emptyList());
        StretchCut.cut(tl, one.next, spans(3000, 4000), Collections.<AudioClip>emptyList());
        eq(heard("v", 7000), 9000 - 1000 + 0, "over film the rest of the recording closes up");
        eq(heard("v", 12_000), 0, "another sound stays on the film");
        eq(after.getStartMs(), 8000, "so does a title");
    }

    static void mergedSettings() {
        project();
        Transcript t = new Transcript();
        for (int i = 0; i < 10; i++) t.words.add(new TranscriptWord("w" + i, i * 1000 + 100, i * 1000 + 800));
        voice.addTranscript(new NamedTranscript("a", "vosk", t));
        voice.setFadeInMs(500);
        voice.setFadeOutMs(700);
        StretchCut c = StretchCut.cut(tl, voice, spans(4000, 6000), Collections.<AudioClip>emptyList());
        AudioClip r = Seams.of(tl.getAudioClips(), c.next).get(0).right;
        eq(r.getFadeInMs(), 0, "no fade at the seam");
        r.getTranscript().words.get(8).struck = true;
        r.setRemovedSpans(spans(8100, 8800));
        StretchCut.back(tl, Seams.of(tl.getAudioClips(), r).get(0));
        AudioClip back = Seams.lane(tl.getAudioClips(), voice).get(0);
        eq(back.getOutPointMs(), 10_000, "whole again");
        eq(back.getFadeInMs(), 500, "the fade-in is there");
        eq(back.getFadeOutMs(), 700, "and the fade-out");
        check(back.getTranscript().words.get(8).struck && !back.getTranscript().words.get(2).struck, "a word struck since stays struck");
        eq(back.getRemovedSpans().size(), 1, "and its jump");
        // Turned down since: the right piece keeps its own level.
        c = StretchCut.cut(tl, back, spans(4000, 6000), Collections.<AudioClip>emptyList());
        r = Seams.of(tl.getAudioClips(), c.next).get(0).right;
        r.setVolumeLevel(0.5f);
        StretchCut.back(tl, Seams.of(tl.getAudioClips(), r).get(0));
        List<AudioClip> lane = Seams.lane(tl.getAudioClips(), voice);
        eq(lane.size(), 3, "two pieces and the later sound");
        eq(lane.get(0).getOutPointMs(), 5000, "the left one grew over what came back");
        check(lane.get(1).getVolumeLevel() == 0.5f, "the right one is as it was set");
        eq(Seams.of(tl.getAudioClips(), voice).size(), 0, "a plain split is no seam");
    }

    static void whoGoesAlong() {
        project();
        Map<AudioClip, List<long[]>> heard = new HashMap<>();
        heard.put(mic, spans(0, 5000, 6000, 12_000));
        heard.put(music, spans(0, 20_000));
        List<AudioClip> with = StretchCut.together(tl.getAudioClips(), voice, spans(4000, 6000), heard);
        check(with.equals(Collections.singletonList(mic)), "a talk goes along, music does not");
        // The talk's gaps are cut: little quiet is left in it, and it still goes along.
        StretchCut c = StretchCut.cut(tl, mic, spans(5000, 6000, 8000, 9000), Collections.<AudioClip>emptyList());
        List<AudioClip> pieces = Seams.lane(tl.getAudioClips(), mic);
        heard.clear();
        for (AudioClip p : pieces) heard.put(p, spans(p.getInPointMs(), p.getOutPointMs()));
        with = StretchCut.together(tl.getAudioClips(), voice, spans(4000, 4500), heard);
        eq(with.size(), 1, "a talk without its gaps is still a talk");
        c.undo();
        music.addTranscript(new NamedTranscript("song", "vosk", new Transcript()));
        music.getTranscripts().get(0).transcript.words.add(new TranscriptWord("la", 0, 100));
        with = StretchCut.together(tl.getAudioClips(), voice, spans(4000, 6000), new HashMap<>());
        eq(with.size(), 1, "words make a recording");
    }

    /** Any cuts, any order, at any speed: cutting and putting back in any order gives the first timeline. */
    static void anyCuts() {
        Random r = new Random(5);
        int off = 0, holes = 0;
        for (int n = 0; n < 400; n++) {
            project();
            float speed = n % 3 == 0 ? 1f : n % 3 == 1 ? 1.5f : 0.8f;
            voice.setSpeed(speed);
            later.setOffsetMs(20_000);
            long end = voice.getEndOnTimelineMs();
            AudioClip v = voice;
            int cuts = 1 + r.nextInt(4);
            for (int i = 0; i < cuts && v != null; i++) {
                long len = Seams.whole(tl.getAudioClips(), v).stream().mapToLong(AudioClip::getTrimmedDurationMs).sum();
                long a = 1000 + (long) (r.nextDouble() * len), b = a + 100 + r.nextInt(1500);
                StretchCut c = StretchCut.cut(tl, v, spans(a, b), Collections.<AudioClip>emptyList());
                if (c != null) v = c.next;
                List<AudioClip> run = Seams.whole(tl.getAudioClips(), v);
                for (int k = 1; k < run.size(); k++) {
                    if (Math.abs(run.get(k).getOffsetMs() - run.get(k - 1).getEndOnTimelineMs()) > 3) holes++;
                }
            }
            List<Seams.Seam> s;
            while (!(s = Seams.of(tl.getAudioClips(), v)).isEmpty()) v = StretchCut.back(tl, s.get(r.nextInt(s.size()))).next;
            // What was taken off an end is no seam, so only the middle is asked about.
            AudioClip whole = v;
            for (long t = whole.getOffsetMs() + 50; t < whole.getEndOnTimelineMs() - 50; t += 333) {
                long shift = whole.getInPointMs();
                if (Math.abs(heard("v", t) - (shift + (t - 1000) * speed)) > 12) off++;
            }
        }
        eq(holes, 0, "no hole between the pieces");
        eq(off, 0, "every moment plays what it played");
    }

    public static void main(String[] a) {
        cutAndBack();
        severalAtOnce();
        edges();
        mergedSettings();
        whoGoesAlong();
        anyCuts();
        System.out.println("StretchTest: " + pass + " passed, " + fail + " failed");
        System.exit(fail == 0 ? 0 : 1);
    }
}
