import com.fadcam.ui.faditor.audio.AudioSilenceCut;
import com.fadcam.ui.faditor.audio.Ducker;
import com.fadcam.ui.faditor.audio.PipsAlong;
import com.fadcam.ui.faditor.audio.QuietTogether;
import com.fadcam.ui.faditor.model.AdjustmentLayer;
import com.fadcam.ui.faditor.model.AudioClip;
import com.fadcam.ui.faditor.model.Clip;
import com.fadcam.ui.faditor.model.FilmGapCut;
import com.fadcam.ui.faditor.model.RippleAnswer;
import com.fadcam.ui.faditor.model.SoundCutRipple;
import com.fadcam.ui.faditor.model.SpineTail;
import com.fadcam.ui.faditor.model.TextOverlayItem;
import com.fadcam.ui.faditor.model.Timeline;
import com.fadcam.ui.faditor.model.Transition;
import com.fadcam.ui.faditor.model.VolumeKeyframe;
import com.fadcam.ui.faditor.transcript.Transcript;
import com.fadcam.ui.faditor.transcript.TranscriptWord;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** See run-soundcut.sh. A 10 s voice at 1 s on the timeline; its gaps 2-3 s and 6-8 s (source) are cut. */
public class SoundCutTest {
    static int pass = 0, fail = 0;
    static void check(boolean ok, String name) { if (ok) pass++; else { fail++; System.out.println("FAIL " + name); } }
    static void eq(long got, long want, String name) { check(got == want, name + "  (got " + got + ", want " + want + ")"); }

    static final List<long[]> KEEP = Arrays.asList(new long[]{0, 2000}, new long[]{3000, 6000}, new long[]{8000, 10_000});

    static AudioClip sound(long offset, long dur, String lane) {
        AudioClip a = new AudioClip(null, dur);
        a.setOffsetMs(offset);
        a.setLayerId(lane);
        return a;
    }

    static TextOverlayItem text(long s, long e) {
        TextOverlayItem t = new TextOverlayItem("Hi", 0xFFFFFFFF, 0.5f, 0.5f, 0.1f, 0f);
        t.setTimeRange(s, e);
        return t;
    }

    static Timeline tl;
    static AudioClip voice;
    static List<AudioClip> pieces;

    static void project() {
        tl = new Timeline();
        voice = sound(1000, 10_000, "v");
        tl.addAudioClip(voice, false);
    }

    static RippleAnswer.Outcome cut() {
        pieces = AudioSilenceCut.pieces(voice, KEEP);
        tl.removeAudioClip(voice);
        tl.insertAudioClips(0, pieces);
        return SoundCutRipple.close(tl, voice, pieces);
    }

    /** What is heard at a timeline moment: the source ms of the piece of {@code of} playing there, or -1. */
    static long sourceAt(List<AudioClip> of, long t) {
        for (AudioClip a : of) if (t >= a.getOffsetMs() && t < a.getEndOnTimelineMs()) return a.timelineToSourceMs(t);
        return -1;
    }

    static QuietTogether.Plan together(Object... clipThenKeep) {
        Map<AudioClip, List<long[]>> m = new LinkedHashMap<>();
        for (int i = 0; i < clipThenKeep.length; i += 2) {
            @SuppressWarnings("unchecked") List<long[]> k = (List<long[]>) clipThenKeep[i + 1];
            m.put((AudioClip) clipThenKeep[i], k);
        }
        return QuietTogether.plan(voice, KEEP, m);
    }

