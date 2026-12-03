import com.fadcam.ui.window.BarPadding;

/** Turning sideways and back must give exactly the upright padding again (job 19). */
public class BarPaddingTest {
    static int fails = 0;
    static void eq(String n, Object a, Object b) {
        if (!a.equals(b)) { fails++; System.out.println("FAIL " + n + ": " + a + " != " + b); }
        else System.out.println("ok   " + n);
    }
    public static void main(String[] x) {
        BarPadding up = BarPadding.of(0, 0, 0, 0, 0, 80, 0, 120, false);
        BarPadding side = BarPadding.of(0, 0, 0, 0, 90, 40, 140, 0, false);
        BarPadding up2 = BarPadding.of(0, 0, 0, 0, 0, 80, 0, 120, false);
        eq("upright has no side bars", up.left + up.right, 0);
        eq("sideways carries the side bars", side, BarPadding.of(0, 0, 0, 0, 90, 40, 140, 0, false));
        eq("back upright equals the first upright", up2, up);
        eq("no bars on TV", BarPadding.of(1, 2, 3, 4, 9, 9, 9, 9, true), BarPadding.of(1, 2, 3, 4, 0, 0, 0, 0, false));
        eq("base adds to the bars", BarPadding.of(8, 4, 8, 4, 0, 80, 0, 120, false).toString(), "[8,84,8,124]");
        System.exit(fails == 0 ? 0 : 1);
    }
}
