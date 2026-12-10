import cc.joycreator.avatar.file.CharacterFile;
import cc.joycreator.avatar.perform.JoybotReach;
import cc.joycreator.avatar.perform.JoybotReach.Pick;
import cc.joycreator.avatar.perform.JoybotReach.Pose;

import org.json.JSONObject;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/**
 * BOT4-f, the words Joybot's Avatar tools understand: character names (built-in or the person's own), pose names on Topps
 * (stance, buttons, colour set, quick moves, moods) and head-turn words. Run: bash tools/jvm-harness/run-avatar-joybot-reach.sh
 */
public class JoybotReachTest {
    static int pass, fail;

    static void ok(boolean c, String what) {
        if (c) pass++;
        else {
            fail++;
            System.out.println("FAIL " + what);
        }
    }

    static JSONObject topps() throws Exception {
        String s = new String(Files.readAllBytes(new File("app/src/main/assets/avatar/topps.character.json").toPath()), StandardCharsets.UTF_8);
        return CharacterFile.upgrade(new JSONObject(s)).doc;
    }

    public static void main(String[] args) throws Exception {
        // names
        List<String> names = Arrays.asList("Topps", "Pip", "Pirate Pete", "Pirate Polly", "Robot");
        ok(JoybotReach.pick("topps", names).index == 0, "the same name, other case");
        ok(JoybotReach.pick("  PIP ", names).index == 1, "spaces and case do not matter");
        ok(JoybotReach.pick("rob", names).index == 4, "a name that starts with the words");
        ok(JoybotReach.pick("pete", names).index == 2, "a name that holds the words");
        Pick two = JoybotReach.pick("pirate", names);
        ok(two.index < 0 && two.several && two.close.equals(Arrays.asList("Pirate Pete", "Pirate Polly")), "two that fit are named, not guessed");
        Pick near = JoybotReach.pick("Tops", names);
        ok(near.index < 0 && !near.several && near.close.contains("Topps"), "a near miss is offered as a close name");
        ok(JoybotReach.pick("zebra", names).index < 0 && JoybotReach.pick("zebra", names).close.isEmpty(), "nothing like it: no close names");
        ok(JoybotReach.pick("", names).index < 0, "no words: no match");
        ok(JoybotReach.pick("Pip", names).index == 1 && JoybotReach.pick("pi", names).several, "Pip wins outright, pi fits Pip and Pirate*");

        // characters: built-in and own, the same name on both
        List<String> chars = Arrays.asList("Topps", "Pip", "Topps", "Dragon");
        List<Boolean> built = Arrays.asList(true, true, false, false);
        Pick both = JoybotReach.pickCharacter("Topps", chars, built);
        ok(both.index < 0 && both.several && both.close.equals(Arrays.asList("Topps (built-in)", "Topps (yours)")), "Topps on both sides is asked about, each labelled: " + both.close);
        ok(JoybotReach.pickCharacter("built-in Topps", chars, built).index == 0, "built-in Topps is the app's");
        ok(JoybotReach.pickCharacter("my Topps", chars, built).index == 2, "my Topps is the person's own");
        ok(JoybotReach.pickCharacter("dragon", chars, built).index == 3, "one of the person's own by name");
        ok(JoybotReach.pickCharacter("my pip", chars, built).index < 0, "my Pip: the person has none");

        // poses on Topps
        JSONObject t = topps();
        List<Pose> poses = JoybotReach.poses(t, Arrays.asList("jump", "laugh"), Arrays.asList("Neutral", "Cheery"));
        Pose fours = poses.get(JoybotReach.pickPose("all fours", poses).index);
        ok(Pose.STANCE.equals(fours.kind) && "t19tc0".equals(fours.key), "All fours is a stance pressed through its button t19tc0");
        Pose smile = poses.get(JoybotReach.pickPose("Smile", poses).index);
        ok(Pose.BUTTON.equals(smile.kind) && "t7sw3y".equals(smile.key), "smile is one of Topps' buttons");
        Pose coral = poses.get(JoybotReach.pickPose("coral", poses).index);
        ok(Pose.COLOURS.equals(coral.kind), "Coral is a colour set");
        int stanceButtons = 0;
        for (Pose p : poses) if (Pose.BUTTON.equals(p.kind) && ("t19tc0".equals(p.key) || "t1bmb0".equals(p.key))) stanceButtons++;
        ok(stanceButtons == 0, "a stance's or colour set's button is not listed twice");
        Pose laugh = poses.get(JoybotReach.pickPose("laugh", poses).index);
        ok(Pose.MOVE.equals(laugh.kind) && "laugh".equals(laugh.key) && "Laugh".equals(laugh.name), "Laugh is a quick move");
        Pose cheery = poses.get(JoybotReach.pickPose("cheery", poses).index);
        ok(Pose.MOOD.equals(cheery.kind), "Cheery is a mood");
        ok(JoybotReach.pickPose("wave", poses).index < 0, "Topps has no Wave");
        List<Pose> noMoods = JoybotReach.poses(t, Collections.singletonList("laugh"), Collections.emptyList());
        ok(JoybotReach.pickPose("cheery", noMoods).index < 0, "no eyelids: no moods");
        String said = JoybotReach.describe(poses);
        ok(said.contains("Stances: All fours.") && said.contains("Colour sets: Coral.") && said.contains("Quick moves: Jump, Laugh.")
                && said.contains("Moods: Neutral, Cheery.") && said.contains("Head: left, right, up, down or centre."), "the poses in words: " + said);
        ok(said.contains("Buttons: ") && said.contains("smile"), "buttons in words");

        // head turns
        ok(Arrays.equals(JoybotReach.turn("left"), new double[]{-1, 0}), "left");
        ok(Arrays.equals(JoybotReach.turn("Look right"), new double[]{1, 0}), "look right");
        ok(Arrays.equals(JoybotReach.turn("up"), new double[]{0, -1}), "up is the pad's top");
        ok(Arrays.equals(JoybotReach.turn("turn the head down"), new double[]{0, 1}), "down, with filler words");
        ok(Arrays.equals(JoybotReach.turn("up and left"), new double[]{-1, -1}), "up and left");
        ok(Arrays.equals(JoybotReach.turn("centre"), new double[]{0, 0}) && Arrays.equals(JoybotReach.turn("center"), new double[]{0, 0}), "centre, both spellings");
        ok(JoybotReach.turn("sideways") == null && JoybotReach.turn("") == null && JoybotReach.turn(null) == null, "not a turn: null");
        ok("up and right".equals(JoybotReach.turnWords(new double[]{1, -1})) && "the centre".equals(JoybotReach.turnWords(new double[]{0, 0})), "turns in words");
        ok("a, b or c".equals(JoybotReach.orList(Arrays.asList("a", "b", "c"))), "names joined for a refusal");

        System.out.println("JoybotReachTest: " + pass + " passed, " + fail + " failed");
        if (fail > 0) System.exit(1);
    }
}
