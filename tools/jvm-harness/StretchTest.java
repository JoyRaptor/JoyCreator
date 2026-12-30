import com.fadcam.ui.faditor.audio.PipsAlong;
import com.fadcam.ui.faditor.model.AudioClip;
import com.fadcam.ui.faditor.model.Clip;
import com.fadcam.ui.faditor.model.TextOverlayItem;
import com.fadcam.ui.faditor.model.Timeline;
import com.fadcam.ui.faditor.sound.Seams;
import com.fadcam.ui.faditor.sound.StretchCut;
import com.fadcam.ui.faditor.sound.StretchEdit;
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

    // ── a picture-in-picture that talks ─────────────────────────────────────────────────────────────────────────────

    static Clip pip(long at, long in, long out) {
        Clip c = new Clip(android.net.Uri.parse("file:///cam.mp4"), 60_000);
        c.setInPointMs(in);
        c.setOutPointMs(out);
        c.setLayerId("p");
        c.setOverlayStartMs(at);
        c.setAudioMuted(false);
        c.setOverlayAudioEnabled(true);
        tl.addOverlayClip(c);
        return c;
    }

    /** The picture shown at a timeline moment: source ms, or -1. */
    static long shown(long t) {
        for (Clip c : tl.getOverlayClips()) {
            if (t >= c.getOverlayStartMs() && t < c.getOverlayStartMs() + c.getTrimmedDurationMs()) return c.overlaySourceMsAt(t);
        }
        return -1;
    }

    static String pics() {
        StringBuilder b = new StringBuilder();
        for (Clip c : tl.getOverlayClips()) {
            b.append(c.getId()).append(c.getOverlayStartMs()).append(':').append(c.getInPointMs()).append('-').append(c.getOutPointMs()).append(' ');
        }
        return b.toString();
    }

    /** Cuts as the sound bar does: who talks is asked first. {@code quiet}: how much of the picture's file is quiet. */
    static StretchCut cutWithPics(AudioClip v, boolean quiet, long... spans) {
        PipsAlong pips = PipsAlong.heard(tl, false);
        Map<AudioClip, List<long[]>> heard = new HashMap<>();
        for (AudioClip a : pips.sounds()) {
            heard.put(a, quiet ? spans(a.getInPointMs(), (a.getInPointMs() + a.getOutPointMs()) / 2) : spans(a.getInPointMs(), a.getOutPointMs()));
        }
        List<AudioClip> with = StretchCut.together(pips.among(tl.getAudioClips()), v, spans(spans), heard);
        return StretchCut.cut(tl, v, spans(spans), with, pips);
    }

    static void picturesThatTalk() {
        project();
        Clip cam = pip(500, 1000, 11_000);   // timeline 500-10 500, source = t + 500
        cam.setMasterFadeInMs(300);
        cam.setMasterFadeOutMs(400);
        com.fadcam.ui.faditor.keyframe.KeyframeSet motion = new com.fadcam.ui.faditor.keyframe.KeyframeSet();
        motion.getOrCreate("x").put(7000, 0.25f, com.fadcam.ui.faditor.keyframe.Easing.LINEAR);
        motion.getOrCreate("x").put(9000, 0.75f, com.fadcam.ui.faditor.keyframe.Easing.LINEAR);
        cam.setOverlayTransform(motion);
        String was = pics(), sounds = all();
        StretchCut c = cutWithPics(voice, true, 4000, 6000);
        eq(tl.getOverlayClips().size(), 2, "it is cut with the voice");
        eq(shown(3999), 4499, "the picture up to the cut");
        eq(shown(4000), 6500, "carries on with the voice after it");
        eq(shown(8000), 10_500, "and is still on its words at the end");
        Clip l = tl.getOverlayClips().get(0), r = tl.getOverlayClips().get(1);
        check(l.getId().equals(cam.getId()), "the first piece keeps its name");
        check(l.getMasterFadeInMs() == 300 && l.getMasterFadeOutMs() == 0 && r.getMasterFadeInMs() == 0 && r.getMasterFadeOutMs() == 400,
                "it fades in and out once");
        check(Math.abs(r.getOverlayTransform().valueAt("x", 6000, 0f) - 0.5f) < 0.001f, "its motion comes along with the picture");
        check(Math.abs(cam.getOverlayTransform().valueAt("x", 8000, 0f) - 0.5f) < 0.001f, "the one before the cut is not touched");
        String now = pics();
        c.undo();
        check(pics().equals(was) && all().equals(sounds), "Undo puts it back: " + pics());
        check(tl.getOverlayClips().get(0) == cam, "the same one as before");
        c.apply();
        check(pics().equals(now), "Redo");

        // a second cut before the first: the rest of it closes up as well, once
        StretchCut two = cutWithPics(c.next, true, 1500, 2500);
        eq(tl.getOverlayClips().size(), 3, "three pieces");
        eq(shown(1500), 3000, "after the new cut");
        eq(shown(3000), 6500, "after the old one");
        for (long t = 1100; t < 6900; t += 100) eq(shown(t) - heard("v", t), 1500, "voice and lips together at " + t);
        two.undo();
        check(pics().equals(now), "one Undo takes the second cut back");

        // the cut piece is tapped back
        StretchCut b = StretchCut.back(tl, Seams.of(tl.getAudioClips(), c.next).get(0));
        for (long t = 600; t < 10_400; t += 100) eq(shown(t), t + 500, "all of it is back at " + t);
        check(Math.abs(tl.getOverlayClips().get(1).getOverlayTransform().valueAt("x", 8000, 0f) - 0.5f) < 0.001f, "its motion too");
        b.undo();
        check(pics().equals(now), "Undo of putting back");

        project();
        pip(500, 1000, 11_000);
        c = cutWithPics(voice, false, 4000, 6000);
        eq(tl.getOverlayClips().size(), 1, "one with music in it plays on whole");

        project();
        cam = pip(500, 1000, 11_000);
        Transcript said = new Transcript();
        said.words.add(new TranscriptWord("hello", 1000, 2000));
        cam.addTranscript(new NamedTranscript("TEST", "test", said));
        c = cutWithPics(voice, false, 4000, 6000);
        eq(tl.getOverlayClips().size(), 2, "one with words talks, however few its pauses");

        project();
        cam = pip(500, 1000, 11_000);
        cam.setAudioMuted(true);
        eq(PipsAlong.heard(tl, false).sounds().size(), 0, "one that is not heard is a picture, not a microphone");

        project();
        cam = pip(500, 1000, 20_000);
        cam.setSpeedMultiplier(2f);
        c = cutWithPics(voice, true, 4000, 6000);
        eq(shown(4000), 1000 + 2 * (6000 - 500), "at double speed too");

        // over a film the voice closes up alone, and the talking picture with it: they belong together
        project();
        tl.addClip(new Clip(android.net.Uri.parse("file:///cam.mp4"), 30_000));
        pip(500, 1000, 11_000);
        c = cutWithPics(voice, true, 4000, 6000);
        eq(shown(5000), 7500, "over a film as well");
        eq(after.getStartMs(), 8000, "while a title stays on its footage");
    }

    static void linked(com.fadcam.ui.faditor.layers.LinkGroup g, String kind, String id) {
        g.members.add(new com.fadcam.ui.faditor.layers.LinkMember(kind, id, false));
    }

    /** What was kept together with a sound stays so through a cut, and Undo, Redo and the way back drag nothing along. */
    static void groupsHold() {
        project();
        com.fadcam.ui.faditor.layers.LinkGroup g = new com.fadcam.ui.faditor.layers.LinkGroup("g");
        g.properties.add(com.fadcam.ui.faditor.layers.LinkedProperty.TIME);
        linked(g, "audioClip", voice.getId());
        linked(g, "textOverlay", over.getId());
        linked(g, "textOverlay", after.getId());
        tl.addLinkGroup(g);
        tl.resyncLinkGroups();
        String was = all();
        StretchCut c = StretchCut.cut(tl, voice, spans(4000, 6000), Collections.singletonList(mic));
        String cut = all();
        tl.resyncLinkGroups();
        tl.resyncLinkGroups();
        check(all().equals(cut), "a group leaves the cut as it was made");
        int in = 0;
        for (AudioClip p : Seams.whole(tl.getAudioClips(), c.next)) if (g.findMember(p.getId()) != null) in++;
        eq(in, 2, "both pieces are in the group");
        c.undo();
        tl.resyncLinkGroups();
        check(all().equals(was), "Undo drags nothing: " + all());
        c.apply();
        tl.resyncLinkGroups();
        check(all().equals(cut), "nor does Redo: " + all());
        StretchCut b = StretchCut.back(tl, Seams.of(tl.getAudioClips(), c.next).get(0));
        String back = all();
        tl.resyncLinkGroups();
        check(all().equals(back), "nor does putting it back");
        check(g.findMember(b.next.getId()) != null, "the whole sound is in the group again");
        b.next.setOffsetMs(b.next.getOffsetMs() + 500);
        long t = over.getStartMs();
        tl.resyncLinkGroups();
        eq(over.getStartMs(), t + 500, "and moving it takes the title along");

        project();
        c = StretchCut.cut(tl, voice, spans(4000, 6000), Collections.<AudioClip>emptyList());
        Seams.Seam s = Seams.of(tl.getAudioClips(), c.next).get(0);
        s.right.setFreeOfFilm(true);
        int n = tl.getAudioClips().size();
        StretchCut.back(tl, s);
        eq(tl.getAudioClips().size(), n, "a piece free of the film is not melted into one that goes with it");
    }

    /** A cut's join fades for a few ms each side, a plain split does not, and nothing else in the sound changes. */
    static void softJoins() throws Exception {
        project();
        StretchCut c = StretchCut.cut(tl, voice, spans(4000, 5000), Collections.<AudioClip>emptyList());
        List<AudioClip> lane = Seams.whole(tl.getAudioClips(), c.next);
        List<AudioClip> run = Seams.whole(tl.getAudioClips(), c.next);
        long[] l = com.fadcam.ui.faditor.sound.SoftJoin.of(lane, run.get(0), true, true);
        long[] r = com.fadcam.ui.faditor.sound.SoftJoin.of(lane, run.get(1), true, true);
        check(l[0] == 0 && l[1] > 0, "the piece before a cut ends soft, and starts as it did");
        check(r[0] > 0 && r[1] == 0, "the piece after a cut starts soft, and ends as it did");
        AudioClip[] h = com.fadcam.ui.faditor.model.ItemOpsBind.cut(run.get(0), run.get(0).getOffsetMs() + 120,
                com.fadcam.ui.faditor.model.ItemOpsBind.SOUND_MIN_LEN_MS);
        check(h != null, "a sound splits a tenth of a second in");
        long[] s = com.fadcam.ui.faditor.sound.SoftJoin.of(java.util.Arrays.asList(h[0], h[1]), h[1], true, true);
        check(s[0] == 0 && s[1] == 0, "a plain split plays straight on");
        long[] j = com.fadcam.ui.faditor.sound.SoftJoin.of(lane, run.get(1), false, false);
        check(j[0] > 0 && j[1] > 0, "a jump inside a clip is soft too");

        com.fadcam.ui.faditor.sound.JoinFadeProcessor p = new com.fadcam.ui.faditor.sound.JoinFadeProcessor(8, 8, 100);
        p.configure(new androidx.media3.common.audio.AudioProcessor.AudioFormat(48000, 2, androidx.media3.common.C.ENCODING_PCM_16BIT));
        p.flush();
        java.nio.ByteBuffer in = java.nio.ByteBuffer.allocateDirect(4800 * 4).order(java.nio.ByteOrder.nativeOrder());
        for (int i = 0; i < 9600; i++) in.putShort((short) 10000);
        in.flip();
        p.queueInput(in);
        java.nio.ByteBuffer out = p.getOutput();
        eq(out.remaining(), 4800 * 4, "as long as it was");
        int step = 0, prev = 0, whole = 0;
        for (int i = 0; i < 4800; i++) {
            int x = out.getShort(), y = out.getShort();
            if (x != y) step = 99999;
            step = Math.max(step, Math.abs(x - prev));
            prev = x;
            if (i >= 384 && i <= 4416 && x == 10000) whole++;
        }
        check(step <= 40, "it comes up and goes down smoothly (biggest step " + step + ")");
        check(prev <= 40, "it ends at nothing (" + prev + ")");
        eq(whole, 4033, "the middle is untouched");
    }

    static com.fadcam.ui.faditor.transcript.Transcript talk(String... w) {   // "word from to"
        com.fadcam.ui.faditor.transcript.Transcript t = new com.fadcam.ui.faditor.transcript.Transcript();
        for (String s : w) {
            String[] p = s.split(" ");
            t.words.add(new TranscriptWord(p[0], Long.parseLong(p[1]), Long.parseLong(p[2])));
        }
        return t;
    }

    static String spansOf(List<com.fadcam.ui.faditor.sound.SoundMarks.Mark> m) {
        StringBuilder b = new StringBuilder();
        for (com.fadcam.ui.faditor.sound.SoundMarks.Mark k : m) b.append(k.kind).append(' ').append(k.from).append('-').append(k.to).append(' ');
        return b.toString().trim();
    }

    /** The words follow the cuts, the ums and repeats are found, and a gap counts only when everyone is quiet. */
    static void wordsAndMarks() {
        project();   // voice starts at 1000 on the timeline
        voice.addTranscript(new NamedTranscript("t", "vosk", talk("Hello 500 900", "um, 1000 1300", "over 2000 2300", "the 2300 2450",
                "over 2500 2800", "the 2800 2950", "lake 3000 3400", "Um 6000 6200", "right 6250 6600")));
        com.fadcam.ui.faditor.sound.SoundWords w = com.fadcam.ui.faditor.sound.SoundWords.of(tl.getAudioClips(), voice);
        String m = spansOf(com.fadcam.ui.faditor.sound.SoundMarks.words(w));
        check(m.equals("UM 1930-2350 TWICE 2930-3500 UM 6930-7250"), "ums and a repeat of two words: " + m);
        StretchCut c = StretchCut.cut(tl, voice, spans(3000, 4000), Collections.<AudioClip>emptyList());
        w = com.fadcam.ui.faditor.sound.SoundWords.of(tl.getAudioClips(), c.next);
        check(w.words.get(2).gone && w.words.get(6).gone == false, "words in the cut are gone, the rest play");
        eq(w.words.get(8).from, 1000 + 6250 - 1000, "a word after the cut is a second earlier");
        eq(w.words.get(2).from, 3000, "a word that is gone stands at the cut");
        c.undo();

        Map<AudioClip, List<long[]>> heard = new HashMap<>();
        heard.put(voice, spans(1000, 3000, 5000, 6000, 6500, 8000));
        List<AudioClip> none = new ArrayList<>();
        m = spansOf(com.fadcam.ui.faditor.sound.SoundMarks.gaps(tl.getAudioClips(), voice, none, heard));
        check(m.equals("GAP 4060-5940"), "one long gap, not the breath, not the ends: " + m);
        List<long[]> ends = com.fadcam.ui.faditor.sound.SoundMarks.ends(tl.getAudioClips(), voice, none, heard);
        check(ends.size() == 2 && ends.get(0)[0] == 1000 && ends.get(0)[1] == 1940 && ends.get(1)[1] == voice.getEndOnTimelineMs(), "the quiet ends");
        heard.put(mic, spans(0, 100000));
        List<AudioClip> two = new ArrayList<>(Collections.singletonList(mic));
        eq(com.fadcam.ui.faditor.sound.SoundMarks.gaps(tl.getAudioClips(), voice, two, heard).size(), 0, "somebody else talks there");

        com.fadcam.ui.faditor.sound.SoundFocus f = new com.fadcam.ui.faditor.sound.SoundFocus();
        w = com.fadcam.ui.faditor.sound.SoundWords.of(tl.getAudioClips(), voice);
        f.find(com.fadcam.ui.faditor.sound.SoundMarks.words(w));
        eq(f.going().size(), 2, "said twice starts off");
        f.toggleKeep(f.markAt(2000, 0));
        eq(f.going().size(), 1, "one kept");
        f.find(com.fadcam.ui.faditor.sound.SoundMarks.words(w));
        eq(f.going().size(), 1, "still kept when found again");
        f.pick(5000, 4000);
        check(f.from() == 4000 && f.to() == 5000 && !f.finding(), "a stretch ends the finding");
        eq(com.fadcam.ui.faditor.sound.SoundMarks.quietEdge(2400, w, voice, null, 280), 2330, "an edge jumps to the end of the word");
    }

    static String cardsOf(AudioClip a) {
        StringBuilder b = new StringBuilder();
        if (a.getAudioFx() != null) for (com.fadcam.ui.faditor.audio.fx.AudioFxCard c : a.getAudioFx().cards())
            b.append(StretchEdit.kind(c)).append(' ').append(c.stretchFrom()).append('-').append(c.stretchTo()).append(' ');
        return b.toString().trim();
    }

    static String barsOf(AudioClip a) {
        StringBuilder b = new StringBuilder();
        for (StretchEdit.Bar c : StretchEdit.bars(a)) b.append(c.kind).append(' ').append(c.from).append('-').append(c.to).append(' ');
        return b.toString().trim();
    }

    /** E1: Quiet, Bleep and Clean on a stretch: joined, taken off in part, and staying with the sound through a cut. */
    static void cards() {
        project();
        com.fadcam.ui.faditor.audio.fx.AudioFxStack s = voice.getOrCreateAudioFx();
        StretchEdit.put(s, "quiet", 1000, 2000, null);
        StretchEdit.put(s, "quiet", 1900, 3000, null);
        check(cardsOf(voice).equals("quiet 1000-3000"), "two that touch are one: " + cardsOf(voice));
        check(StretchEdit.on(s, "quiet", 1200, 2900) && !StretchEdit.on(s, "quiet", 1200, 3200) && !StretchEdit.on(s, "bleep", 1200, 1300), "on only where all of it is");
        StretchEdit.take(s, "quiet", 1500, 2000);
        check(cardsOf(voice).equals("quiet 1000-1500 quiet 2000-3000"), "taken off in the middle: " + cardsOf(voice));
        check(s.get(0).slot != s.get(1).slot, "each with a number of its own");
        StretchEdit.put(s, "bleep", 1400, 2100, null);
        check(cardsOf(voice).equals("quiet 1000-1400 quiet 2100-3000 bleep 1400-2100"), "a bleep takes the quiet's place: " + cardsOf(voice));
        StretchEdit.take(s, "bleep", 1390, 2110);
        StretchEdit.take(s, "quiet", 0, 5000);
        check(s.isEmpty(), "all off, nothing left");
        StretchEdit.put(s, "clean", 4000, 5000, "/x/s3900-a.wav");
        StretchEdit.put(s, "quiet", 4500, 4600, null);
        check(cardsOf(voice).equals("clean 4000-5000 quiet 4500-4600"), "clean stands with the others");
        StretchEdit.take(s, "clean", 4400, 4600);
        check(s.get(0).file.equals(s.get(1).file) && cardsOf(voice).startsWith("clean 4000-4400 clean 4600-5000"), "both ends of a clean one keep its copy: " + cardsOf(voice));
        StretchEdit.take(s, "clean", 0, 9000);
        StretchEdit.take(s, "quiet", 0, 9000);
        s.setEnabled(0, false);
        StretchEdit.put(s, "quiet", 3000, 5000, null);
        check(barsOf(voice).equals("quiet 4000-6000"), "its bar on the timeline: " + barsOf(voice));   // the voice starts at 1000

        StretchCut c = StretchCut.cut(tl, voice, spans(4500, 5000), Collections.<AudioClip>emptyList());
        List<AudioClip> lane = Seams.whole(tl.getAudioClips(), c.next);
        check(lane.size() == 2 && barsOf(lane.get(0)).equals("quiet 4000-4500") && barsOf(lane.get(1)).equals("quiet 4500-5500"),
                "a cut through it leaves each piece its part: " + barsOf(lane.get(0)) + " | " + barsOf(lane.get(1)));
        StretchCut back = StretchCut.back(tl, Seams.of(tl.getAudioClips(), null).get(0));
        check(Seams.whole(tl.getAudioClips(), back.next).size() == 1 && barsOf(back.next).equals("quiet 4000-6000"), "put back, it is one again: " + barsOf(back.next));
        voice.setSpeed(2f);
        check(barsOf(voice).equals("quiet 2500-3500"), "at double speed: " + barsOf(voice));
    }

    public static void main(String[] a) throws Exception {
        cards();
        cutAndBack();
        severalAtOnce();
        edges();
        mergedSettings();
        whoGoesAlong();
        anyCuts();
        softJoins();
        groupsHold();
        picturesThatTalk();
        wordsAndMarks();
        System.out.println("StretchTest: " + pass + " passed, " + fail + " failed");
        System.exit(fail == 0 ? 0 : 1);
    }
}
