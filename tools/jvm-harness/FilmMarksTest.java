import com.fadcam.ui.faditor.markers.MarkerWorkspace;
import com.fadcam.ui.faditor.model.AudioClip;
import com.fadcam.ui.faditor.model.Clip;
import com.fadcam.ui.faditor.model.FilmGapCut;
import com.fadcam.ui.faditor.model.RiderPositions;
import com.fadcam.ui.faditor.model.RippleAnswer;
import com.fadcam.ui.faditor.model.TextOverlayItem;
import com.fadcam.ui.faditor.model.Timeline;
import com.fadcam.ui.faditor.undo.EditAction;
import com.fadcam.ui.faditor.undo.EditActions;
import com.fadcam.ui.faditor.undo.UndoManager;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;

/**
 * STU-regioncut: bookmarks and regions go with their footage as the layers do: after a cut, an insert, a new length or speed and a
 * reorder, by the ripple button and by "Leave them" / "Move them", with one Undo and one Redo. Real Timeline and UndoManager; undo
 * and redo in the editor's order (see ClipInsertUndoTest).
 *
 * Run: bash tools/jvm-harness/run-filmmarks.sh
 */
public class FilmMarksTest {
    static int pass = 0, fail = 0;
    static void check(boolean ok, String name) { if (ok) pass++; else { fail++; System.out.println("FAIL " + name); } }

    static Timeline tl;
    static UndoManager um;
    static MarkerWorkspace.State marks;

    static Clip clip(long ms) {
        Clip c = new Clip(null, 600_000);
        c.setInPointMs(0);
        c.setOutPointMs(ms);
        return c;
    }

    /** Clips of 10 s each, undo as in the editor, and no marks yet. */
    static void film(String mode, int clips) {
        tl = new Timeline();
        for (int i = 0; i < clips; i++) tl.addClip(clip(10_000));
        tl.setRippleMode(mode);
        marks = new MarkerWorkspace.State();
        tl.marks().set(marks);
        um = new UndoManager();
        um.setPositionKeeper(new UndoManager.PositionKeeper() {
            public Object capturePositions() { return RiderPositions.capture(tl); }
            public void restorePositions(Object p) { ((RiderPositions) p).restore(tl); }
        });
    }

    static MarkerWorkspace.Region region(String name, long in, long out) {
        MarkerWorkspace.Region r = new MarkerWorkspace.Region(name, in, out, 2);
        marks.regions.add(r);
        return r;
    }

    static MarkerWorkspace.Point point(String name, long at) {
        MarkerWorkspace.Point p = new MarkerWorkspace.Point(name, at, 1);
        marks.points.add(p);
        return p;
    }

    static TextOverlayItem title(long from, long to) {
        TextOverlayItem t = new TextOverlayItem("t", 0xFFFFFFFF, 0.5f, 0.5f, 0.1f, 0f);
        t.setTimeRange(from, to);
        tl.addTextOverlay(t);
        return t;
    }

    static String told() {
        StringBuilder b = new StringBuilder();
        for (MarkerWorkspace.Region r : marks.sortedRegions()) b.append(r.name).append(' ').append(r.inMs).append('-').append(r.outMs).append(' ');
        for (MarkerWorkspace.Point p : marks.sortedPoints()) b.append(p.name).append(' ').append(p.timeMs).append(' ');
        return b.toString().trim();
    }

    static void is(String want, String name) { check(want.equals(told()), name + "  (got " + told() + ", want " + want + ")"); }

    /** An edit as the editor makes it: the step, the bracket, the answer, and the tick after it. */
    static RippleAnswer.Outcome edit(EditAction step) {
        um.resetBaseline();
        Map<String, Long> before = tl.beginStructural();
        step.execute();
        um.recordAction(step);
        RippleAnswer.Outcome o = RippleAnswer.close(tl, before);
        um.resetBaseline();
        return o;
    }

    static RippleAnswer.Outcome delete(int i) { return edit(new EditActions.DeleteClipAction(tl, tl.getClip(i), i)); }

