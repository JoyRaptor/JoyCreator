import com.fadcam.ui.OverlayOpenPlan;

/** Library tapped on the home page: what the overlay door does in each state. */
public class OverlayOpenPlanTest {
    static int fails, passes;
    static void check(boolean ok, String what) { if (ok) passes++; else { fails++; System.out.println("FAIL " + what); } }

    public static void main(String[] args) {
        check(OverlayOpenPlan.decide(false, false, false) == OverlayOpenPlan.OPEN, "nothing open: open it");
        check(OverlayOpenPlan.decide(false, true, true) == OverlayOpenPlan.OPEN, "another overlay up: open on top");
        check(OverlayOpenPlan.decide(true, true, true) == OverlayOpenPlan.IGNORE, "Library already showing: a double tap does nothing");
        // The bug: a ghost Library in the stack under a hidden container swallowed every tap.
        check(OverlayOpenPlan.decide(true, false, false) == OverlayOpenPlan.CLEAR_THEN_OPEN, "ghost Library, container hidden: clear it and open");
        check(OverlayOpenPlan.decide(true, true, false) == OverlayOpenPlan.CLEAR_THEN_OPEN, "Library buried under something else: clear it and open");
        System.out.println(passes + " passed, " + fails + " failed");
        if (fails > 0) System.exit(1);
    }
}
