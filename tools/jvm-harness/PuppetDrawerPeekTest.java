import com.fadcam.ui.faditor.tools.PuppetDrawerPeek;

/** Puppet drawer on a landscape tablet must open short enough to leave the picture free to tap. */
public class PuppetDrawerPeekTest {
    static int fails = 0;
    static void eq(String n, int got, int want) {
        if (got != want) { fails++; System.out.println("FAIL " + n + ": got " + got + " want " + want); }
        else System.out.println("ok   " + n);
    }
    public static void main(String[] a) {
        // Children of the tab: [identity, gap]? [chips, gap]? tools, gap, scope, gap, rows...
        eq("portrait: no limit", PuppetDrawerPeek.rows(false, 0), 0);
        eq("portrait with pins: no limit", PuppetDrawerPeek.rows(false, 3), 0);
        eq("landscape, no pin: tools + scope", PuppetDrawerPeek.rows(true, 0), 4);
        eq("landscape, one pin: name row + tools + scope", PuppetDrawerPeek.rows(true, 1), 6);
        eq("landscape, many pins: + chips", PuppetDrawerPeek.rows(true, 3), 8);
        if (!PuppetDrawerPeek.shortUpright(true, false)) { fails++; System.out.println("FAIL upright, Selected: held short"); }
        if (PuppetDrawerPeek.shortUpright(false, false)) { fails++; System.out.println("FAIL upright, Character or Recording: in full"); }
        if (PuppetDrawerPeek.shortUpright(true, true)) { fails++; System.out.println("FAIL sideways keeps its own count"); }
        if (fails > 0) { System.out.println(fails + " failed"); System.exit(1); }
        System.out.println("PuppetDrawerPeekTest: all passed");
    }
}