    static RippleAnswer.Outcome trim(int i, long in, long out) {
        Clip c = tl.getClip(i);
        return edit(new EditActions.TrimAction(tl, c, c.getInPointMs(), c.getOutPointMs(), in, out));
    }

    static void undo() {
        Map<String, Long> before = tl.beginStructural();
        um.undo();
        tl.endStructural(before);
        um.applyPendingPositionRestore();
    }

    static void redo() {
        Map<String, Long> before = tl.beginStructural();
        um.redo();
        tl.endStructural(before);
        um.applyPendingPositionRestore();
    }

    /** One Undo gives what was, one Redo what the edit gave; twice, so nothing drifts. */
    static void undoAndRedo(String was, String name) {
        String done = told();
        for (int i = 0; i < 2; i++) {
            undo();
            is(was, name + ": one Undo");
            redo();
            is(done, name + ": one Redo");
        }
    }

    /** The other answer in one tap, folded into the edit's step (tools/RippleAnswerLine.fold). */
    static void tap(RippleAnswer.Outcome o) {
        RippleAnswer.place(tl, o.other);
        um.amendOrRecord(new EditActions.LambdaAction("the other answer",
                () -> RippleAnswer.place(tl, o.other), () -> RippleAnswer.place(tl, o.asDone)));
        um.resetBaseline();
    }

    public static void main(String[] args) {
        cutBefore();
        cutInside();
        cutAcross();
        cutWhole();
        pieceOut();
        trimmedEnd();
        gapMode();
        leaveAndMove();
        insertAndReorder();
        speed();
        split();
        quietGaps();
        soundOnly();
        overlapping();
        oldProjects();
        lifted();
        otherFilmInItsPlace();
        told_once();
        startDragged();
        startDraggedOutAgain();
        startDraggedElsewhere();
        cutsAreNoDrag();
        rememberedAndUndone();
        System.out.println("FilmMarksTest: " + pass + " passed, " + fail + " failed");
        if (fail > 0) System.exit(1);
    }

    /** A piece cut out of a clip in one step, the clip staying as the first part (Joybot's cut): what lay after it finds the second part. */
    static void pieceOut() {
        film("ripple", 2);
        region("R", 2_000, 6_000);
        region("In", 3_200, 3_800);
        region("Late", 7_000, 12_000);
        point("A", 1_000);
        point("B", 3_500);
        point("C", 8_000);
        String was = told();
        Clip first = tl.getClip(0), second = clip(10_000);
        second.setInPointMs(4_000);
        edit(new EditActions.LambdaAction("a piece out",
                () -> { first.setOutPointMs(3_000); tl.addClip(1, second); },
                () -> { tl.removeClip(1); first.setOutPointMs(10_000); }));
        is("R 2000-5000 Late 6000-11000 A 1000 B 3000 C 7000", "a piece cut out");
        undoAndRedo(was, "a piece cut out");
    }

    static void cutBefore() {
        film("ripple", 3);
        region("R", 12_000, 15_000);
        point("B", 13_000);
        TextOverlayItem t = title(12_000, 15_000);
        String was = told();
        delete(0);
        is("R 2000-5000 B 3000", "a clip before them deleted: they stay on their footage");
        check(t.getStartMs() == 2_000 && t.getEndMs() == 5_000, "and so does a title over the same footage");
        undoAndRedo(was, "deleted before");
        film("ripple", 3);
        region("R", 12_000, 15_000);
        was = told();
        trim(0, 0, 7_000);
        is("R 9000-12000", "the clip before made shorter");
        undoAndRedo(was, "shorter before");
        film("ripple", 3);
        region("R", 2_000, 5_000);
        delete(1);
        is("R 2000-5000", "a cut after it changes nothing");
    }

    static void cutInside() {
        film("ripple", 3);
        region("R", 5_000, 25_000);
        point("B", 14_000);
        String was = told();
        delete(1);
        is("R 5000-15000 B 10000", "film inside it cut away: it covers what is left, and the bookmark there is on the seam");
        undoAndRedo(was, "cut inside");
    }

    static void cutAcross() {
        film("ripple", 3);
        region("Head", 15_000, 25_000);
        region("Tail", 5_000, 15_000);
        String was = told();
        delete(1);
        is("Tail 5000-10000 Head 10000-15000", "film cut across an end: that end is on the seam");
        undoAndRedo(was, "cut across");
    }

