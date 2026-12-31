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
        is("R 9000-10000", "the start of its own clip dragged in: as a title there today (STU-startdrag)");
        check(t.getStartMs() == 9_000, "which stays too");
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
