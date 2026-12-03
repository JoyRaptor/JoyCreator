import com.fadcam.ui.faditor.layers.BatchTrim;
import com.fadcam.ui.faditor.layers.BatchTrim.Edge;
import com.fadcam.ui.faditor.layers.BatchTrim.Change;
import java.util.List;

/** Multi-select trim (STU-F4 trim half): cut every selected object's start or end at the playhead, pure logic. */
public class BatchTrimTest {
    static int passed = 0, failed = 0;
    static void check(String n, boolean ok) {
        if (ok) passed++; else { failed++; System.out.println("FAIL " + n); }
    }
    public static void main(String[] a) {
        long[] s = {0, 2000, 5000, 1000};
        long[] e = {4000, 6000, 8000, 1050};
        List<Change> c = BatchTrim.plan(s, e, Edge.END, 3000);
        check("one change per object", c.size() == 4);
        check("end cut at playhead", c.get(0).afterEnd == 3000 && c.get(0).afterStart == 0 && c.get(0).changed());
        check("end cut inside second", c.get(1).afterEnd == 3000 && c.get(1).afterStart == 2000);
        check("object starting after playhead untouched", !c.get(2).changed());
        check("object that already ends before untouched", !BatchTrim.plan(s, e, Edge.END, 9000).get(0).changed());

        List<Change> st = BatchTrim.plan(s, e, Edge.START, 3000);
        check("start cut at playhead", st.get(0).afterStart == 3000 && st.get(0).afterEnd == 4000);
        check("start: object starting after playhead untouched", !st.get(2).changed());
        check("start: object starting at/before? second starts before playhead", !st.get(1).changed() || st.get(1).afterStart == 3000);
        check("start: second (2000..6000) becomes 3000..6000", st.get(1).afterStart == 3000 && st.get(1).afterEnd == 6000);

        check("playhead at the very start is a no-op", !BatchTrim.plan(s, e, Edge.START, 0).get(0).changed());
        check("never leaves less than the minimum", !BatchTrim.plan(s, e, Edge.END, 1010).get(3).changed());
        check("minimum respected from start side", !BatchTrim.plan(s, e, Edge.START, 1030).get(3).changed());
        check("before values recorded", st.get(0).beforeStart == 0 && st.get(0).beforeEnd == 4000);
        check("source shift equals start move", st.get(0).startDelta() == 3000 && c.get(0).startDelta() == 0);
        check("anyChanged true", BatchTrim.anyChanged(c));
        check("anyChanged false", !BatchTrim.anyChanged(BatchTrim.plan(s, e, Edge.END, 9000)));
        System.out.println(passed + " passed, " + failed + " failed");
        if (failed > 0) System.exit(1);
    }
}