    static void cutWhole() {
        film("ripple", 3);
        MarkerWorkspace.Region gone = region("Gone", 12_000, 18_000);
        region("Whole", 10_000, 20_000);
        region("Next", 20_000, 22_000);
        region("Before", 8_000, 10_000);
        point("B", 15_000);
        marks.activeRegionId = gone.id;
        marks.loopEnabled = true;
        String was = told();
        delete(1);
        is("Before 8000-10000 Next 10000-12000 B 10000", "a region goes with all its film; the bookmark stays, on the seam");
        undoAndRedo(was, "cut whole");
        undo();
        check(marks.loopEnabled && gone.id.equals(marks.activeRegionId), "Undo brings it back as the one that loops");
        for (MarkerWorkspace.Region r : marks.regions) if (r.name.equals("Gone")) check(r.id.equals(gone.id) && r.color == 2, "as itself, colour and all");
    }

    static void trimmedEnd() {
        film("ripple", 2);
        region("Part", 6_000, 9_000);
        region("Gone", 8_000, 10_000);
        region("Over", 6_000, 12_000);
        point("B", 9_500);
        String was = told();
        trim(0, 0, 7_000);
        is("Part 6000-7000 Over 6000-9000 B 7000", "the end of its own clip dragged in");
        undoAndRedo(was, "end dragged in");
        film("ripple", 2);
        region("R", 9_000, 10_000);
        TextOverlayItem t = title(9_000, 10_000);
        trim(0, 3_000, 10_000);
        is("R 6000-7000", "the start of its own clip dragged in: with its footage (STU-startdrag)");
        check(t.getStartMs() == 6_000, "and so does a title there");
    }

    static void gapMode() {
        film("gap", 3);
        region("R", 12_000, 15_000);
        region("Whole", 1_000, 5_000);
        point("B", 13_000);
        String was = told();
        delete(0);
        is(was, "gap mode moves nothing and takes nothing away");
        undoAndRedo(was, "gap mode");
    }

    static void leaveAndMove() {
        for (String mode : new String[]{"ripple", "gap"}) {
            film(mode, 3);
            region("R", 12_000, 15_000);
            region("Whole", 1_000, 5_000);
            point("B", 13_000);
            title(12_000, 15_000);
            String was = told(), moved = "R 2000-5000 B 3000";
            boolean ripple = mode.equals("ripple");
            RippleAnswer.Outcome o = delete(0);
            is(ripple ? moved : was, mode + ": as the button says");
            check(o.layersThatDiffer() == 1, "only the title is counted as a layer, not the marks (got " + o.layersThatDiffer() + ")");
            tap(o);
            is(ripple ? was : moved, ripple ? "Leave them: where they stood, the one whose film went too" : "Move them: with their film");
            undoAndRedo(was, ripple ? "Leave them" : "Move them");
        }
    }

    static void insertAndReorder() {
        film("ripple", 2);
        region("R", 12_000, 15_000);
        region("First", 0, 10_000);
        region("Across", 9_000, 11_000);
        point("B", 13_000);
        String was = told();
        edit(new EditActions.AddClipAction(tl, clip(4_000), 1));
        is("First 0-10000 Across 9000-15000 R 16000-19000 B 17000", "a clip put in before it, at the end of one, and inside one");
        undoAndRedo(was, "insert");

        film("ripple", 3);
        region("R", 12_000, 15_000);
        region("Whole", 10_000, 20_000);
        region("Parted", 5_000, 15_000);
        was = told();
        edit(new EditActions.ReorderClipAction(tl, 1, 0));
        is("Whole 0-10000 R 2000-5000 Parted 15000-25000", "clips in another order: with its clip; one whose ends part goes with its start, as a title");
        undoAndRedo(was, "reorder");
    }

    static void speed() {
        film("ripple", 2);
        region("Over", 4_000, 8_000);
        region("After", 12_000, 15_000);
        point("B", 6_000);
        String was = told();
        edit(new EditActions.SpeedAction(tl, tl.getClip(0), 1f, 2f));
        is("Over 2000-4000 After 7000-10000 B 3000", "twice as fast: on the same moments");
        undoAndRedo(was, "speed");
    }

