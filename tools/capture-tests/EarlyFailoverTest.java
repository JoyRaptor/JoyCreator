import com.fadcam.services.EarlyFailover;

/** REC-uw: a picked back lens that breaks early hands the take to the main lens, once; nothing else changes. */
public class EarlyFailoverTest {
    static int fails = 0, checks = 0;
    static void check(boolean ok, String what) { checks++; if (!ok) { fails++; System.out.println("FAIL " + what); } }

    public static void main(String[] a) {
        check("0".equals(EarlyFailover.fallbackFor(4, true, 1200, false, "2", "0", false)), "Tab S8: ultra-wide (2) device error 1.2 s in falls over to the main lens 0");
        check("0".equals(EarlyFailover.fallbackFor(5, true, 300, false, "2", "0", false)), "a camera-service error also falls over");
        check(EarlyFailover.fallbackFor(4, true, 1200, false, "2", "0", true) == null, "only once per take (no loop)");
        check(EarlyFailover.fallbackFor(4, true, 1200, false, "0", "0", false) == null, "the main lens failing keeps the old behaviour");
        check(EarlyFailover.fallbackFor(4, true, 1200, true, "1", "0", false) == null, "the front camera never jumps to the back");
        check(EarlyFailover.fallbackFor(4, true, 9000, false, "2", "0", false) == null, "late in a take: stop as before (the take already holds picture)");
        check(EarlyFailover.fallbackFor(1, true, 500, false, "2", "0", false) == null, "camera in use: the old interruption handling stays");
        check(EarlyFailover.fallbackFor(3, true, 500, false, "2", "0", false) == null, "camera disabled: no failover");
        check(EarlyFailover.fallbackFor(4, false, 500, false, "2", "0", false) == null, "not taking (preview only): no failover");
        check(EarlyFailover.fallbackFor(4, true, -1, false, "2", "0", false) == null, "no start time known: no failover");
        check(EarlyFailover.emptyTake(0) && EarlyFailover.emptyTake(48_000), "a 0.0 s take file counts as empty");
        check(!EarlyFailover.emptyTake(2_000_000), "a file with picture in it is never treated as empty");
        check(!EarlyFailover.emptyTake(-1), "an unknown size is never treated as empty");
        System.out.println((checks - fails) + "/" + checks + " early failover checks passed");
        if (fails > 0) System.exit(1);
    }
}
