import com.fadcam.ui.faditor.model.LaneRules;

/**
 * STU-8 C-2: the lane buttons' no-overlap rule.
 *
 *   bash tools/jvm-harness/run-lanerules.sh
 */
public class LaneRulesTest {
    static int pass = 0, fail = 0;

    static void check(String name, boolean ok) {
        if (ok) { pass++; System.out.println("ok   " + name); }
        else { fail++; System.out.println("FAIL " + name); }
    }

    /** What "Up a lane" did until 12-15: no test at all. The control every refusal below is measured against. */
    static boolean oldButtonAllowed(long s, long e, long[] ls, long[] le) { return true; }

    /** The lane nudge's old test: only titles were looked at, so a picture or a clip in the lane did not count. */
    static boolean oldNudgeAllowed(long s, long e, long[] titleStarts, long[] titleEnds) {
        for (int i = 0; i < titleStarts.length; i++) {
            if (titleStarts[i] < e && s < titleEnds[i]) return false;
        }
        return true;
    }

    /** What the chips did until STU-8g: never faint, whatever the lane held. */
    static boolean oldChipFaint(long s, long e, long otherS, long otherE) { return false; }

    public static void main(String[] args) {
        long[] ls = {0, 5000, 12000};
        long[] le = {3000, 9000, 15000};

        check("a free stretch of the lane is allowed", LaneRules.canOccupy(9000, 12000, ls, le));
        check("butting end to start on both sides is allowed", LaneRules.canOccupy(3000, 5000, ls, le));
        check("covering part of an object is refused", !LaneRules.canOccupy(4000, 6000, ls, le));
        check("sitting inside an object is refused", !LaneRules.canOccupy(6000, 7000, ls, le));
        check("swallowing an object whole is refused", !LaneRules.canOccupy(4000, 10000, ls, le));
        check("one millisecond of overlap is refused", !LaneRules.canOccupy(8999, 9500, ls, le));
        check("it names the object in the way", LaneRules.firstBlocker(8999, 9500, ls, le) == 1
                && LaneRules.firstBlocker(9000, 12000, ls, le) == -1);
        check("an empty lane takes anything", LaneRules.canOccupy(0, 60000, new long[0], new long[0]));

        check("OLD button allowed the overlap (control: this is the bug)", oldButtonAllowed(4000, 6000, ls, le)
                && !LaneRules.canOccupy(4000, 6000, ls, le));
        // a picture in the lane, no titles: the old nudge saw an empty lane
        check("OLD nudge did not see a picture or a clip in the lane (control: this is the bug)",
                oldNudgeAllowed(4000, 6000, new long[0], new long[0]) && !LaneRules.canOccupy(4000, 6000, ls, le));

        // objects that run on to the end of the project
        long[] openS = {20000};
        long[] openE = {LaneRules.OPEN_END};
        check("before an open-ended object is allowed", LaneRules.canOccupy(1000, 20000, openS, openE));
        check("after an open-ended object's start is refused", !LaneRules.canOccupy(30000, 31000, openS, openE));
        check("an end at or before the start reads as open-ended (lane convention)",
                !LaneRules.canOccupy(30000, 31000, new long[] {20000}, new long[] {0})
                        && !LaneRules.canOccupy(30000, 31000, new long[] {20000}, new long[] {20000}));
        check("an open-ended mover is blocked by anything later", !LaneRules.canOccupy(1000, LaneRules.OPEN_END, ls, le)
                && LaneRules.canOccupy(15000, LaneRules.OPEN_END, ls, le));

        // the answer never depends on which of the two is called "a"
        java.util.Random r = new java.util.Random(815);
        boolean symmetric = true, matchesTimeline = true;
        for (int i = 0; i < 20000; i++) {
            long as = r.nextInt(1000), ae = as + 1 + r.nextInt(300), bs = r.nextInt(1000), be = bs + 1 + r.nextInt(300);
            boolean o = LaneRules.overlaps(as, ae, bs, be);
            if (o != LaneRules.overlaps(bs, be, as, ae)) symmetric = false;
            if (o != (as < be && bs < ae)) matchesTimeline = false;   // Timeline.rangesOverlap, written out
        }
        check("same answer either way round (20000 random pairs)", symmetric);
        check("the same rule as the timeline's own overlap test (20000 random pairs)", matchesTimeline);

        // STU-8g: the greyed look. The chip is faint exactly when the move would be refused.
        check("top lane has no lane above, bottom none below", LaneRules.neighbourRow(0, 3, true) == -1
                && LaneRules.neighbourRow(2, 3, false) == -1);
        check("a middle lane steps either way", LaneRules.neighbourRow(1, 3, true) == 0
                && LaneRules.neighbourRow(1, 3, false) == 2);
        check("an object on no row has nowhere to step", LaneRules.neighbourRow(-1, 3, true) == -1
                && LaneRules.neighbourRow(3, 3, false) == -1);
        check("a single lane has nowhere to step", LaneRules.neighbourRow(0, 1, true) == -1
                && LaneRules.neighbourRow(0, 1, false) == -1);
        // lane 1 holds [4000,6000) beside lane 0 empty: stepping an object over 4500..5500 from lane 2 up is blocked,
        // down is allowed (edge) only if a lane exists; model it with the same two calls the activity makes.
        boolean upBlocked = LaneRules.neighbourRow(2, 3, true) >= 0
                && !LaneRules.canOccupy(4500, 5500, new long[] {4000}, new long[] {6000});
        boolean upFree = LaneRules.neighbourRow(2, 3, true) >= 0
                && LaneRules.canOccupy(7000, 8000, new long[] {4000}, new long[] {6000});
        check("blocked step reads as faint, free step reads as normal", upBlocked && upFree);
        check("OLD chip was never faint (control: the blocked case disagrees)", oldChipFaint(4500, 5500, 4000, 6000) == false
                && upBlocked);
        check("a freed lane un-greys (the other object moved away)", LaneRules.canOccupy(4500, 5500, new long[0], new long[0]));

        System.out.println((fail == 0 ? "PASS " : "FAIL ") + pass + "/" + (pass + fail));
        if (fail != 0) System.exit(1);
    }
}