    static void split() {
        film("ripple", 2);
        region("R", 4_000, 8_000);
        region("After", 12_000, 15_000);
        point("B", 6_000);
        String was = told();
        Map<String, Long> before = tl.beginStructural();
        tl.splitAt(0, 5_000);
        tl.endStructural(before);
        is(was, "a cut between two frames takes nothing away");
        delete(0);
        is("R 0-3000 After 7000-10000 B 1000", "then its first piece deleted");
    }

    /** Clean on the film: the clip becomes its pieces. */
    static void quietGaps() {
        film("ripple", 2);
        region("InGap", 3_200, 4_800);
        region("Over", 2_000, 6_000);
        region("Later", 6_000, 8_000);
        region("After", 12_000, 13_000);
        point("B", 4_000);
        String was = told();
        AudioClip in = FilmGapCut.standIn(tl, 0);
        List<AudioClip> pieces = new ArrayList<>();
        for (long[] k : new long[][]{{0, 3_000}, {5_000, 10_000}}) {
            AudioClip p = new AudioClip(null, 600_000);
            p.setInPointMs(k[0]);
            p.setOutPointMs(k[1]);
            pieces.add(p);
        }
        um.resetBaseline();
        RippleAnswer.Times start = RippleAnswer.capture(tl);
        FilmGapCut cut = new FilmGapCut(tl, 0, in, pieces);
        cut.swapIn();
        RippleAnswer.Outcome o = cut.close(Collections.emptyList(), Collections.emptyList());
        um.recordAction(new EditActions.LambdaAction("Clean", () -> { cut.swapIn(); RippleAnswer.place(tl, o.asDone); },
                () -> { cut.swapOut(); RippleAnswer.place(tl, start); }));
        um.resetBaseline();
        is("Over 2000-4000 Later 4000-6000 After 10000-11000 B 3000", "quiet stretches cut out of the film");
        undoAndRedo(was, "Clean");
        tap(o);
        is(was, "Clean, Leave them");
        undoAndRedo(was, "Clean, Leave them");
    }

    /** Without film the layers go with the sound; over film they stay. */
    static void soundOnly() {
        for (boolean overFilm : new boolean[]{false, true}) {
            film("ripple", overFilm ? 1 : 0);
            region("Later", 6_000, 8_000);
            point("B", 4_000);
            String was = told();
            AudioClip whole = new AudioClip(null, 600_000);
            whole.setInPointMs(0);
            whole.setOutPointMs(10_000);
            List<AudioClip> pieces = new ArrayList<>();
            long at = 0;
            for (long[] k : new long[][]{{0, 3_000}, {5_000, 10_000}}) {
                AudioClip p = new AudioClip(null, 600_000);
                p.setInPointMs(k[0]);
                p.setOutPointMs(k[1]);
                p.setOffsetMs(at);
                at += k[1] - k[0];
                pieces.add(p);
                tl.addAudioClip(p);
            }
            com.fadcam.ui.faditor.model.SoundCutRipple.close(tl, whole, pieces);
            is(overFilm ? was : "Later 4000-6000 B 3000", overFilm ? "a sound's cut over film" : "a sound's cut without film");
        }
    }

    static void overlapping() {
        film("ripple", 3);
        region("One", 11_000, 16_000);
        region("Two", 14_000, 24_000);
        String was = told();
        delete(0);
        is("One 1000-6000 Two 4000-14000", "two that overlap move alike");
        undoAndRedo(was, "overlapping");
        film("ripple", 3);
        region("One", 11_000, 16_000);
        region("Two", 14_000, 24_000);
        delete(1);
        is("Two 10000-14000", "their shared film cut: one goes, one keeps the rest");
        undoAndRedo(was, "overlapping, cut");
    }

    static String at(TextOverlayItem t) { return t.getStartMs() + "-" + t.getEndMs(); }

    static void at(String want, TextOverlayItem t, String name) { check(want.equals(at(t)), name + "  (got " + at(t) + ", want " + want + ")"); }

