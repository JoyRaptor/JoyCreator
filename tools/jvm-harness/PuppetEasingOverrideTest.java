import com.fadcam.ui.faditor.puppet.PuppetKeys;
import com.fadcam.ui.faditor.transform.mesh.MeshCurves;
import com.fadcam.ui.faditor.transform.mesh.MeshEasingFit;
import com.fadcam.ui.faditor.transform.mesh.MeshPoseTrack;
import com.fadcam.ui.faditor.transform.mesh.MeshWarpSpec;
import com.fadcam.ui.faditor.transform.mesh.PuppetTopology;
import com.google.gson.JsonObject;

/**
 * P053, per-key easing override: pick how ONE puppet key eases out when the automatic guess is wrong, and get back to the guess
 * with one tap. The failures it guards are quiet ones: a hand-picked curve that a later drag, a re-thin or a save and reload
 * silently puts back, or a "back to automatic" that lands on the wrong curve.
 */
public final class PuppetEasingOverrideTest {
    private static int checks, failures;

    public static void main(String[] args) {
        overrideThenBack();
        aDragOverAnOverriddenKeyKeepsItsCurve();
        theFitSkipsAnOverriddenKeyButUpdatesTheGuess();
        itSurvivesSaveAndLoad();
        anOldFileHasNoNewField();
        aCopyKeepsIt();
        noKeyNoChange();
        System.out.println(failures == 0 ? "PuppetEasingOverrideTest: " + checks + " checks OK"
                : "PuppetEasingOverrideTest: " + failures + " FAILURES of " + checks);
        if (failures != 0) System.exit(1);
    }

    private static MeshWarpSpec rig() {
        float[] ring = new float[64 * 2];
        for (int i = 0; i < 64; i++) {
            double t = (i / 64.0) * Math.PI * 2;
            ring[i * 2] = (float) (0.5 + 0.34 * Math.cos(t));
            ring[i * 2 + 1] = (float) (0.5 + 0.34 * Math.sin(t));
        }
        MeshWarpSpec s = new MeshWarpSpec(new PuppetTopology(ring, 4, new float[]{0.50f, 0.62f, 0.66f, 0.46f}));
        MeshPoseTrack t = s.ensureTrack();
        t.setCurve(MeshCurves.APP_EASING);
        t.put(0, new float[s.arity()], "EASE_OUT");
        float[] b = new float[s.arity()];
        b[2] = 0.2f;
        t.put(1000, b, "LINEAR");
        return s;
    }

    private static void overrideThenBack() {
        MeshWarpSpec s = rig();
        check("starts automatic", false, PuppetKeys.easingOverriddenAt(s, 0));
        check("guess is EASE_OUT", "EASE_OUT", PuppetKeys.easingAt(s, 0));
        check("override changes it", true, PuppetKeys.setEasing(s, 0, "BOUNCE"));
        check("now BOUNCE", "BOUNCE", PuppetKeys.easingAt(s, 0));
        check("now overridden", true, PuppetKeys.easingOverriddenAt(s, 0));
        float[] mid = new float[s.arity()];
        s.track().valueAt(500, mid);
        float want = 0.2f * MeshCurves.APP_EASING.apply("BOUNCE", 0.5f);
        check("the picture follows the pick", true, Math.abs(mid[2] - want) < 1e-4f);
        check("back to automatic", true, PuppetKeys.easingBackToAutomatic(s, 0));
        check("guess is back", "EASE_OUT", PuppetKeys.easingAt(s, 0));
        check("no longer overridden", false, PuppetKeys.easingOverriddenAt(s, 0));
        check("a second back does nothing", false, PuppetKeys.easingBackToAutomatic(s, 0));
        // two picks in a row still return to the ORIGINAL guess, not to the first pick
        PuppetKeys.setEasing(s, 0, "BOUNCE");
        PuppetKeys.setEasing(s, 0, "SPRING");
        PuppetKeys.easingBackToAutomatic(s, 0);
        check("two picks, one way back", "EASE_OUT", PuppetKeys.easingAt(s, 0));
    }

