import com.fadcam.ui.faditor.puppet.PuppetDownRoute;
import com.fadcam.ui.faditor.puppet.PuppetDownRoute.Claim;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;

/**
 * ANI-a bone tap: with Grab, a finger coming down on a bone's shaft (no pin under it) must be
 * claimed on the DOWN, or the overlay never sees the rest of the tap and the bone can't be picked.
 * Pure Java, plus a check that PuppetOverlayView's DOWN really asks PuppetDownRoute.
 */
public class PuppetBoneTapTest {
    static int fails = 0, passes = 0;

    static void ok(String n, boolean c) {
        if (c) { passes++; System.out.println("ok   " + n); }
        else { fails++; System.out.println("FAIL " + n); }
    }

    static void near(String n, float got, float want) {
        ok(n + " (" + got + " ~ " + want + ")", Math.abs(got - want) < 1e-3f);
    }

    public static void main(String[] a) throws Exception {
        // The route.
        ok("a pin wins over a bone", PuppetDownRoute.decide(2, true, 0, false, true) == Claim.PIN);
        ok("a pin wins with a placement tool too", PuppetDownRoute.decide(0, false, -1, true, true) == Claim.PIN);
        ok("Grab on a bone shaft claims the bone", PuppetDownRoute.decide(-1, true, 1, false, true) == Claim.BONE);
        ok("Grab on a bone shaft off the picture still claims it (an arm can reach out of frame)",
                PuppetDownRoute.decide(-1, true, 0, false, false) == Claim.BONE);
        ok("Grab on empty art claims nothing", PuppetDownRoute.decide(-1, true, -1, false, true) == Claim.NONE);
        ok("a placement tool on empty art waits for the UP", PuppetDownRoute.decide(-1, false, -1, true, true) == Claim.PLACE_ON_UP);
        ok("a placement tool off the picture claims nothing", PuppetDownRoute.decide(-1, false, -1, true, false) == Claim.NONE);
        ok("a bone found without Grab is not claimed", PuppetDownRoute.decide(-1, false, 0, false, true) == Claim.NONE);

        // The shaft distance the overlay measures with.
        near("on the segment", PuppetDownRoute.pointToSegment(5, 0, 0, 0, 10, 0), 0f);
        near("beside the middle", PuppetDownRoute.pointToSegment(5, 3, 0, 0, 10, 0), 3f);
        near("past the end measures to the end", PuppetDownRoute.pointToSegment(13, 4, 0, 0, 10, 0), 5f);
        near("a zero-length bone measures to its point", PuppetDownRoute.pointToSegment(3, 4, 0, 0, 0, 0), 5f);

        // The wiring: the overlay's DOWN must go through the route and look up the bone there.
        String src = new String(Files.readAllBytes(Paths.get(
                "app/src/main/java/com/fadcam/ui/faditor/puppet/PuppetOverlayView.java")), StandardCharsets.UTF_8);
        int down = src.indexOf("case MotionEvent.ACTION_DOWN:");
        int move = src.indexOf("case MotionEvent.ACTION_MOVE:", down);
        String downBlock = down >= 0 && move > down ? src.substring(down, move) : "";
        ok("PuppetOverlayView's DOWN asks PuppetDownRoute.decide", downBlock.contains("PuppetDownRoute.decide("));
        ok("PuppetOverlayView's DOWN looks up the bone under the finger", downBlock.contains("boneAt(rig, x, y)"));
        ok("PuppetOverlayView's DOWN selects the bone it claimed", downBlock.contains("selectBone("));

        System.out.println("PuppetBoneTapTest: " + passes + " passed, " + fails + " failed");
        if (fails > 0) System.exit(1);
    }
}
