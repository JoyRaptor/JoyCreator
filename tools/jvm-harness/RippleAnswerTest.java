import com.fadcam.ui.faditor.model.AudioClip;
import com.fadcam.ui.faditor.model.Clip;
import com.fadcam.ui.faditor.model.RippleAnswer;
import com.fadcam.ui.faditor.model.RippleCheck;
import com.fadcam.ui.faditor.model.TextOverlayItem;
import com.fadcam.ui.faditor.model.Timeline;

import java.util.Map;

/**
 * STU-5 ripple check with a way back: an edit that changes the length closes the project's own way, and the other
 * answer (leave the layers / move them) is offered as a fold on top of the edit, so Undo and Redo never move a layer
 * twice. Real Timeline, the editor's own Undo shape (the trim re-runs its structural step in the project's mode).
 */
public class RippleAnswerTest {
    static int pass = 0, fail = 0;
    static void check(boolean ok, String name) { if (ok) pass++; else { fail++; System.out.println("FAIL " + name); } }
    static void eq(long got, long want, String name) { check(got == want, name + "  (got " + got + ", want " + want + ")"); }

    static Clip clip(long durMs) {
        Clip c = new Clip(null, 600_000);
        c.setInPointMs(0);
        c.setOutPointMs(durMs);
        return c;
    }

    static TextOverlayItem text(long start, long end) {
        TextOverlayItem t = new TextOverlayItem("Hi", 0xFFFFFFFF, 0.5f, 0.5f, 0.1f, 0f);
        t.setTimeRange(start, end);
        return t;
    }

    static Timeline tl;
    static TextOverlayItem early, late;
    static AudioClip song;

    /** Two 10 s clips, a text over each, a song from 15 s. */
    static void project(String mode) {
        tl = new Timeline();
        tl.addClip(clip(10_000));
        tl.addClip(clip(10_000));
        tl.setRippleMode(mode);
        early = text(2_000, 4_000);
        late = text(14_000, 16_000);
        tl.addTextOverlay(early);
        tl.addTextOverlay(late);
        song = new AudioClip(null, 30_000);
        song.setOffsetMs(15_000);
        tl.addAudioClip(song);
    }

    /** The editor's trim: the first clip's out point inside a structural step, closed by RippleAnswer. */
    static RippleAnswer.Outcome trimFirst(long outMs) {
        Map<String, Long> before = tl.beginStructural();
        tl.getClip(0).setOutPointMs(outMs);
        return RippleAnswer.close(tl, before);
    }

    /** The editor's Undo/Redo of a trim: the same structural step in the project's own mode. */
    static void replayTrim(long outMs) {
        Map<String, Long> before = tl.beginStructural();
        tl.getClip(0).setOutPointMs(outMs);
        tl.endStructural(before);
    }

    public static void main(String[] args) {
        // A ripple project: the edit moves the layers after the point, as it always did.
        project("ripple");
        RippleAnswer.Outcome o = trimFirst(9_000);
        check(o != null, "an outermost bracket gives an answer to offer");
        check(o.moved, "a ripple project moved the layers");
        eq(late.getStartMs(), 13_000, "as done: the text after the point moved with its clip");
        eq(song.getOffsetMs(), 14_000, "as done: the song moved");
        eq(early.getStartMs(), 2_000, "the text before the point did not move");
        eq(o.layersThatDiffer(), 2, "the other answer would put 2 layers elsewhere");
        check("ripple".equals(tl.getRippleMode()), "working out the other answer left the project's setting alone");

        // The editor's tidy-up after an edit may re-home a text's anchor without moving it: the line still offers.
        late.setHostAnchor(tl.getClip(1).getId(), 4_000);
        check(RippleAnswer.capture(tl).placedAs(o.asDone, o.other), "a re-homed anchor alone still counts as placed as done");
        late.setTimeRange(13_500, 15_500);
        check(!RippleAnswer.capture(tl).placedAs(o.asDone, o.other), "a layer moved in the meantime: nothing is offered");
        late.setTimeRange(13_000, 15_000);

        // The way back, folded into the edit: Leave them.
        RippleAnswer.restore(tl, o.other);
        eq(late.getStartMs(), 14_000, "Leave them: the text is back at its clock time");
        eq(song.getOffsetMs(), 15_000, "Leave them: the song too");
        // One Undo: the fold first, then the trim, the way it was done.
        RippleAnswer.restore(tl, o.asDone);
        replayTrim(10_000);
        eq(late.getStartMs(), 14_000, "one Undo puts the text where it was before the edit");
        eq(song.getOffsetMs(), 15_000, "and the song");
        eq(tl.getVideoTrackDurationMs(), 20_000, "and the clips' length");
        // Redo: the trim, then the fold.
        replayTrim(9_000);
        RippleAnswer.restore(tl, o.other);
        eq(late.getStartMs(), 14_000, "Redo gives Leave again, not a double move");
        eq(song.getOffsetMs(), 15_000, "Redo: the song stays left");

        // The route the hidden check had (close the edit the other way): the editor's Undo moves the text a second time.
        project("ripple");
        long totalBefore = tl.getVideoTrackDurationMs();
        Map<String, Long> b = tl.beginStructural();
        tl.getClip(0).setOutPointMs(9_000);
        RippleCheck.summarize(tl, totalBefore, 10_000);
        RippleCheck.finish(tl, b, RippleCheck.Choice.LEAVE);
        replayTrim(10_000);
        check(late.getStartMs() != 14_000,
                "the old route's Undo leaves the text off its time (why the answer is a fold now)  (got " + late.getStartMs() + ")");

        // A gap project: the edit leaves them; the other answer moves them.
        project("gap");
        o = trimFirst(9_000);
        check(!o.moved, "a gap project left the layers");
        eq(late.getStartMs(), 14_000, "gap, as done: the text stays");
        RippleAnswer.restore(tl, o.other);
        eq(late.getStartMs(), 13_000, "gap, Move them: the text moves with its clip");
        eq(song.getOffsetMs(), 14_000, "gap, Move them: the song too");
        check("gap".equals(tl.getRippleMode()), "the project stays gap");
        RippleAnswer.restore(tl, o.asDone);
        replayTrim(10_000);
        eq(late.getStartMs(), 14_000, "gap: one Undo puts the text back");
        eq(song.getOffsetMs(), 15_000, "gap: one Undo puts the song back");

        // Nothing placed after the point: nothing to offer.
        project("ripple");
        tl.removeTextOverlay(late);
        tl.removeAudioClip(song);
        o = trimFirst(9_000);
        eq(o.layersThatDiffer(), 0, "nothing after the point: nothing to offer");

        // A nested bracket closes as before and offers nothing: the outer one owns the shift.
        project("ripple");
        Map<String, Long> outer = tl.beginStructural();
        Map<String, Long> inner = tl.beginStructural();
        tl.getClip(0).setOutPointMs(9_000);
        check(RippleAnswer.close(tl, inner) == null, "a nested bracket offers nothing");
        eq(late.getStartMs(), 14_000, "and moves nothing yet");
        o = RippleAnswer.close(tl, outer);
        eq(late.getStartMs(), 13_000, "the outer bracket moves the text once");
        eq(o.layersThatDiffer(), 2, "and offers the other answer");

        System.out.println("RippleAnswerTest: " + pass + " pass, " + fail + " fail");
        if (fail > 0) System.exit(1);
    }
}