    static void playingTogether() {
        // A second microphone, started 1 s before the voice (voice at 1 s: gaps at 3-4 s and 7-9 s of the timeline).
        project();
        AudioClip mic = sound(0, 12_000, "g");
        eq(QuietTogether.across(voice, KEEP, Arrays.asList(voice, mic, sound(20_000, 500, "x"))).size(), 1, "only the mic plays across a gap");
        // It is quiet 2.5-4.5 s and 6.5-9.5 s: both gaps go, in both sounds, and they stay in step after them.
        QuietTogether.Plan p = together(mic, Arrays.asList(new long[]{0, 2500}, new long[]{4500, 6500}, new long[]{9500, 12_000}));
        eq(p.gaps, 2, "both are quiet in both gaps");
        eq(p.savedMs, 3000, "3 s go");
        List<AudioClip> v = p.cuts.get(voice), g = p.cuts.get(mic);
        check(g != null && g.size() == 3, "the mic is cut too");
        for (long t = 1000; t < 8000; t += 250) eq(sourceAt(g, t) - sourceAt(v, t), 1000, "in step at " + t + " ms");
        eq(g.get(2).getEndOnTimelineMs(), 9000, "the mic ends 3 s earlier");
        // It speaks 7.5-8 s, inside the second gap: only the quiet parts long enough go, its words stay.
        p = together(mic, Arrays.asList(new long[]{0, 2500}, new long[]{4500, 6500}, new long[]{7500, 8000}, new long[]{9500, 12_000}));
        eq(p.gaps, 3, "the gap is cut around the words said in it");
        eq(p.savedMs, 1000 + 500 + 1000, "and the words stay");
        long said = 0;
        for (AudioClip a : p.cuts.get(mic)) said += Math.max(0, Math.min(a.getOutPointMs(), 8000) - Math.max(a.getInPointMs(), 7500));
        eq(said, 500, "all of them");
        // It speaks through the whole second gap.
        p = together(mic, Arrays.asList(new long[]{0, 2500}, new long[]{4500, 12_000}));
        eq(p.gaps, 1, "a gap somebody talks through is left");
        eq(p.kept, 1, "and counted, to be said");
        // Music under it all: no gaps of its own, so it neither stops the cut nor is cut.
        AudioClip song = sound(0, 60_000, "m");
        p = together(song, Arrays.asList(new long[]{0, 60_000}));
        eq(p.gaps, 2, "music under it does not stop the cut");
        eq(p.cuts.size(), 1, "and is not cut");
        // A short sound put in a gap stays, with the time it needs.
        AudioClip ding = sound(7500, 500, "s");
        p = together(ding, Arrays.asList(new long[]{0, 500}));
        eq(p.savedMs, 1000 + 500 + 1000, "a sound put in a gap keeps its place");
        // Muted: heard by nobody, so it stops nothing, and is still kept in step.
        mic.setMuted(true);
        p = together(mic, Arrays.asList(new long[]{0, 2500}, new long[]{4500, 12_000}));
        eq(p.gaps, 2, "a muted recording stops nothing");
        check(p.cuts.containsKey(mic), "and is cut with it, to be right when it is heard again");
        // Undo is exact: the originals were not touched.
        eq(voice.getOffsetMs() + voice.getInPointMs(), 1000, "the voice itself is untouched");
        eq(voice.getOutPointMs(), 10_000, "to its end");
        eq(mic.getOutPointMs(), 12_000, "and the mic");

        // In the timeline: a title after the talk, and both rows closed up by the same rule.
        project();
        mic = sound(0, 12_000, "g");
        tl.addAudioClip(mic, false);
        TextOverlayItem t = text(11_500, 12_000);
        tl.addTextOverlay(t);
        p = together(mic, Arrays.asList(new long[]{0, 2500}, new long[]{4500, 6500}, new long[]{9500, 12_000}));
        List<AudioClip> in = new ArrayList<>();
        for (Map.Entry<AudioClip, List<AudioClip>> e : p.cuts.entrySet()) {
            int at = tl.getAudioClips().indexOf(e.getKey());
            tl.removeAudioClip(e.getKey());
            tl.insertAudioClips(at, e.getValue());
            in.addAll(e.getValue());
        }
        SoundCutRipple.close(tl, voice, p.cuts.get(voice), in, new ArrayList<>());
        eq(t.getStartMs(), 8500, "the title follows");
        eq(p.cuts.get(mic).get(1).getOffsetMs(), 3000, "the mic's pieces are not moved a second time");
    }

    static float gain(List<? extends VolumeKeyframe> k, long ms) {
        if (k.isEmpty()) return 1f;
        if (ms <= k.get(0).timeMs) return k.get(0).volume;
        for (int i = 1; i < k.size(); i++) {
            VolumeKeyframe a = k.get(i - 1), b = k.get(i);
            if (ms <= b.timeMs) return a.volume + (b.volume - a.volume) * (ms - a.timeMs) / (float) Math.max(1, b.timeMs - a.timeMs);
        }
        return k.get(k.size() - 1).volume;
    }

    static List<String> struck(String text) {
        Transcript t = new Transcript();
        int i = 0;
        for (String w : text.split(" ")) t.words.add(new TranscriptWord(w, i * 300, i++ * 300 + 250));
        t.strikeFillers();
        List<String> out = new ArrayList<>();
        for (TranscriptWord w : t.words) if (w.struck) out.add(w.text);
        return out;
    }