    /** STU-startdrag: every kind of layer goes with its footage when its clip's own start is dragged, one Undo, one Redo. */
    static void startDragged() {
        film("ripple", 2);
        region("Gone", 500, 1_500);
        region("Part", 1_000, 5_000);
        region("Over", 4_000, 6_000);
        region("Next", 12_000, 13_000);
        point("A", 1_000);
        point("B", 5_000);
        TextOverlayItem over = title(4_000, 6_000), part = title(1_000, 5_000), inCut = title(500, 1_500), next = title(12_000, 13_000);
        over.getKeyframes().getOrCreate(com.fadcam.ui.faditor.keyframe.KeyframeSet.X).keyframes
                .add(new com.fadcam.ui.faditor.keyframe.Keyframe(700, 0.3f));
        TextOverlayItem tied = title(5_000, 5_500);
        tl.attachOverlayToHostUnderStart(tied);
        AudioClip sound = new AudioClip(null, 600_000);
        sound.setInPointMs(0);
        sound.setOutPointMs(3_000);
        sound.setOffsetMs(4_500);
        tl.addAudioClip(sound);
        String was = told();
        RippleAnswer.Outcome o = trim(0, 2_000, 10_000);
        is("Part 0-3000 Over 2000-4000 Next 10000-11000 A 0 B 3000", "a start dragged in: with their footage; what was cut away is on the clip's start");
        at("2000-4000", over, "a title over it");
        at("0-4000", part, "a title that began in the part cut away starts with the clip, as long as it was");
        at("0-1000", inCut, "and so does one that ended there too");
        at("10000-11000", next, "one over the next clip");
        at("3000-3500", tied, "one tied to the clip");
        check(tied.getHostOffsetMs() == 3_000, "tied where it stands");
        check(sound.getOffsetMs() == 2_500, "a sound (got " + sound.getOffsetMs() + ")");
        check(over.getKeyframes().get(com.fadcam.ui.faditor.keyframe.KeyframeSet.X).keyframes.get(0).timeMs == 700, "its keys are counted from its own start");
        undoAndRedo(was, "start dragged in");
        undo();
        at("4000-6000", over, "Undo: the title");
        at("1000-5000", part, "Undo: the one cut into");
        at("500-1500", inCut, "Undo: the one cut away");
        check(sound.getOffsetMs() == 4_500 && tied.getStartMs() == 5_000 && tied.getHostOffsetMs() == 5_000, "Undo: sound and tied title");
        redo();
        tap(o);
        is(was, "Leave them: where they stood");
        at("4000-6000", over, "Leave them: the title too");
        undoAndRedo(was, "start dragged in, Leave them");

        film("gap", 2);
        region("R", 4_000, 6_000);
        over = title(4_000, 6_000);
        was = told();
        o = trim(0, 2_000, 10_000);
        is(was, "gap mode moves nothing");
        at("4000-6000", over, "gap mode: nor a title");
        tap(o);
        is("R 2000-4000", "Move them: with the footage");
        at("2000-4000", over, "Move them: the title too");
    }

