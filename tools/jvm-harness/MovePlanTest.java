import com.fadcam.ui.faditor.model.ItemOps;
import com.fadcam.ui.faditor.model.LaneRules;
import com.fadcam.ui.faditor.model.MovePlan;
import com.fadcam.ui.faditor.model.MovePlan.Edge;
import com.fadcam.ui.faditor.model.MovePlan.Outcome;

/**
 * STU-8v: the merged Move tab's rules (owner's picks 12-18, tasks/design/STU-8v_move_tab_build_spec.md).
 * Lane hop and insert, the free room on a lane, the flags (stretch for things with no fixed length, slide for
 * video and sound), Full length (gap fill, footage fill, the second tap), line up (target / each other), nearest.
 *
 *   bash tools/jvm-harness/run-moveplan.sh
 */
public class MovePlanTest {
    static int pass = 0, fail = 0;

    static void check(String name, boolean ok) {
        if (ok) { pass++; System.out.println("ok   " + name); }
        else { fail++; System.out.println("FAIL " + name); }
    }

    // ── controls: what the drawer did before STU-8v ─────────────────────────────────────────────

    /** The old Lanes tab's "Up a lane": one step, refused when that lane is taken (canStepLane). */
    static int oldStepRow(int row, boolean[] free, boolean up) {
        int t = LaneRules.neighbourRow(row, free.length, up);
        return t >= 0 && free[t] ? t : -1;
    }

    /** The old Start here (setOverlayRangeEdgeAtMs): the front goes to the playhead, neighbours not looked at. */
    static long oldStartHere(long target) { return target; }

    /** The old flags on a video or sound clip were trims: the end stayed, the length changed. */
    static long oldClipStartHereLength(long start, long end, long target) { return end - target; }