    static Clip filmed(long len, long out) {
        Clip c = new Clip(null, len);
        c.setOutPointMs(out);
        return c;
    }

    /** What plays under a timeline moment: the source ms of the film clip there. */
    static long filmAt(long t) {
        for (int i = 0; i < tl.getClipCount(); i++) {
            long s = tl.getClipStartMs(i);
            if (t >= s && t < s + tl.getClipSpanMs(i)) return tl.getClip(i).getInPointMs() + t - s;
        }
        return -1;
    }

    /**
     * W1-P014i: the gaps of a FILM clip (10 s, the same words) are cut, another clip after it. A microphone that ran
     * beside the camera, a title and a sound over the later words, music under all.
     */
    static void filmGaps() {
        for (String mode : new String[]{"ripple", "gap"}) {
            boolean ripple = mode.equals("ripple");
            tl = new Timeline();
            tl.setRippleMode(mode);
            Clip first = filmed(10_000, 10_000), second = filmed(5000, 5000);
            tl.addClip(first); tl.addClip(second);
            tl.addTransition(new Transition(Transition.Type.values()[0], 400, 0));
            AudioClip mic = sound(0, 14_000, "g"), music = sound(0, 15_000, "m"), hit = sound(8500, 400, "h");
            for (AudioClip a : new AudioClip[]{mic, music, hit}) tl.addAudioClip(a, false);
            TextOverlayItem title = text(8200, 9200), later = text(11_000, 12_000), early = text(500, 1500);
            for (TextOverlayItem t : new TextOverlayItem[]{title, later, early}) { tl.addTextOverlay(t); tl.attachOverlayToHostUnderStart(t); }
            RippleAnswer.Times was = RippleAnswer.capture(tl);

            AudioClip stand = FilmGapCut.standIn(tl, 0);
            Map<AudioClip, List<long[]>> heard = new LinkedHashMap<>();
            check(QuietTogether.across(stand, KEEP, tl.getAudioClips()).equals(Arrays.asList(mic, music)), "film: the two that play across a gap are listened to");
            heard.put(mic, Arrays.asList(new long[]{0, 2000}, new long[]{3000, 6000}, new long[]{8000, 14_000}));
            heard.put(music, Arrays.asList(new long[]{0, 15_000}));
            QuietTogether.Plan p = QuietTogether.plan(stand, KEEP, heard);
            eq(p.gaps, 2, "film: both gaps go"); eq(p.savedMs, 3000, "film: 3 s");
            check(!p.cuts.containsKey(music), "film: the music is left whole");
            FilmGapCut film = new FilmGapCut(tl, 0, stand, p.cuts.get(stand));
            List<AudioClip> own = p.cuts.get(mic);
            film.swapIn(); film.swapIn();
            tl.removeAudioClip(mic); tl.insertAudioClips(0, own);
            RippleAnswer.Outcome o = film.close(own, new ArrayList<>());
            check(o.moved == ripple, mode + ": the project's own answer");
            eq(tl.getClipCount(), 4, mode + ": three pieces and the next clip");
            eq(tl.getTransitions().get(0).clipIndex, 2, mode + ": the transition is still on the way to the next clip");
            RippleAnswer.restore(tl, ripple ? o.asDone : o.other);
            for (long t = 50; t < 7000; t += 100) {
                if (filmAt(t) != sourceAt(own, t)) { check(false, mode + ": the microphone is in step with the film at " + t + ": " + sourceAt(own, t) + " under " + filmAt(t)); break; }
            }
            eq(sourceAt(own, 8000), 11_000, mode + ": and past the cut clip");
            eq(title.getStartMs(), 5200, mode + ": the title over the last words came 3 s earlier");
            check(film.clips().get(2).getId().equals(title.getHostClipId()), mode + ": and rides the piece it is over");
            eq(title.getHostOffsetMs(), 200, mode + ": at its place there");
            eq(hit.getOffsetMs(), 5500, mode + ": so did the sound");
            eq(later.getStartMs(), 8000, mode + ": and the title over the next clip");
            check(second.getId().equals(later.getHostClipId()), mode + ": which still rides that clip");
            eq(early.getStartMs(), 500, mode + ": a title before the first gap stays");
            eq(music.getOffsetMs(), 0, mode + ": the music too");
            RippleAnswer.restore(tl, ripple ? o.other : o.asDone);
            eq(title.getStartMs(), 8200, mode + ": left alone, the title keeps its time");
            check(second.getId().equals(title.getHostClipId()), mode + ": and rides the clip that is there now");
            film.swapOut();
            for (AudioClip a : own) tl.removeAudioClip(a);
            tl.insertAudioClips(0, Arrays.asList(mic));
            RippleAnswer.restore(tl, was);
            check(RippleAnswer.capture(tl).equals(was), mode + ": Undo puts every layer back, riders too");
            eq(tl.getTransitions().get(0).clipIndex, 0, mode + ": and the transition");
            check(tl.getClipCount() == 2 && tl.getClip(0) == first, mode + ": and the clip");
        }
        // At 2x, and starting later: the stand-in is where the clip is.
        tl = new Timeline();
        tl.addClip(filmed(4000, 4000));
        Clip fast = filmed(20_000, 20_000);
        fast.setSpeedMultiplier(2f);
        tl.addClip(fast);
        AudioClip s = FilmGapCut.standIn(tl, 1);
        eq(s.getOffsetMs(), 4000, "2x: it starts with the clip");
        eq(s.getEndOnTimelineMs(), tl.getClipStartMs(1) + tl.getClipSpanMs(1), "2x: and ends with it");
        TextOverlayItem t = text(12_000, 13_000);
        tl.addTextOverlay(t);
        QuietTogether.Plan p = QuietTogether.plan(s, Arrays.asList(new long[]{0, 4000}, new long[]{8000, 20_000}), new LinkedHashMap<>());
        FilmGapCut film = new FilmGapCut(tl, 1, s, p.cuts.get(s));
        film.swapIn();
        film.close(new ArrayList<>(), new ArrayList<>());
        eq(t.getStartMs(), 10_000, "2x: a 4 s gap of the file is 2 s on the timeline");
    }