    private static void aDragOverAnOverriddenKeyKeepsItsCurve() {
        MeshWarpSpec s = rig();
        PuppetKeys.setEasing(s, 0, "BOUNCE");
        // what a drag does: the pin is written at the key's own instant with no easing name
        s.track().putComponents(0, new int[]{0, 1}, new float[]{0.1f, 0.1f}, null);
        check("a drag keeps the picked curve", "BOUNCE", PuppetKeys.easingAt(s, 0));
        MeshWarpSpec t = rig();
        t.track().putComponents(0, new int[]{0, 1}, new float[]{0.1f, 0.1f}, null);
        check("an automatic key is still rewritten by a drag (as before)", "EASE_IN_OUT", PuppetKeys.easingAt(t, 0));
    }

    private static void theFitSkipsAnOverriddenKeyButUpdatesTheGuess() {
        MeshPoseTrack dense = new MeshPoseTrack(2);
        dense.setCurve(MeshCurves.APP_EASING);
        for (int ms = 0; ms <= 1000; ms += 33) {
            float v = MeshCurves.APP_EASING.apply("EASE_OUT", ms / 1000f);
            dense.put(ms, new float[]{v, -v}, "LINEAR");
        }
        MeshPoseTrack thin = new MeshPoseTrack(2);
        thin.setCurve(MeshCurves.APP_EASING);
        float[] v = new float[2];
        for (long ms : new long[]{0, 990}) {
            dense.valueAt(ms, v);
            thin.put(ms, v.clone(), MeshPoseTrack.DEFAULT_EASING);
        }
        thin.overrideEasing(0, "SPRING");
        MeshEasingFit.fit(thin, dense, null, 0, 1000, MeshCurves.APP_EASING);
        check("the fit leaves a hand-picked key", "SPRING", thin.poses().get(0).easing);
        thin.easingBackToAutomatic(0);
        check("and back lands on what the fit now thinks", "EASE_OUT", thin.poses().get(0).easing);
    }

    private static void itSurvivesSaveAndLoad() {
        MeshWarpSpec s = rig();
        PuppetKeys.setEasing(s, 0, "BOUNCE");
        JsonObject j = s.toJson();
        MeshWarpSpec r = MeshWarpSpec.fromJson(j);
        check("reloads", true, r != null);
        if (r == null) return;
        check("reload keeps the pick", "BOUNCE", PuppetKeys.easingAt(r, 0));
        check("reload keeps it overridden", true, PuppetKeys.easingOverriddenAt(r, 0));
        PuppetKeys.easingBackToAutomatic(r, 0);
        check("reload keeps the way back", "EASE_OUT", PuppetKeys.easingAt(r, 0));
        check("the other key is untouched", "LINEAR", PuppetKeys.easingAt(r, 1000));
    }

    private static void anOldFileHasNoNewField() {
        String text = rig().toJson().toString();
        check("an unpicked rig writes no ea field", false, text.contains("\"ea\""));
        MeshWarpSpec s = rig();
        PuppetKeys.setEasing(s, 0, "BOUNCE");
        check("a picked one does", true, s.toJson().toString().contains("\"ea\""));
    }

    private static void aCopyKeepsIt() {
        MeshWarpSpec s = rig();
        PuppetKeys.setEasing(s, 0, "BOUNCE");
        MeshWarpSpec c = s.copy();
        check("an undo copy keeps the pick", "BOUNCE", PuppetKeys.easingAt(c, 0));
        check("and its way back", true, PuppetKeys.easingBackToAutomatic(c, 0));
        check("without touching the original", "BOUNCE", PuppetKeys.easingAt(s, 0));
    }

    private static void noKeyNoChange() {
        MeshWarpSpec s = rig();
        check("between keys: nothing to pick", false, PuppetKeys.setEasing(s, 500, "BOUNCE"));
        check("no track at all", false, PuppetKeys.setEasing(new MeshWarpSpec(s.topology()), 0, "BOUNCE"));
    }

    private static void check(String what, Object want, Object got) {
        checks++;
        if (want.equals(got)) return;
        failures++;
        System.out.println("FAIL " + what + ": wanted " + want + ", got " + got);
    }
}
