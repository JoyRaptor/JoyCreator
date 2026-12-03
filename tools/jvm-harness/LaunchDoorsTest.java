import com.fadcam.launch.LaunchList;
import java.util.Collections;

/** Capture's side-menu doors follow the launch list (SHELL-15 / job 20). Plain Java. */
public class LaunchDoorsTest {
    static int fails = 0;
    static void check(String n, boolean ok) { System.out.println((ok ? "PASS " : "FAIL ") + n); if (!ok) fails++; }
    public static void main(String[] a) {
        check("profiles door key", "capture_profiles".equals(LaunchList.keyForCaptureDoor("profiles")));
        check("fadmic door key", "capture_fadmic".equals(LaunchList.keyForCaptureDoor("fadmic")));
        check("unknown door has no key", LaunchList.keyForCaptureDoor("torch") == null);
        LaunchList.set(Collections.singleton("capture_profiles"));
        check("profiles hidden when listed", LaunchList.hiddenCaptureDoor("profiles"));
        check("fadmic stays when not listed", !LaunchList.hiddenCaptureDoor("fadmic"));
        LaunchList.set(null);
        check("nothing hidden on empty list", !LaunchList.hiddenCaptureDoor("profiles"));
        // Job 20 (gadget stubs): the nine "coming soon" rows are dead ends, so they are out of everyday view even with an
        // empty hide list; real gadgets (torch, QR scanner) are never touched.
        LaunchList.set(null);
        for (String g : LaunchList.GADGET_STUBS) check("stub hidden on empty list: " + g, LaunchList.hiddenGadget(g));
        check("nine stubs", LaunchList.GADGET_STUBS.length == 9);
        check("torch is a real gadget", !LaunchList.hiddenGadget("torch"));
        check("qr scanner is a real gadget", !LaunchList.hiddenGadget("qr_scanner"));
        System.exit(fails == 0 ? 0 : 1);
    }
}
