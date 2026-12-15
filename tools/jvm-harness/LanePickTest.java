import com.fadcam.ui.faditor.model.LanePick;
import com.fadcam.ui.faditor.model.LaneRules;

/**
 * STU-8t: which lane a new object goes into.
 *
 *   bash tools/jvm-harness/run-lanepick.sh
 */
public class LanePickTest {
    static int pass = 0, fail = 0;

    static void check(String name, boolean ok) {
        if (ok) { pass++; System.out.println("ok   " + name); }
        else { fail++; System.out.println("FAIL " + name); }
    }

    /** What every add path did until 12-15: the top-most free lane, whatever he had touched. The control. */
    static int oldPick(long s, long e, long[][] ls, long[][] le) {
        for (int i = 0; i < ls.length; i++) if (LaneRules.canOccupy(s, e, ls[i], le[i])) return i;
        return -1;
    }

    static long[] a(long... v) { return v; }

    public static void main(String[] args) {
        // three lanes, 0 = top. lane 0 busy 0..4000, lane 1 free, lane 2 busy 2000..9000
        long[][] ls = { a(0), a(), a(2000) };
        long[][] le = { a(4000), a(), a(9000) };

        // he last touched lane 2, and a new object at 9000..12000 fits there
        check("fits in the last-touched lane, so it goes there", LanePick.pick(2, 9000, 12000, ls, le) == 2);
        check("OLD paths ignored the touched lane (control: this is the bug)",
                oldPick(9000, 12000, ls, le) == 0 && LanePick.pick(2, 9000, 12000, ls, le) != oldPick(9000, 12000, ls, le));

        // it does not fit in lane 2 (4000..6000 is busy there) so the nearest free lane above: lane 1
        check("does not fit, so the nearest free lane above", LanePick.pick(2, 4000, 6000, ls, le) == 1);
        // lane 1 busy too: skip to lane 0 if free
        long[][] ls2 = { a(), a(3000), a(2000) };
        long[][] le2 = { a(), a(8000), a(9000) };
        check("the nearest above is busy, so the next one up", LanePick.pick(2, 4000, 6000, ls2, le2) == 0);

        // nothing free anywhere above: a new lane on top (a free lane BELOW the touched one is not used)
        long[][] ls3 = { a(0), a(0), a() };
        long[][] le3 = { a(9000), a(9000), a() };
        check("nothing above is free, so a new lane on top",
                LanePick.pick(1, 1000, 2000, ls3, le3) == LanePick.NONE);
        check("a free lane below the touched one is not taken", LanePick.pick(1, 1000, 2000, ls3, le3) != 2);
        check("every lane busy: new lane on top", LanePick.pick(0, 1000, 2000,
                new long[][] { a(0) }, new long[][] { a(5000) }) == LanePick.NONE);

        // no last-touched lane: the lanes are tried from the top, as before
        check("no last-touched lane: top-most free lane, as before",
                LanePick.pick(LanePick.NONE, 9000, 12000, ls, le) == oldPick(9000, 12000, ls, le));
        check("no last-touched lane, none free: new lane",
                LanePick.pick(LanePick.NONE, 1000, 2000,
                        new long[][] { a(0), a(0) }, new long[][] { a(9000), a(9000) }) == LanePick.NONE);
        check("a last-touched lane that is out of range counts as none",
                LanePick.pick(7, 9000, 12000, ls, le) == 0 && LanePick.pick(-5, 9000, 12000, ls, le) == 0);

        // zero lanes
        check("zero lanes: a new lane", LanePick.pick(LanePick.NONE, 0, 1000, new long[0][], new long[0][]) == LanePick.NONE);
        check("zero lanes, with a stale last-touched: a new lane", LanePick.pick(0, 0, 1000, new long[0][], new long[0][]) == LanePick.NONE);

        // touching end to start is not overlapping
        long[][] lt = { a(0, 8000), a() };
        long[][] le4 = { a(3000, 12000), a() };
        check("butting end to start on both sides fits (touching is not overlapping)",
                LanePick.pick(0, 3000, 8000, lt, le4) == 0);
        check("one millisecond of overlap does not fit",
                LanePick.pick(0, 2999, 8000, lt, le4) == LanePick.NONE && LanePick.pick(0, 3000, 8001, lt, le4) == LanePick.NONE);

        // objects that run on to the end of the project
        long[][] open = { a(20000), a() };
        long[][] openE = { a(LaneRules.OPEN_END), a() };
        check("before an open-ended object fits", LanePick.pick(0, 1000, 20000, open, openE) == 0);
        check("an open-ended new object after another's start does not fit",
                LanePick.pick(0, 25000, LaneRules.OPEN_END, open, openE) == LanePick.NONE);

        // the result is always a lane the object really fits in (random lanes)
        java.util.Random r = new java.util.Random(1215);
        boolean sound = true, deterministic = true;
        for (int t = 0; t < 5000; t++) {
            int n = r.nextInt(5);
            long[][] s = new long[n][], e = new long[n][];
            for (int i = 0; i < n; i++) {
                int k = r.nextInt(4);
                s[i] = new long[k]; e[i] = new long[k];
                for (int j = 0; j < k; j++) { s[i][j] = r.nextInt(1000); e[i][j] = s[i][j] + 1 + r.nextInt(200); }
            }
            long st = r.nextInt(1000), en = st + 1 + r.nextInt(300);
            int last = n == 0 ? LanePick.NONE : r.nextInt(n + 1) - 1;
            int got = LanePick.pick(last, st, en, s, e);
            if (got != LanePick.pick(last, st, en, s, e)) deterministic = false;
            if (got != LanePick.NONE && !LaneRules.canOccupy(st, en, s[got], e[got])) sound = false;
            if (got != LanePick.NONE && last >= 0 && got > last) sound = false;   // never below the touched lane
        }
        check("every answer is a lane the object fits in, never below the touched one (5000 random cases)", sound);
        check("the same inputs give the same answer", deterministic);

        System.out.println((fail == 0 ? "PASS " : "FAIL ") + pass + "/" + (pass + fail));
        if (fail != 0) System.exit(1);
    }
}
