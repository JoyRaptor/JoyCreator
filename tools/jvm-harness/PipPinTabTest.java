import android.net.Uri;

import com.fadcam.ui.faditor.compositor.PipBend;
import com.fadcam.ui.faditor.model.Clip;
import com.fadcam.ui.faditor.model.CompositingSpec;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;

/**
 * P010 stage 2: the "Video overlay" drawer of a video PiP gets the PUPPET tab, from the first
 * open of a fresh clip (no rig, no mesh), which is how a user starts pinning.
 *
 * <p>Two halves: the rule itself on real {@link Clip}s ({@link PipBend#offersPins}), and the
 * drawer's wiring read from source (the drawer is an Activity): showPipDrawer adds the tab
 * through pipPuppetTab before it shows the drawer, and that tab answers to offersPins alone.
 * Proven to fail first by planting "&& clip.getPuppet() != null" in offersPins (the rule half)
 * and a rig condition in pipPuppetTab's gate (the wiring half).
 */
public final class PipPinTabTest {

    private static int passed, failed;

    public static void main(String[] args) {
        aFreshVideoPipGetsThePuppetTab();
        theVideoDrawerAddsThePuppetTab();
        System.out.println(failed == 0 ? "ALL GREEN (" + passed + "/" + (passed + failed) + ")"
                : "FAILURES: " + failed + " (passed " + passed + ")");
        if (failed > 0) System.exit(1);
    }

    private static void check(String what, boolean ok) {
        if (ok) { passed++; System.out.println("PASS  " + what); }
        else { failed++; System.out.println("FAIL  " + what); }
    }

    static void aFreshVideoPipGetsThePuppetTab() {
        Clip fresh = new Clip(Uri.parse("file:///nowhere/pip.mp4"), 4_000L);
        fresh.setLayerId("video");
        check("a fresh clip on a video lane is an overlay with no rig and no mesh",
                fresh.isOverlayClip() && fresh.getPuppet() == null && fresh.getMesh() == null);
        check("a fresh video PiP gets the Puppet tab", PipBend.offersPins(fresh));
        check("no clip, no tab", !PipBend.offersPins(null));

        Clip picture = new Clip(Uri.parse("file:///nowhere/still.png"), 4_000L);
        picture.setLayerId("video");
        picture.setImageClip(true);
        check("a still picture on the overlay track gets no video Puppet tab",
                !PipBend.offersPins(picture));
        Clip spine = new Clip(Uri.parse("file:///nowhere/main.mp4"), 4_000L);
        check("a main-track clip is not a PiP", !PipBend.offersPins(spine));

        CompositingSpec cs = new CompositingSpec();
        cs.keyEnabled = true;
        fresh.setCompositing(cs);
        check("a keyed PiP keeps the tab (it says why pins are off) but cannot bend",
                PipBend.offersPins(fresh) && !PipBend.canBend(fresh));
    }

    static void theVideoDrawerAddsThePuppetTab() {
        String src;
        try {
            src = new String(Files.readAllBytes(Paths.get(
                    "app/src/main/java/com/fadcam/ui/faditor/FaditorEditorActivity.java")),
                    StandardCharsets.UTF_8);
        } catch (java.io.IOException e) {
            check("read FaditorEditorActivity.java (" + e + ")", false);
            return;
        }
        int drawer = src.indexOf("private void showPipDrawer(");
        int end = drawer < 0 ? -1 : src.indexOf("\n    private ", drawer + 10);
        String body = drawer < 0 || end < 0 ? "" : src.substring(drawer, end);
        // AUD-1 split the drawer's tail (toggles and show) into showPipDrawerRest: follow it.
        int rest = src.indexOf("private void showPipDrawerRest(");
        int restEnd = rest < 0 ? -1 : src.indexOf("\n    private ", rest + 10);
        if (body.contains("showPipDrawerRest(") && rest >= 0 && restEnd > rest) body += src.substring(rest, restEnd);
        int add = body.indexOf("pipPuppetTab(c, tabs)");
        int show = body.indexOf("ensureObjectDrawer().show(tabs");
        check("showPipDrawer adds the Puppet tab before it shows the drawer", add > 0 && show > add);

        int tab = src.indexOf("private com.fadcam.ui.faditor.puppet.PuppetSubject pipPuppetTab(");
        int tabEnd = tab < 0 ? -1 : src.indexOf("\n    }", tab);
        String gate = tab < 0 || tabEnd < 0 ? "" : src.substring(tab, tabEnd);
        int firstAdd = gate.indexOf("tabs.add(");
        String beforeAdd = firstAdd < 0 ? "" : gate.substring(0, firstAdd);
        check("pipPuppetTab's only way out before adding the tab is PipBend.offersPins",
                beforeAdd.contains("PipBend.offersPins(c)) return null;")
                        && beforeAdd.split("return null;", -1).length == 2
                        && !beforeAdd.contains("getPuppet()") && !beforeAdd.contains("getMesh()"));
    }
}
