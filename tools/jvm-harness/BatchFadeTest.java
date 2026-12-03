import com.fadcam.ui.faditor.layers.BatchFade;
import com.fadcam.ui.faditor.layers.BatchFade.Side;
import com.fadcam.ui.faditor.layers.BatchFade.Change;
import java.util.List;

/** Multi-select fade (STU-F4): one fade length for every selected object, pure logic. */
public class BatchFadeTest {
    static int passed = 0, failed = 0;
    static void check(String n, boolean ok) {
        if (ok) passed++; else { failed++; System.out.println("FAIL " + n); }
    }
    public static void main(String[] a) {
        long[] dur = {4000, 1000, 0};
        long[] in = {0, 100, 0}, out = {0, 900, 0};
        List<Change> c = BatchFade.plan(dur, in, out, Side.BOTH, 1000);
        check("one change per object", c.size() == 3);
        check("long object gets 1000/1000", c.get(0).afterIn == 1000 && c.get(0).afterOut == 1000);
        check("short object clamps to half", c.get(1).afterIn == 500 && c.get(1).afterOut == 500);
        check("zero-length object untouched", !c.get(2).changed() && c.get(2).afterIn == 0);
        check("before values recorded", c.get(1).beforeIn == 100 && c.get(1).beforeOut == 900);

        List<Change> i = BatchFade.plan(dur, in, out, Side.IN, 500);
        check("in only keeps out", i.get(0).afterIn == 500 && i.get(0).afterOut == 0);
        check("in only: short keeps out within room", i.get(1).afterIn == 500 && i.get(1).afterOut == 500);
        List<Change> o = BatchFade.plan(dur, in, out, Side.OUT, 250);
        check("out only keeps in", o.get(1).afterIn == 100 && o.get(1).afterOut == 250);

        List<Change> z = BatchFade.plan(dur, in, out, Side.BOTH, 0);
        check("zero clears both", z.get(1).afterIn == 0 && z.get(1).afterOut == 0 && z.get(1).changed());
        check("nothing to change reports unchanged", !BatchFade.plan(new long[]{4000}, new long[]{500},
                new long[]{500}, Side.BOTH, 500).get(0).changed());
        check("negative request treated as zero", BatchFade.plan(dur, in, out, Side.BOTH, -5).get(0).afterIn == 0);
        check("anyChanged", BatchFade.anyChanged(c) && !BatchFade.anyChanged(
                BatchFade.plan(new long[]{4000}, new long[]{500}, new long[]{500}, Side.BOTH, 500)));
        System.out.println(passed + " passed, " + failed + " failed");
        if (failed > 0) System.exit(1);
    }
}
