import com.fadcam.vislab.studio.LookFallback;
import com.fadcam.vislab.studio.LookFallback.Reason;

/** LookFallback (VL-01): when a visualizer's look can't draw, say why in plain words. Pure Java. */
public final class LookFallbackTest {
    private static int pass, fail;
    private static void check(String what, boolean ok, String detail) {
        if (ok) { pass++; System.out.println("PASS  " + what); }
        else { fail++; System.out.println("FAIL  " + what + "  [" + detail + "]"); }
    }
    public static void main(String[] a) {
        check("no look named: nothing to say", LookFallback.why(true, null, null, false) == Reason.NONE, "");
        check("look reads and draws: nothing to say", LookFallback.why(true, "L1", "{}", false) == Reason.NONE, "");
        check("looks still loading: stay quiet", LookFallback.why(false, "L1", null, false) == Reason.NONE, "");
        check("loaded and the look is gone: missing", LookFallback.why(true, "L1", null, false) == Reason.MISSING, "");
        check("look found but cannot draw: cannot draw", LookFallback.why(true, "L1", "{}", true) == Reason.CANNOT_DRAW, "");
        check("cannot draw wins even while loading", LookFallback.why(false, "L1", "{}", true) == Reason.CANNOT_DRAW, "");
        check("export line names the missing looks once", "Look not found, drew the classic style: A, B"
                .equals(LookFallback.exportLine(java.util.Arrays.asList("A", "B", "A"))), LookFallback.exportLine(java.util.Arrays.asList("A", "B", "A")));
        check("export line empty when nothing missing", LookFallback.exportLine(new java.util.ArrayList<String>()) == null, "");
        System.out.println(pass + " pass, " + fail + " fail");
        if (fail > 0) System.exit(1);
    }
}
