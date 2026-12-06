import com.fadcam.ui.ClassicTabs;
import com.fadcam.ui.library.LibraryKind;

/** FREE-1 (12-06): which main-screen tab switches open the Library instead of a classic FadCam screen. */
public class ClassicTabsTest {
    static int pass, fail;

    static void check(String what, boolean ok) {
        if (ok) pass++; else { fail++; System.out.println("FAIL " + what); }
    }

    public static void main(String[] a) {
        final int LOBBY = 6, CAPTURE = 0, REMOTE = 2, SETTINGS = 4, DETECT = 5;
        // Ordinary doors to Records and the Studio list open the Library.
        check("Records from Capture", ClassicTabs.replaced(1, CAPTURE, false));
        check("Studio list from Capture", ClassicTabs.replaced(3, CAPTURE, false));
        check("Records from the lobby (notification, shortcut)", ClassicTabs.replaced(1, LOBBY, false));
        check("Studio list from Remote (swipe)", ClassicTabs.replaced(3, REMOTE, false));
        // The Library's own Classic rows still reach them.
        check("Classic Records row", !ClassicTabs.replaced(1, LOBBY, true));
        check("Classic Studio list row", !ClassicTabs.replaced(3, CAPTURE, true));
        // Already on a classic screen (reached on purpose): staying there is not a switch.
        check("already on Records", !ClassicTabs.replaced(1, 1, false));
        // Every other tab is untouched.
        for (int t : new int[]{CAPTURE, REMOTE, SETTINGS, DETECT, LOBBY}) {
            check("tab " + t + " untouched", !ClassicTabs.replaced(t, 1, false) && !ClassicTabs.isClassic(t));
        }
        check("Records shows Recordings", ClassicTabs.replacementKind(1) == LibraryKind.RECORDINGS);
        check("Studio list shows Projects", ClassicTabs.replacementKind(3) == LibraryKind.PROJECTS);
        System.out.println("ClassicTabsTest: " + pass + " passed, " + fail + " failed");
        System.exit(fail == 0 ? 0 : 1);
    }
}
