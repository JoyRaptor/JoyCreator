import com.fadcam.ui.faditor.layers.DrawerToggle;
import com.fadcam.ui.faditor.layers.DrawerToggle.Kind;

/** STU-F2: a double-tap on an object whose drawer is already open closes it, for every kind. */
public class DrawerToggleTest {
    static int failed = 0;
    static void check(String n, boolean ok) { if (!ok) { failed++; System.out.println("FAIL " + n); } }
    public static void main(String[] a) {
        long g = DrawerToggle.GRACE_MS;
        for (Kind k : new Kind[]{Kind.TEXT, Kind.SPRITE, Kind.WAVEFORM, Kind.ADJUSTMENT, Kind.CAPTION})
            check(k + " closes when open before the tap", DrawerToggle.closes(k, true, g + 1, g + 1));
        check("caption drawer open: double-tap closes", DrawerToggle.closes(Kind.CAPTION, true, 5000, 5000));
        check("nothing open: opens", !DrawerToggle.closes(Kind.TEXT, false, 5000, 5000));
        check("first tap just selected it: opens", !DrawerToggle.closes(Kind.SPRITE, true, 100, 5000));
        check("first tap just reopened drawer: opens", !DrawerToggle.closes(Kind.SPRITE, true, 5000, 100));
        check("audio keeps its own toggle", !DrawerToggle.closes(Kind.AUDIO, true, 5000, 5000));
        check("pip keeps its sound strip", !DrawerToggle.closes(Kind.PIP, true, 5000, 5000));
        check("other kinds never close", !DrawerToggle.closes(Kind.OTHER, true, 5000, 5000));
        System.out.println(failed == 0 ? "ALL PASS" : failed + " FAILED");
        if (failed > 0) System.exit(1);
    }
}