    /** The screen and the webcam filmed as one: the webcam's words keep a gap open, and it is cut with the film. */
    static void webcamWithTheFilm() {
        tl = new Timeline();
        tl.setRippleMode("ripple");
        Clip screen = filmed(10_000, 10_000), cam = filmed(10_000, 10_000);
        tl.addClip(screen);
        cam.setLayerId("cam");
        cam.setOverlayAudioEnabled(true);
        cam.setAudioMuted(false);
        tl.addOverlayClip(cam);
        Timeline.linkClips(screen, cam);
        eq(PipsAlong.heard(tl, false).sounds().size(), 0, "webcam: it stays with its film when only a sound is cut");
        PipsAlong pips = PipsAlong.heard(tl, true);
        AudioClip stand = FilmGapCut.standIn(tl, 0), voice = pips.sounds().get(0);
        check(QuietTogether.across(stand, KEEP, pips.among(tl.getAudioClips())).contains(voice), "webcam: it is listened to");
        Map<AudioClip, List<long[]>> heard = new LinkedHashMap<>();
        heard.put(voice, Arrays.asList(new long[]{0, 2000}, new long[]{3000, 10_000}));
        eq(QuietTogether.plan(stand, KEEP, heard).gaps, 1, "webcam: a gap it talks through stays");
        heard.put(voice, KEEP);
        QuietTogether.Plan p = QuietTogether.plan(stand, KEEP, heard);
        eq(p.gaps, 2, "webcam: both gaps go");
        PipsAlong.Swap pictures = pips.cut(tl, p.cuts.keySet(), p.spans);
        FilmGapCut film = new FilmGapCut(tl, 0, stand, p.cuts.get(stand));
        film.swapIn();
        pictures.in(tl);
        film.close(new ArrayList<>(), pictures.made);
        eq(tl.getOverlayClips().size(), 3, "webcam: three pieces");
        for (int i = 0; i < 3; i++) {
            Clip f = tl.getClip(i), c = tl.getOverlayClips().get(i);
            eq(c.getOverlayStartMs(), tl.getClipStartMs(i), "webcam: piece " + i + " begins with the film's");
            eq(c.getInPointMs(), f.getInPointMs(), "webcam: on the same moment");
            eq(c.getOutPointMs(), f.getOutPointMs(), "webcam: to the same moment");
            check(tl.findLinkedClip(f) == c && tl.findLinkedClip(c) == f, "webcam: and they are still one, piece " + i);
        }
        film.swapOut();
        pictures.out(tl);
        check(tl.getOverlayClips().size() == 1 && tl.getOverlayClips().get(0) == cam && tl.findLinkedClip(screen) == cam
                && tl.findLinkedClip(cam) == screen, "webcam: Undo gives both back as one");
    }

