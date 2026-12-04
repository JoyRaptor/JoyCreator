import com.fadcam.ui.faditor.tools.FineGesture;

/**
 * A fine drag that starts by pulling straight down never moves far enough sideways for the platform slider to say
 * "tracking started", so the value changed with no undo step. Every fine drag must be announced once and closed once.
 */
public final class FineGestureTest {
    static int failed = 0;
    static void check(boolean ok, String what) {
        if (!ok) { failed++; System.out.println("FAIL " + what); } else System.out.println("ok   " + what);
    }

    public static void main(String[] args) {
        FineGesture straightDown = new FineGesture();
        straightDown.down();
        check(straightDown.enterFine(), "straight down: the slider must announce the start itself");
        check(straightDown.end(), "straight down: and the end");
        check(!straightDown.end(), "only once");

        FineGesture sidewaysFirst = new FineGesture();
        sidewaysFirst.down();
        sidewaysFirst.platformStarted();
        check(!sidewaysFirst.enterFine(), "already started by the platform: not announced twice");
        check(!sidewaysFirst.end(), "the platform closes its own gesture");

        FineGesture plainTap = new FineGesture();
        plainTap.down();
        check(!plainTap.end(), "no fine drag, nothing of ours to close");

        FineGesture next = new FineGesture();
        next.down();
        next.platformStarted();
        next.platformStopped();
        next.down();
        check(next.enterFine(), "an earlier gesture does not leak into the next");

        System.out.println(failed == 0 ? "ALL PASS" : failed + " FAILED");
        System.exit(failed == 0 ? 0 : 1);
    }
}