    public static void main(String[] args) {
        // ── LANE: hop ──
        boolean T = true, F = false;
        boolean[] lanes = {T, F, T, T};            // row 2 is the object's own lane (its flag is not read)
        check("Up hops over a taken lane to the nearest free one above", MovePlan.hopRow(2, lanes, true) == 0);
        check("CONTROL: the old Up a lane refused the same press (lane 1 taken)", oldStepRow(2, lanes, true) == -1);
        check("Up into a free lane right above is a plain step", MovePlan.hopRow(2, new boolean[] {F, T, T, T}, true) == 1);
        check("Up with every lane above taken makes a new lane on top",
                MovePlan.hopRow(2, new boolean[] {F, F, T, T}, true) == MovePlan.NEW_LANE);
        check("Down hops under a taken lane", MovePlan.hopRow(1, new boolean[] {T, T, F, T}, false) == 3);
        check("Down with every lane below taken makes a new lane at the bottom",
                MovePlan.hopRow(1, new boolean[] {T, T, F, F}, false) == MovePlan.NEW_LANE);
        check("an object on no lane has no hop", MovePlan.hopRow(-1, lanes, true) == MovePlan.NO_LANE);
        check("Up is not offered on the top lane, Down not on the bottom one",
                !MovePlan.offersStep(0, 4, true) && !MovePlan.offersStep(3, 4, false)
                        && MovePlan.offersStep(1, 4, true) && MovePlan.offersStep(1, 4, false));
        check("a single lane offers neither", !MovePlan.offersStep(0, 1, true) && !MovePlan.offersStep(0, 1, false));

        // ── LANE: insert directly above / below ──
        check("New lane above goes in at the object's own row (between it and the one above)", MovePlan.insertAt(2, true) == 2);
        check("New lane below goes in one row further down", MovePlan.insertAt(2, false) == 3);

        // ── a moved object whose new time is taken on its lane ──
        check("a free spot on its own lane: it stays", MovePlan.landingRow(2, new boolean[] {F, F, T}) == 2);
        check("a taken spot: it hops in front to the nearest free lane above",
                MovePlan.landingRow(2, new boolean[] {T, F, F}) == 0);
        check("a taken spot and nothing free above: a new top lane",
                MovePlan.landingRow(2, new boolean[] {F, F, F, T}) == MovePlan.NEW_LANE);
        check("on the top lane and taken: a new top lane", MovePlan.landingRow(0, new boolean[] {F, T}) == MovePlan.NEW_LANE);

        // ── ROOM on the object's own lane ──
        long[] os = {0, 10000, 30000};
        long[] oe = {3000, 12000, 31000};
        long[] r = MovePlan.room(5000, 8000, os, oe, 20000);
        check("room runs from the neighbour before to the neighbour after", r[0] == 3000 && r[1] == 10000);
        r = MovePlan.room(5000, 8000, new long[0], new long[0], 20000);
        check("an empty lane: room is the whole film", r[0] == 0 && r[1] == 20000);
        r = MovePlan.room(5000, 8000, new long[] {2000}, new long[] {5000}, 20000);
        check("a neighbour touching the front leaves no room in front", r[0] == 5000 && r[1] == 20000);
        r = MovePlan.room(25000, 26000, new long[0], new long[0], 20000);
        check("past the film's end the room never pushes an edge inward", r[0] == 0 && r[1] == 26000);

        // ── TIME: stretch (no fixed length) ──
        long min = 500;
        MovePlan.Span s = MovePlan.stretchStart(5000, 8000, 4000, 3000, min);
        check("Start here before the front stretches it back to the playhead", s.start == 4000 && s.end == 8000
                && s.outcome == Outcome.GREW && s.changes());
        s = MovePlan.stretchStart(5000, 8000, 2000, 3000, min);
        check("the front stops at the neighbour on its lane", s.start == 3000 && s.end == 8000
                && s.outcome == Outcome.STOPPED && s.stopMs == 3000);
        check("CONTROL: the old Start here went into the neighbour", oldStartHere(2000) < 3000);
        s = MovePlan.stretchStart(5000, 8000, 6000, 3000, min);
        check("Start here inside pulls the front in", s.start == 6000 && s.end == 8000 && s.outcome == Outcome.PULLED);
        s = MovePlan.stretchStart(5000, 8000, 7600, 3000, min);
        check("Start here within the shortest length of the end is refused", s.outcome == Outcome.REFUSED_PAST_END
                && s.start == 5000 && s.end == 8000 && !s.changes());
        s = MovePlan.stretchStart(5000, 8000, 9000, 3000, min);
        check("Start here past the end is refused", s.outcome == Outcome.REFUSED_PAST_END && !s.changes());
        s = MovePlan.stretchStart(5000, 8000, 5000, 3000, min);
        check("Start here already at the front changes nothing", s.outcome == Outcome.UNCHANGED && !s.changes());
        s = MovePlan.stretchStart(3000, 8000, 1000, 3000, min);
        check("already against the neighbour: stopped, nothing changes", s.outcome == Outcome.STOPPED && !s.changes());
        s = MovePlan.stretchEnd(5000, 8000, 9000, 10000, min);
        check("End here past the end stretches it out", s.start == 5000 && s.end == 9000 && s.outcome == Outcome.GREW);
        s = MovePlan.stretchEnd(5000, 8000, 11000, 10000, min);
        check("the end stops at the neighbour", s.end == 10000 && s.outcome == Outcome.STOPPED && s.stopMs == 10000);
        s = MovePlan.stretchEnd(5000, 8000, 7000, 10000, min);
        check("End here inside pulls the end in", s.end == 7000 && s.outcome == Outcome.PULLED);
        s = MovePlan.stretchEnd(5000, 8000, 5200, 10000, min);
        check("End here before the start (or within the shortest length) is refused",
                s.outcome == Outcome.REFUSED_BEFORE_START && s.end == 8000 && !s.changes());

        // ── TIME: which objects slide ──
        check("a video clip and a sound clip have a fixed length (they slide)",
                MovePlan.hasFixedLength("clip", false) && MovePlan.hasFixedLength("audioClip", false));
        check("a still picture clip, text, sticker, sprite, visualizer, adjustment layer stretch",
                !MovePlan.hasFixedLength("clip", true) && !MovePlan.hasFixedLength("textOverlay", false)
                        && !MovePlan.hasFixedLength("sprite", false) && !MovePlan.hasFixedLength("waveform", false)
                        && !MovePlan.hasFixedLength("adjustment", false));

        // ── TIME: slide (video and sound) ──
        check("Start here slides a clip so it starts at the playhead", MovePlan.slideStart(3000, 10000, false) == 10000);
        check("End here slides it so it ends at the playhead", MovePlan.slideStart(3000, 10000, true) == 7000);
        check("a slide never starts before the film", MovePlan.slideStart(3000, 1000, true) == 0);
        check("CONTROL: the old clip flags trimmed (the length changed); a slide keeps it",
                oldClipStartHereLength(5000, 8000, 6000) != 3000
                        && 3000 == (MovePlan.slideStart(3000, 6000, false) + 3000) - MovePlan.slideStart(3000, 6000, false));

        // ── TIME: Full length, no fixed length ──
        s = MovePlan.fill(5000, 8000, 3000, 10000, 20000);
        check("Full length fills the gap between its neighbours", s.start == 3000 && s.end == 10000
                && s.outcome == Outcome.FILLED && !s.needsFreeLane());
        s = MovePlan.fill(3000, 8000, 3000, 10000, 20000);
        check("a blocked front: the end side still grows", s.start == 3000 && s.end == 10000 && s.outcome == Outcome.FILLED);
        s = MovePlan.fill(5000, 8000, 0, 20000, 20000);
        check("an empty lane: Full length is the whole film", s.start == 0 && s.end == 20000 && s.outcome == Outcome.WHOLE_FILM);
        s = MovePlan.fill(3000, 10000, 3000, 10000, 20000);
        check("the second tap: whole film in a free lane", s.start == 0 && s.end == 20000
                && s.outcome == Outcome.WHOLE_IN_FREE_LANE && s.needsFreeLane());
        s = MovePlan.fill(0, 20000, 0, 20000, 20000);
        check("already the whole film: nothing to do", s.outcome == Outcome.ALREADY_WHOLE && !s.changes());

        // ── TIME: Full length, video and sound (bounded by the footage) ──
        ItemOps.Window w = new ItemOps.Window(5000, 2000, 5000, 1f, 10000, false);
        MovePlan.Footage f = MovePlan.fillFootage(w, 0, 20000, min);
        check("all its footage: the trims are undone both ways", f.window.startMs == 3000 && f.window.inMs == 0
                && f.window.outMs == 10000 && f.window.endMs() == 13000 && f.outcome == Outcome.FOOTAGE);
        f = MovePlan.fillFootage(w, 4000, 20000, min);
        check("a neighbour stops the front; the end still grows to the footage's end", f.window.startMs == 4000
                && f.window.inMs == 1000 && f.window.endMs() == 13000 && f.outcome == Outcome.FOOTAGE_STOPPED);
        f = MovePlan.fillFootage(w, 0, 9000, min);
        check("a neighbour stops the end", f.window.startMs == 3000 && f.window.endMs() == 9000
                && f.outcome == Outcome.FOOTAGE_STOPPED);
        f = MovePlan.fillFootage(new ItemOps.Window(1000, 0, 10000, 1f, 10000, false), 0, 20000, min);
        check("already all its footage: nothing to do", f.outcome == Outcome.ALREADY_ALL_FOOTAGE && !f.needsFreeLane());
        f = MovePlan.fillFootage(new ItemOps.Window(3000, 2000, 5000, 1f, 10000, false), 3000, 6000, min);
        check("the second tap on a boxed-in clip: all its footage in a free lane, still in step with the film",
                f.outcome == Outcome.ALL_FOOTAGE_IN_FREE_LANE && f.needsFreeLane()
                        && f.window.startMs == 1000 && f.window.inMs == 0 && f.window.outMs == 10000);
        f = MovePlan.fillFootage(new ItemOps.Window(1000, 4000, 5000, 1f, 10000, false), 1000, 2000, min);
        check("the second tap near the film's start: it starts at 0", f.window.startMs == 0 && f.window.inMs == 0);
        f = MovePlan.fillFootage(new ItemOps.Window(5000, 2000, 6000, 2f, 10000, false), 0, 20000, min);
        check("speed counts: a 2x clip's footage is half as long on the timeline", f.window.startMs == 4000
                && f.window.inMs == 0 && f.window.endMs() == 9000);

        // ── LINE UP: with a target ──
        check("Start lines its start up with the target's", MovePlan.alignStart(2000, 10000, 14000, Edge.START) == 10000);
        check("End lines its end up with the target's", MovePlan.alignStart(2000, 10000, 14000, Edge.END) == 12000);
        check("Centre centres it on the target", MovePlan.alignStart(2000, 10000, 14000, Edge.CENTRE) == 11000);
        check("a line-up never starts before the film", MovePlan.alignStart(5000, 1000, 2000, Edge.END) == 0);

        // ── LINE UP: several selected line up with each other, the first stays ──
        long[] st = {10000, 3000, 20000};
        long[] ln = {4000, 2000, 1000};
        long[] a = MovePlan.alignEachOther(st, ln, Edge.START);
        check("starts: all start with the first", a[0] == 10000 && a[1] == 10000 && a[2] == 10000);
        a = MovePlan.alignEachOther(st, ln, Edge.END);
        check("ends: all end with the first", a[0] == 10000 && a[1] == 12000 && a[2] == 13000);
        a = MovePlan.alignEachOther(st, ln, Edge.CENTRE);
        check("centres: all centred on the first", a[0] == 10000 && a[1] == 11000 && a[2] == 11500);
        check("the caller's starts are not changed", st[1] == 3000);

        // ── NEAREST target, tap to cycle ──
        long[] ns = {0, 12000, 9000, 20000};
        long[] ne = {2000, 14000, 11000, 22000};
        int[] order = MovePlan.nearestOrder(10000, 12000, ns, ne);
        check("nearest by distance between centres", order.length == 4 && order[0] == 2 && order[1] == 1
                && order[2] == 0 && order[3] == 3);
        int[] tie = MovePlan.nearestOrder(10000, 12000, new long[] {8000, 12000}, new long[] {10000, 14000});
        check("a tie keeps the timeline's order", tie[0] == 0 && tie[1] == 1);
        check("a tap moves to the next nearest", MovePlan.nextInOrder(order, 2) == 1 && MovePlan.nextInOrder(order, 1) == 0);
        check("after the farthest it comes back to the nearest", MovePlan.nextInOrder(order, 3) == 2);
        check("a target that is gone starts again on the nearest", MovePlan.nextInOrder(order, 99) == 2);
        check("nothing else on the timeline: no target", MovePlan.nextInOrder(new int[0], 0) == -1);

        System.out.println();
        System.out.println("MovePlanTest: " + pass + " passed, " + fail + " failed");
        if (fail > 0) System.exit(1);
    }
}