    public static void main(String[] args) {
        filmGaps();
        webcamWithTheFilm();
        // ── every lane follows ─────────────────────────────────────────────────────────
        project();
        TextOverlayItem before = text(1500, 2500), in2nd = text(5000, 6000), inGap = text(3200, 3600), across = text(2000, 8000),
                after = text(12_000, 13_000), open = text(5000, Long.MAX_VALUE);
        for (TextOverlayItem t : new TextOverlayItem[]{before, in2nd, inGap, across, after, open}) tl.addTextOverlay(t);
        AudioClip next = sound(11_000, 3000, "v"), song = sound(0, 60_000, "m"), guest = sound(9500, 1000, "g");
        tl.addAudioClip(next, false); tl.addAudioClip(song, false); tl.addAudioClip(guest, false);
        AdjustmentLayer look = new AdjustmentLayer();
        look.setStartMs(4000); look.setDurationMs(3000);          // exactly the second piece
        tl.addAdjustmentLayer(look);
        RippleAnswer.Times was = RippleAnswer.capture(tl);
        RippleAnswer.Outcome o = cut();
        check(o.moved, "no film: the layers follow the sound");
        eq(pieces.size(), 3, "three pieces");
        eq(pieces.get(1).getOffsetMs(), 3000, "the second piece closed up");
        eq(before.getStartMs(), 1500, "a text before the first gap stays");
        eq(in2nd.getStartMs(), 4000, "a text over the second piece came 1 s earlier");
        eq(in2nd.getEndMs(), 5000, "and still ends on the same word");
        eq(inGap.getStartMs(), 3000, "a text inside a cut gap sits at the seam");
        eq(inGap.getEndMs(), 3400, "and keeps its own length, being short");
        eq(across.getStartMs(), 2000, "a text across two gaps starts where it did");
        eq(across.getEndMs(), 6000, "and ends at the seam its last moment fell in");
        eq(after.getStartMs(), 9000, "a text after the voice came 3 s earlier");
        eq(open.getEndMs(), Long.MAX_VALUE, "a text to the end of the project still runs to the end");
        eq(look.getStartMs(), 3000, "a look over the second piece starts with it");
        eq(look.getDurationMs(), 3000, "and is as long as it");
        eq(next.getOffsetMs(), 8000, "the next clip on the same lane closed up");
        eq(song.getOffsetMs(), 0, "a song under everything stays at the start");
        eq(guest.getOffsetMs(), 6500, "a sound on another lane came along (9.5 s is 0.5 s into the last piece)");
        eq(o.layersThatDiffer(), 8, "eight layers to offer the other answer for");
        RippleAnswer.restore(tl, o.other);
        check(RippleAnswer.capture(tl).placedAs(was, o.asDone), "Leave them puts every layer back");
        eq(look.getDurationMs(), 3000, "the look's length too");
        RippleAnswer.restore(tl, o.asDone);
        eq(across.getEndMs(), 6000, "and Move them brings them along again");

        // Two sounds back to back on another lane, the first across a gap: the second must not land on it.
        project();
        AudioClip a = sound(500, 4000, "g"), b = sound(4500, 1000, "g");
        tl.addAudioClip(a, false); tl.addAudioClip(b, false);
        cut();
        eq(b.getOffsetMs(), 4500, "it stays behind the sound before it on its lane");

        // Over film the layers stay on their footage; the other answer moves them.
        project();
        Clip film = new Clip(null, 60_000);
        film.setOutPointMs(30_000);
        tl.addClip(film);
        TextOverlayItem t = text(12_000, 13_000);
        tl.addTextOverlay(t);
        o = cut();
        check(!o.moved, "over film: the layers stay");
        eq(t.getStartMs(), 12_000, "the text stays on its footage");
        check(o.layersThatDiffer() == 1, "and moving it is offered");
        RippleAnswer.restore(tl, o.other);
        eq(t.getStartMs(), 9000, "Move them moves it 3 s");

        // The automatic black under a text is not film.
        project();
        Clip black = new Clip(null, 60_000);
        black.setDisplayName(SpineTail.AUTO_BLANK_NAME);
        tl.addClip(black);
        check(cut().moved, "the automatic black is not film");
        // A project set to leave gaps keeps its layers.
        project();
        tl.setRippleMode("gap");
        tl.addTextOverlay(text(12_000, 13_000));
        check(!cut().moved, "a project in gap mode leaves them");

        // ── fades and dips stay on their sound ─────────────────────────────────────────
        project();
        voice.setVolumeKeyframes(Arrays.asList(new VolumeKeyframe(0, 0f), new VolumeKeyframe(500, 1f),
                new VolumeKeyframe(9500, 1f), new VolumeKeyframe(10_000, 0f)));
        cut();
        check(gain(pieces.get(0).getVolumeKeyframes(), 0) == 0f, "the first piece fades in");
        check(gain(pieces.get(1).getVolumeKeyframes(), 0) == 1f, "the second does not fade in again");
        check(gain(pieces.get(2).getVolumeKeyframes(), 0) == 1f, "nor the third");
        check(gain(pieces.get(2).getVolumeKeyframes(), 2000) < 0.01f, "which fades out at its end");
        // At double speed too.
        project();
        voice.setSpeed(2f);
        voice.setVolumeKeyframes(Arrays.asList(new VolumeKeyframe(0, 0f), new VolumeKeyframe(500, 1f)));
        cut();
        eq(pieces.get(2).getEndOnTimelineMs(), 4500, "at 2x the pieces are 3.5 s in all");
        check(gain(pieces.get(1).getVolumeKeyframes(), 0) == 1f, "at 2x the second piece does not fade in again");

        // ── the music ducks under every piece ──────────────────────────────────────────
        Ducker.Params p = new Ducker.Params();
        List<TranscriptWord> words = Arrays.asList(new TranscriptWord("one", 500, 1500), new TranscriptWord("two", 4000, 5000),
                new TranscriptWord("three", 8500, 9500));
        List<long[]> said = new ArrayList<>();
        // Set apart on the lane so each has its own dip: pieces at 0, 10 s and 20 s; each carries all the words.
        long[] at = {0, 10_000, 20_000};
        for (int i = 0; i < 3; i++) Ducker.addWords(said, words, at[i], KEEP.get(i)[0], 1f, at[i], at[i] + KEEP.get(i)[1] - KEEP.get(i)[0]);
        eq(said.size(), 3, "each piece counts the words it plays, not the whole transcript");
        List<VolumeKeyframe> k = Ducker.curve(said, 0, 30_000, p);
        check(gain(k, 1000) < 0.3f, "ducked under the first piece");
        check(gain(k, 11_500) < 0.3f, "ducked under the second");
        check(gain(k, 21_000) < 0.3f, "ducked under the third");
        check(gain(k, 6000) > 0.95f && gain(k, 16_000) > 0.95f, "and up between them");
        said.clear();
        int[] env = new int[1000];
        Arrays.fill(env, 2);
        Arrays.fill(env, 100, 900, 100);          // speaks 1-9 s; the clip only plays 3-5 s
        Ducker.addSpeech(said, env, 100, 0, 3000, 5000, p);
        eq(said.size(), 1, "one stretch of speech");
        eq(said.get(0)[0], 3000, "none of it before the clip starts");
        eq(said.get(0)[1], 5000, "nor after it ends");

        // ── ums out, meant repeats kept ────────────────────────────────────────────────
        eq(struck("it was very very cold and no no no").size(), 0, "very very and no no no are meant");
        eq(struck("he had had enough and that that is is fine").size(), 0, "had had and that that can be right");
        check(struck("um over the the lake uh yes").equals(Arrays.asList("um", "the", "uh")), "ums and a stumble go");
        check(struck("and the um the lake").equals(Arrays.asList("um", "the")), "a stumble around an um goes");
        eq(struck("we saw it. It was big").size(), 0, "the same word across a full stop is two sentences");

        eq(struck("I like it and it sounds like rain and she was like no").size(), 0, "a like that means something stays");
        check(struck("it was, like, huge").equals(Arrays.asList("like,")), "a like between commas goes");
        check(struck("Like, I went").equals(Arrays.asList("Like,")), "and one before a comma at the start");
        eq(struck("things people like, such as tea").size(), 0, "but not a verb before a comma");
        check(struck("I like like it").equals(Arrays.asList("like")), "a stumbled like loses one");
        Transcript seen = new Transcript();
        seen.words.add(new TranscriptWord("um", 0, 100));
        eq(seen.findFillers().size(), 1, "finding tells what would go");
        check(!seen.words.get(0).struck, "and takes nothing out");

        playingTogether();

        System.out.println(pass + " passed, " + fail + " failed");
        if (fail > 0) System.exit(1);
    }
}