    /** Dragged out again all is exactly where it was, without Undo; many small drags are as one; at odd speeds too. */
    static void startDraggedOutAgain() {
        for (float speed : new float[]{1f, 2f, 3f, 0.7f}) {
            film("ripple", 2);
            Clip c = tl.getClip(0);
            c.setOutPointMs(40_000);
            c.setSpeedMultiplier(speed);
            region("Part", 1_001, 5_003);
            region("Over", 4_007, 6_001);
            point("A", 1_003);
            TextOverlayItem over = title(4_001, 6_003), part = title(1_001, 5_001), inCut = title(501, 1_503);
            String was = told(), name = "at " + speed + "x";
            trim(0, 6_001, 40_000);
            long front = Math.round(6_001 / (double) speed);
            check(Math.abs(over.getStartMs() - Math.max(0, 4_001 - front)) <= 1, name + ": on the same footage (got " + at(over) + ")");
            String oneDrag = told() + at(over) + at(part) + at(inCut);
            trim(0, 0, 40_000);
            is(was, name + ": dragged out again, the marks");
            at("4001-6003", over, name + ": dragged out again");
            at("1001-5001", part, name + ": the one cut into");
            at("501-1503", inCut, name + ": the one cut away");
            for (int in = 7; in < 6_001; in += 101) trim(0, in, 40_000);
            trim(0, 6_001, 40_000);
            check(oneDrag.equals(told() + at(over) + at(part) + at(inCut)), name + ": sixty small drags are as one");
            for (int in = 5_990; in > 0; in -= 89) trim(0, in, 40_000);
            trim(0, 0, 40_000);
            is(was, name + ": and back by small drags, the marks");
            at("4001-6003", over, name + ": and back by small drags");
            at("1001-5001", part, name + ": the one cut into, by small drags");
            at("501-1503", inCut, name + ": the one cut away, by small drags");
        }
        // One Undo between, and out again: the place it had is still known.
        film("ripple", 2);
        TextOverlayItem t = title(1_000, 2_000);
        trim(0, 3_000, 10_000);
        trim(0, 0, 10_000);
        undo();
        at("0-1000", t, "one Undo of the drag out");
        trim(0, 0, 10_000);
        at("1000-2000", t, "and out once more");
        // Carried elsewhere by hand meanwhile, it goes from where it is.
        trim(0, 3_000, 10_000);
        t.setTimeRange(2_000, 3_000);
        trim(0, 0, 10_000);
        at("5000-6000", t, "moved by hand in between");
    }

    static void startDraggedElsewhere() {
        film("ripple", 3);
        region("First", 2_000, 4_000);
        region("Second", 14_000, 16_000);
        region("Across", 9_000, 15_000);
        region("Third", 22_000, 24_000);
        TextOverlayItem first = title(2_000, 4_000), second = title(14_000, 16_000), third = title(22_000, 24_000);
        String was = told();
        trim(1, 3_000, 10_000);
        is("First 2000-4000 Across 9000-12000 Second 11000-13000 Third 19000-21000", "the second clip's start: what lies over the first stays");
        at("2000-4000", first, "a title over the first");
        at("11000-13000", second, "over the second");
        at("19000-21000", third, "over the third");
        undoAndRedo(was, "the second clip's start");

        film("ripple", 2);
        tl.addTransition(new com.fadcam.ui.faditor.model.Transition(com.fadcam.ui.faditor.model.Transition.Type.CROSS_DISSOLVE, 1_000, 0));
        long s = tl.getClipStartMs(1);
        first = title(s - 1_000, s);
        second = title(s + 4_000, s + 6_000);
        region("Second", s + 4_000, s + 6_000);
        was = told();
        trim(1, 3_000, 10_000);
        at((s - 1_000) + "-" + s, first, "over a transition: the one before it");
        at((s + 1_000) + "-" + (s + 3_000), second, "over a transition: with the second clip's footage");
        is("Second " + (s + 1_000) + "-" + (s + 3_000), "over a transition: the region");
        undoAndRedo(was, "over a transition");

        // Other film in a clip's place, or the same length from another part of it: no start was dragged.
        film("ripple", 2);
        first = title(4_000, 6_000);
        trim(0, 5_000, 15_000);
        at("4000-6000", first, "another stretch of the same length");
        // Both ends at once: what lies over film that is still there is on it.
        film("ripple", 2);
        first = title(4_000, 6_000);
        region("R", 4_000, 6_000);
        region("End", 8_500, 9_500);
        trim(0, 2_000, 8_000);
        at("2000-4000", first, "both ends dragged");
        is("R 2000-4000", "both ends dragged: the marks");
    }

