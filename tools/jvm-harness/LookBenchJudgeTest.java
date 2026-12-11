import com.fadcam.vislab.studio.LookBenchJudge;

/** VL-d device check's verdict (app/src/debug LookBenchJudge): a change shows only against a still control. */
public class LookBenchJudgeTest {
    static int bad = 0;
    static void check(String n, boolean ok) { System.out.println((ok ? "PASS  " : "FAIL  ") + n); if (!ok) bad++; }

    static int[] picture(int n, int argb) { int[] p = new int[n]; java.util.Arrays.fill(p, argb); return p; }

    public static void main(String[] a) {
        int n = 1000;
        int[] base = picture(n, 0xFF102030);
        int[] same = base.clone();
        int[] rounding = base.clone();
        for (int i = 0; i < n; i += 3) rounding[i] = 0xFF112131;            // 1 level everywhere-ish: not a change
        int[] moved = base.clone();
        for (int i = 0; i < 100; i++) moved[i] = 0xFF80A0FF;                 // 10% of the picture really changed
        int[] alphaOnly = base.clone();
        for (int i = 0; i < 100; i++) alphaOnly[i] = 0x40102030;             // only alpha moved (a see-through look)
        int[] blueOnly = base.clone();
        for (int i = 0; i < 100; i++) blueOnly[i] = 0xFF1020F0;              // one channel moved

        check("identical pictures: no change", LookBenchJudge.changedFraction(base, same) == 0 && LookBenchJudge.meanDiff(base, same) == 0);
        check("1-level rounding is not a change", LookBenchJudge.changedFraction(base, rounding) == 0);
        check("10% changed reads 0.10", Math.abs(LookBenchJudge.changedFraction(base, moved) - 0.10) < 1e-9);
        check("alpha alone counts (looks draw see-through)", LookBenchJudge.changedFraction(base, alphaOnly) > 0.09);
        check("one channel alone counts", LookBenchJudge.changedFraction(base, blueOnly) > 0.09);
        check("mean diff is in levels", LookBenchJudge.meanDiff(base, blueOnly) > 10 && LookBenchJudge.meanDiff(base, blueOnly) < 30);
        check("size mismatch is wholly different", LookBenchJudge.changedFraction(base, new int[5]) == 1);

        check("real change over a still control: PASS", "PASS".equals(LookBenchJudge.verdict(0.10, 0.0)));
        check("change too small: FAIL", "FAIL".equals(LookBenchJudge.verdict(0.002, 0.0)));
        check("control moved as much (animation, not the knob): FAIL", "FAIL".equals(LookBenchJudge.verdict(0.10, 0.08)));
        check("control not still even if ratio holds: FAIL", "FAIL".equals(LookBenchJudge.verdict(0.30, 0.01)));
        check("control just under the limit passes", "PASS".equals(LookBenchJudge.verdict(0.05, 0.0019)));
        check("still() is the control limit", LookBenchJudge.still(0.002) && !LookBenchJudge.still(0.0021));
        System.out.println(bad == 0 ? "ALL PASS" : bad + " FAILED");
        System.exit(bad == 0 ? 0 : 1);
    }
}
