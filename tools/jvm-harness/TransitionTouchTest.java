import com.fadcam.ui.faditor.timeline.TransitionTouch;

/** Where a finger finds a transition: easier than it looks, and never the whole of a clip. */
public class TransitionTouchTest {
    static int ok, bad;
    static void check(String what, boolean is) { if (is) ok++; else bad++; System.out.println((is ? "PASS  " : "FAIL  ") + what); }

    public static void main(String[] a) {
        float[] z = TransitionTouch.zone(97, 103, 100, 0, 400, 16);
        check("a sliver between long clips is reached 16 to each side", z[0] == 84 && z[1] == 116);
        z = TransitionTouch.zone(97, 103, 100, 70, 400, 16);
        check("a short clip before it keeps two thirds", z[0] == 90 && z[1] == 116);
        z = TransitionTouch.zone(50, 150, 100, 0, 400, 16);
        check("a wide one stops at a third of the clip before it", Math.abs(z[0] - 66.667f) < .01f && z[1] == 150);
        for (float w = 1; w < 300; w += 1) {          // a clip with a transition at both ends, at any zoom
            float[] left = TransitionTouch.zone(100 - w / 2, 100 + w / 2, 100, 0, 100 + w, 16);
            float[] right = TransitionTouch.zone(100 + w / 2, 100 + w * 1.5f, 100 + w, 100, 100 + 9 * w, 16);
            if (right[0] - left[1] < w / 3 - .01f) { check("the clip between keeps its middle at " + w, false); break; }
            if (w > 298) check("a clip between two transitions keeps its middle third at every zoom", true);
        }
        z = TransitionTouch.zone(97, 103, 100, 100, 100, 16);
        check("no clip, no reach", z[0] == 100 && z[1] == 100);
        System.out.println(ok + " passed, " + bad + " failed");
        if (bad > 0) System.exit(1);
    }
}