    /** Cuts that leave a clip beginning later in its file are no drag on top of a cut: everything goes once, with its footage. */
    static void cutsAreNoDrag() {
        // A split, by the finger (two new clips) and as Joybot does it (the first half keeps the clip's name).
        for (boolean keeps : new boolean[]{false, true}) {
            film("ripple", 2);
            region("R", 6_000, 8_000);
            TextOverlayItem early = title(1_000, 2_000), late = title(6_000, 8_000), next = title(12_000, 13_000);
            Map<String, Long> before = tl.beginStructural();
            if (keeps) {
                Clip whole = tl.getClip(0), left = new Clip(whole, whole.getId()), right = new Clip(whole);
                left.setOutPointMs(5_000);
                right.setInPointMs(5_000);
                tl.removeClip(0);
                tl.addClip(0, right);
                tl.addClip(0, left);
            } else tl.splitAt(0, 5_000);
            tl.endStructural(before);
            String name = keeps ? "a split that keeps the name" : "a split";
            is("R 6000-8000", name + ": the region");
            check("1000-2000 6000-8000 12000-13000".equals(at(early) + " " + at(late) + " " + at(next)), name + ": the titles stay");
        }
        // Silence, or a stretch, cut from the very beginning: pieces with names of their own, moved by the cut's own map.
        film("ripple", 2);
        region("R", 4_000, 6_000);
        region("After", 12_000, 13_000);
        TextOverlayItem over = title(4_000, 6_000), next = title(12_000, 13_000);
        AudioClip in = FilmGapCut.standIn(tl, 0), p = new AudioClip(null, 600_000);
        p.setInPointMs(2_000);
        p.setOutPointMs(10_000);
        FilmGapCut cut = new FilmGapCut(tl, 0, in, Collections.singletonList(p));
        cut.swapIn();
        cut.close(Collections.emptyList(), Collections.emptyList());
        is("R 2000-4000 After 10000-11000", "silence at the beginning: the marks go once");
        check("2000-4000 10000-11000".equals(at(over) + " " + at(next)), "silence at the beginning: the titles go once (got " + at(over) + " " + at(next) + ")");
        // Joybot's cut of the first seconds keeps the clip's name: to the film it is the start dragged in, and no other rule moves it too.
        film("ripple", 2);
        region("R", 4_000, 6_000);
        region("After", 12_000, 13_000);
        over = title(4_000, 6_000);
        next = title(12_000, 13_000);
        Map<String, Long> before = tl.beginStructural();
        Clip whole = tl.getClip(0), rest = new Clip(whole, whole.getId());
        rest.setInPointMs(2_000);
        tl.removeClip(0);
        tl.addClip(0, rest);
        tl.endStructural(before);
        is("R 2000-4000 After 10000-11000", "Joybot's cut at the beginning: the marks go once");
        check("2000-4000 10000-11000".equals(at(over) + " " + at(next)), "Joybot's cut at the beginning: the titles go once (got " + at(over) + " " + at(next) + ")");
    }

    /** What was remembered for a start must not speak for what stands there now. */
    static void rememberedAndUndone() {
        film("ripple", 2);
        TextOverlayItem t = title(1_000, 2_000);
        trim(0, 3_000, 10_000);
        undo();
        at("1000-2000", t, "the drag undone");
        trim(0, 500, 10_000);
        at("500-1500", t, "then a shorter drag");
        trim(0, 0, 10_000);
        at("1000-2000", t, "and out");
        // Undone, set by hand to begin just where the same drag will begin: nothing of it is cut away this time.
        trim(0, 3_000, 10_000);
        undo();
        t.setTimeRange(3_000, 4_000);
        trim(0, 3_000, 10_000);
        at("0-1000", t, "set to the new start by hand, then dragged in");
        trim(0, 0, 10_000);
        at("3000-4000", t, "and out: where the hand put it, not where it once was");
        // The only mark of a film, gone with the drag, is back too.
        film("ripple", 2);
        region("Only", 500, 1_500);
        trim(0, 3_000, 10_000);
        is("", "the only region goes");
        trim(0, 0, 10_000);
        is("Only 500-1500", "and is back when the start is dragged out");
        // A region that went with the same drag before, was brought back by Undo, stayed this time and was then deleted stays deleted.
        film("ripple", 2);
        MarkerWorkspace.Region r = region("R", 500, 1_500);
        trim(0, 3_000, 10_000);
        is("", "the region goes");
        undo();
        is("R 500-1500", "Undo brings it");
        r = marks.regions.get(0);
        r.inMs = 4_000;
        r.outMs = 5_000;
        trim(0, 3_000, 10_000);
        is("R 1000-2000", "carried elsewhere it stays");
        marks.regions.clear();
        trim(0, 0, 10_000);
        is("", "deleted by hand it does not come back");
        // Known limit: put back by hand exactly on the clip's start, it cannot be told from one that never left it.
        film("ripple", 2);
        t = title(1_000, 2_000);
        trim(0, 3_000, 10_000);
        t.setTimeRange(4_000, 5_000);
        t.setTimeRange(0, 1_000);
        trim(0, 0, 10_000);
        at("1000-2000", t, "known limit: away and back on the start by hand, it goes to the place it was cut from");
    }

