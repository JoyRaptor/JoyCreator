import com.fadcam.ui.faditor.audio.AudioSilenceCut;
import com.fadcam.ui.faditor.audio.Ducker;
import com.fadcam.ui.faditor.model.AdjustmentLayer;
import com.fadcam.ui.faditor.model.AudioClip;
import com.fadcam.ui.faditor.model.Clip;
import com.fadcam.ui.faditor.model.RippleAnswer;
import com.fadcam.ui.faditor.model.SoundCutRipple;
import com.fadcam.ui.faditor.model.SpineTail;
import com.fadcam.ui.faditor.model.TextOverlayItem;
import com.fadcam.ui.faditor.model.Timeline;
import com.fadcam.ui.faditor.model.VolumeKeyframe;
import com.fadcam.ui.faditor.transcript.Transcript;
import com.fadcam.ui.faditor.transcript.TranscriptWord;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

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

    public static void main(String[] args) {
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
        eq(inGap.getEndMs(), 3100, "and is still there to be found");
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

        System.out.println(pass + " passed, " + fail + " failed");
        if (fail > 0) System.exit(1);
    }
}
