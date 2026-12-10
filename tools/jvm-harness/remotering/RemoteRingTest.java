import com.fadcam.ui.remote.RemoteRingArcs;
import com.fadcam.ui.remote.RemoteRingArcs.Arc;

/** The Remote ring's three arcs (owner 12-10): battery, storage, memory as one ring. Pure Java. */
public class RemoteRingTest {
    static int fails = 0, passes = 0;
    static void check(boolean ok, String what) {
        if (ok) passes++; else { fails++; System.out.println("FAIL: " + what); }
    }
    static boolean near(float a, float b) { return Math.abs(a - b) < 0.01f; }

    public static void main(String[] a) {
        Arc[] r = RemoteRingArcs.arcs(0.5f, 0.25f, 1f);
        check(r.length == 3, "three arcs: battery, storage, memory");
        check(near(r[0].startDeg, -84f), "battery starts just right of the top");
        check(near(r[1].startDeg, 36f) && near(r[2].startDeg, 156f), "storage and memory follow clockwise, 120 degrees apart");
        check(near(r[0].fullSweepDeg, 108f), "each segment leaves a gap");
        check(near(r[0].filledSweepDeg, 54f), "half a battery fills half its segment");
        check(near(r[1].filledSweepDeg, 27f), "a quarter of storage used fills a quarter");
        check(near(r[2].filledSweepDeg, 108f), "memory full fills its segment");
        check(near(r[0].good, 0.5f) && near(r[1].good, 0.75f) && near(r[2].good, 0f), "colour follows what is good: battery left, storage free, memory free");
        for (int i = 0; i < 3; i++) check(r[i].startDeg + r[i].fullSweepDeg < (i < 2 ? r[i + 1].startDeg : 270f), "segment " + i + " does not run into the next");
        Arc[] bad = RemoteRingArcs.arcs(-3f, Float.NaN, 7f);
        check(near(bad[0].filledSweepDeg, 0f) && near(bad[1].filledSweepDeg, 0f) && near(bad[2].filledSweepDeg, 108f), "out-of-range and NaN values are clamped");
        System.out.println((fails == 0 ? "PASS" : "FAIL") + " RemoteRingTest " + passes + "/" + (passes + fails));
        System.exit(fails == 0 ? 0 : 1);
    }
}
