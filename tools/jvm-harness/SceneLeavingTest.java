import cc.joycreator.avatar.scene.Scene;
import cc.joycreator.avatar.scene.SceneFile;

import org.json.JSONObject;

import java.util.HashSet;
import java.util.Set;

/**
 * The export sheet's What goes ticks (lane I, checklist item 40): a scene exported with a character or the set ticked off is
 * written without it. Pilot: al-export.js {@code exp.skip} ({ set: true, <character id>: true }).
 * Run: bash tools/jvm-harness/run-avatar-scene-leaving.sh
 */
public class SceneLeavingTest {
    static int pass, fail;

    static void ok(boolean c, String what) {
        if (c) pass++;
        else {
            fail++;
            System.out.println("FAIL " + what);
        }
    }

    public static void main(String[] a) throws Exception {
        Scene s = Scene.blank("u1", "Golden", "meadow");
        JSONObject tp = s.addCast("Topps", null, "topps"), pip = s.addCast("Pip", null, "pip");
        s.addPictures("obj", java.util.Arrays.asList("img1"), 100, "Rock", 0.5);
        s.addPictures("front", java.util.Arrays.asList("img2"), 100, "Grass", 0.5);
        String tid = tp.getString("id"), pid = pip.getString("id");
        int all = s.items().length();
        ok(all == 5, "the scene has a backdrop, an object, a foreground and two characters (" + all + ")");

        ok(SceneFile.leaving(s, new HashSet<String>(), false) == s, "nothing ticked off: the scene itself");

        Set<String> out = new HashSet<>();
        out.add(pid);
        Scene l = SceneFile.leaving(s, out, false);
        ok(l != s && l.item(pid) == null && l.item(tid) != null, "Pip ticked off: Pip is gone and Topps stays");
        ok(l.items().length() == all - 1, "only Pip left out (" + l.items().length() + ")");
        ok(s.item(pid) != null && s.items().length() == all, "the scene in hand is not touched");

        Scene noSet = SceneFile.leaving(s, new HashSet<String>(), true);
        ok(noSet.cast().size() == 2, "the set ticked off: both characters stay");
        ok(noSet.items().length() == 2, "the set ticked off: backdrop, object and foreground all go (" + noSet.items().length() + ")");

        Set<String> both = new HashSet<>();
        both.add(tid);
        both.add(pid);
        Scene none = SceneFile.leaving(s, both, true);
        ok(none.items().length() == 0, "everything ticked off: an empty scene");

        System.out.println((fail == 0 ? "PASSED " : "FAILED ") + pass + " checks, " + fail + " failures");
        System.exit(fail == 0 ? 0 : 1);
    }
}
