import cc.joycreator.avatar.ui.StageHint;
import java.nio.file.*;

/**
 * Audit item 7: the stage follows what you pick. The hint says the pilot's line for the part in hand (not one line for every part),
 * every line it can say has its string, and the stage closes in further on a face feature than on a limb, more still on Arrange.
 */
public class StageHintTest {
    static int fails = 0;

    static void eq(String what, String got, String want) {
        boolean ok = want.equals(got);
        System.out.println((ok ? "ok   " : "FAIL ") + what + "  got " + got + (ok ? "" : ", want " + want));
        if (!ok) fails++;
    }

    public static void main(String[] a) throws Exception {
        eq("set up, nothing in hand", StageHint.key(0, null, false, false, true, false), "setup_none");
        eq("set up, turning head", StageHint.key(0, "head", true, false, true, false), "head_set");
        eq("set up, one-drawing head", StageHint.key(0, "head", false, false, true, false), "head_one");
        eq("set up, left eye", StageHint.key(0, "eyeL", false, false, true, false), "eyes");
        eq("set up, pupil", StageHint.key(0, "pupil", false, false, true, false), "eyes");
        eq("set up, right arm", StageHint.key(0, "armR", false, true, true, false), "limb_arm");
        eq("set up, left leg", StageHint.key(0, "legL", false, true, true, false), "limb_leg");
        eq("set up, body", StageHint.key(0, "body", false, false, true, false), "body");
        eq("set up, tail", StageHint.key(0, "tail", false, false, true, false), "tail");
        eq("set up, a plain layer", StageHint.key(0, "", false, false, true, false), "part");
        eq("arrange, a part", StageHint.key(1, "armR", false, true, true, false), "arrange_part");
        eq("motion", StageHint.key(2, "head", true, false, true, false), "motion");
        eq("perform, it walks", StageHint.key(3, null, false, false, true, false), "perform_walk");
        eq("perform, it does not walk", StageHint.key(3, null, false, false, false, false), "perform_still");
        eq("perform, recording", StageHint.key(3, null, false, false, true, true), "recording");
        // a scene's Set up says the scene's line (the pilot's setupCard), not the character's; other stages keep theirs
        eq("scene set up, nothing taken", StageHint.sceneKey(0, null), "scene_setup_none");
        eq("scene set up, Topps taken", StageHint.sceneKey(0, "Topps"), "scene_setup_item");
        eq("scene perform keeps the character's line", String.valueOf(StageHint.sceneKey(3, "Topps")), "null");
        String xml = new String(Files.readAllBytes(Paths.get("app/src/main/res/values/strings_avatar_room.xml")), "UTF-8");
        for (String k : StageHint.KEYS) {
            boolean has = xml.contains("name=\"avatar_hint_" + k + "\"");
            System.out.println((has ? "ok   " : "FAIL ") + "string avatar_hint_" + k);
            if (!has) fails++;
        }
        float[] part = {100, 100, 140, 140};
        float eye = StageHint.focus(part, "eyeL", 0)[2] - 140, arm = StageHint.focus(part, "armR", 0)[2] - 140, arr = StageHint.focus(part, "armR", 1)[2] - 140;
        boolean order = eye > arr && arr > arm && arm > 0;
        System.out.println((order ? "ok   " : "FAIL ") + "closes in: limb grows " + arm + ", arrange " + arr + ", eye " + eye);
        if (!order) fails++;
        String room = new String(Files.readAllBytes(Paths.get("app/src/main/java/cc/joycreator/avatar/AvatarRoomActivity.java")), "UTF-8");
        eq("an eye picks the eyes", StageHint.group("eyeR"), "eyes");
        eq("a pupil picks the eyes", StageHint.group("pupil"), "eyes");
        eq("a brow picks the brows", StageHint.group("browL"), "brows");
        eq("an arm is no face feature", String.valueOf(StageHint.group("armL")), "null");
        for (String t : new String[]{"StageHint.key(", "StageHint.focus(", "stage.setFocus(", "glStage.setSpot(", "StageHint.group(", "StageHint.sceneKey("}) {
            boolean has = room.contains(t);
            System.out.println((has ? "ok   " : "FAIL ") + "room uses " + t);
            if (!has) fails++;
        }
        System.out.println(fails == 0 ? "StageHintTest: all passed" : "StageHintTest: " + fails + " FAILED");
        System.exit(fails == 0 ? 0 : 1);
    }
}
