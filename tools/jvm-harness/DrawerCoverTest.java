import com.fadcam.ui.faditor.puppet.DrawerCover;

/**
 * DrawerCover: which pin-surface touches the open object drawer owns. Numbers are the 12-10 device runs (screen pixels
 * with the pin surface at 0,0). Run with "fault" to plant the old edge-only rule (refuse y above the drawer's bottom):
 * the Tab S8 cases must then fail.
 */
public class DrawerCoverTest {
    static boolean fault;
    static int pass, fail;

    static boolean covers(float l, float t, float w, float h, float x, float y) {
        return fault ? y < t + h : DrawerCover.covers(l, t, w, h, x, y);
    }
    static void check(String what, boolean got, boolean want) {
        if (got == want) pass++; else { fail++; System.out.println("FAIL " + what + ": got " + got + ", want " + want); }
    }

    public static void main(String[] a) {
        fault = a.length > 0 && a[0].equals("fault");
        // Tab S8 sideways (queue 1007): folded drawer [2240,0,2960,618], picture [1318,93,1642,526]
        check("tablet: Hip-Chest shaft beside the drawer is the pins'", covers(2240, 0, 720, 618, 1480, 320), false);
        check("tablet: Hand pin beside the drawer is the pins'", covers(2240, 0, 720, 618, 1600, 220), false);
        check("tablet: a touch on the folded drawer is the drawer's", covers(2240, 0, 720, 618, 2500, 300), true);
        check("tablet: below the drawer strip is the pins'", covers(2240, 0, 720, 618, 2500, 700), false);
        // Note 9 upright: an open drawer across the top, 1080 wide, bottom at 900
        check("phone: under the open drawer is the drawer's", covers(0, 0, 1080, 900, 541, 648), true);
        check("phone: below the drawer is the pins'", covers(0, 0, 1080, 900, 541, 921), false);
        check("phone: the drawer's right edge is not covered", covers(0, 0, 1080, 900, 1080, 400), false);
        check("no drawer (0 size) covers nothing", covers(0, 0, 0, 0, 10, 10), false);
        System.out.println((fault ? "[fault] " : "") + "DrawerCoverTest: " + pass + " passed, " + fail + " failed");
        System.exit(fail == 0 ? 0 : 1);
    }
}
