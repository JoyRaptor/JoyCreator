import com.fadcam.ui.faditor.layers.BatchTrim;
import com.fadcam.ui.faditor.layers.BatchTrim.Edge;
import com.fadcam.ui.faditor.layers.BatchTrim.Change;
import java.util.List;

/** Multi-select trim (STU-F4 trim half): cut every selected object at the playhead, pure logic. */
public class BatchTrimTest {
    static int passed = 0, failed = 0;
    static void check(String n, boolean ok) {
        if (ok) passed++; else { failed++; System.out.println("FAIL " + n); }
    }
    public static void main(String[] a) {
        final long OPEN = Long.MAX_VALUE;
        long[] st = {0, 2000, 5000, 1000, 0};
        long[] en = {4000, 6000, 8000, OPEN, 3000};
        List<Change> s = BatchTrim.plan(st, en, 3000, Edge.START);
        check("one change per object", s.size() == 5);
        check("start cut moves a spanning object's start", s.get(0).afterStart == 3000 && s.get(0).afterEnd == 4000);
        check("start cut moves another spanning object", s.get(1).afterStart == 3000 && s.get(1).afterEnd == 6000);
        check("object after the playhead is left", !s.get(2).changed());
        check("open-ended object keeps its open end", s.get(3).afterStart == 3000 && s.get(3).afterEnd == OPEN);
        check("object ending exactly at the playhead is left", !s.get(4).changed());
        check("before values recorded", s.get(0).beforeStart == 0 && s.get(0).beforeEnd == 4000);

        List<Change> e = BatchTrim.plan(st, en, 3000, Edge.END);
        check("end cut shortens a spanning object", e.get(0).afterStart == 0 && e.get(0).afterEnd == 3000);
        check("end cut closes an open-ended object", e.get(3).afterStart == 1000 && e.get(3).afterEnd == 3000);
        check("end cut leaves objects wholly after", !e.get(2).changed());
        check("end cut leaves object starting at the playhead", !BatchTrim.plan(new long[]{3000}, new long[]{5000}, 3000, Edge.END).get(0).changed());
        check("minimum length kept", BatchTrim.plan(new long[]{0}, new long[]{3000}, 2950, Edge.START).get(0).afterStart == 2900);
        check("end cut keeps minimum length", BatchTrim.plan(new long[]{2950}, new long[]{4000}, 3000, Edge.END).get(0).afterEnd == 3050);
        // An object already shorter than the minimum is never stretched past its own edges.
        BatchTrim.Change tinyS = BatchTrim.plan(new long[]{1000}, new long[]{1050}, 1020, Edge.START).get(0);
        check("start cut never moves a short object's start earlier", tinyS.afterStart >= 1000 && tinyS.afterEnd == 1050);
        BatchTrim.Change tinyE = BatchTrim.plan(new long[]{1000}, new long[]{1050}, 1020, Edge.END).get(0);
        check("end cut never moves a short object's end later", tinyE.afterEnd <= 1050 && tinyE.afterStart == 1000);
        check("anyChanged", BatchTrim.anyChanged(s) && !BatchTrim.anyChanged(
                BatchTrim.plan(new long[]{5000}, new long[]{6000}, 1000, Edge.END)));
        System.out.println(passed + " passed, " + failed + " failed");
        if (failed > 0) System.exit(1);
    }
}