    /** No marks handed over (a project without its file, Joybot's copy): every pass runs as before. */
    static void oldProjects() {
        film("ripple", 2);
        tl.marks().set(null);
        TextOverlayItem t = title(12_000, 15_000);
        RippleAnswer.Outcome o = delete(0);
        check(t.getStartMs() == 2_000, "without marks the layers move as ever");
        tap(o);
        undo();
        check(t.getStartMs() == 12_000 && tl.marks().state() == null, "and come back");
    }

    /** A clip lifted onto a lane keeps its time there: what lay over it stays on its picture, what lay after it closes up. */
    static void lifted() {
        film("ripple", 3);
        region("Over", 12_000, 15_000);
        region("After", 22_000, 25_000);
        String was = told();
        um.resetBaseline();
        Map<String, Long> before = tl.beginStructural();
        Clip up = tl.demoteToLayer(1, "lane");
        tl.endStructural(before);
        long at = up.getOverlayStartMs();
        is("Over " + (at + 2_000) + "-" + (at + 5_000) + " After 12000-15000", "a clip lifted to a lane");
        um.recordAction(new EditActions.LambdaAction("lift", () -> tl.demoteToLayer(1, "lane"), () -> tl.promoteToMaster(up, 1)));
        um.resetBaseline();
        undoAndRedo(was, "lifted");
    }

    /** Another film put where one was: a mark there has nowhere better to be, and no region goes. */
    static void otherFilmInItsPlace() {
        film("ripple", 2);
        region("R", 2_000, 5_000);
        region("After", 12_000, 15_000);
        Map<String, Long> before = tl.beginStructural();
        tl.removeClip(0);
        Clip far = new Clip(null, 600_000);
        far.setInPointMs(100_000);
        far.setOutPointMs(108_000);
        tl.addClip(0, far);
        tl.endStructural(before);
        is("R 2000-5000 After 10000-13000", "another film in its place");
    }

    /** What the editor asks before it saves: did a mark move, and which regions are to be told about. */
    static void told_once() {
        film("ripple", 3);
        region("Intro", 1_000, 5_000);
        region("Region 1", 2_000, 6_000);
        region("R", 12_000, 15_000);
        tl.marks().set(marks);
        check(!tl.marks().changed(), "nothing to save before an edit");
        RippleAnswer.Outcome o = delete(0);
        check(tl.marks().changed(), "after it there is");
        check(tl.marks().noteGone(), "and somebody to tell");
        tl.marks().set(marks);
        check(tl.marks().takeGone().equals(java.util.Arrays.asList("Intro", "Region 1")), "every region by its name");
        check(tl.marks().takeGone().isEmpty(), "once");
        check(o.asDone.goneRegions().equals(java.util.Arrays.asList("Intro", "Region 1")) && o.other.goneRegions().isEmpty(),
                "the ripple line has them for the answer that takes them, and none for Leave them");
        undo();
        tl.marks().quietly();
        check(tl.marks().changed(), "Undo is saved");
        check(!tl.marks().noteGone(), "and told to nobody");
        tl.marks().set(marks);
        redo();
        tl.marks().quietly();
        check(!tl.marks().noteGone() && tl.marks().takeGone().isEmpty(), "nor is Redo");
        tl.marks().set(marks);
        undo();
        tl.marks().quietly();
        tl.marks().set(marks);
        delete(0);
        check(tl.marks().noteGone(), "the next cut is told again");
        undo();
        check(tl.marks().takeGone().isEmpty(), "taken back before it was said: nothing to say");
    }
}
