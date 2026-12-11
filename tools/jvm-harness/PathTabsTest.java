import cc.joycreator.avatar.scene.ScenePath;

import java.nio.file.*;
import java.util.*;

/**
 * AVA-e: the path tabs in a scene (the pilot's al-scene-room.js stages.path). The scene's tab comes first and wears the director's
 * chair; a thing taken on the stage adds its tab after it, and that tab is where you are; the scene's tab then backs out (puts the
 * thing down). Behaviour from {@link ScenePath}; the wiring (room, header, hover words) checked in the source.
 */
public class PathTabsTest {
    static int fails = 0;
    static final String UI = "app/src/main/java/cc/joycreator/avatar/ui/";

    static void check(boolean ok, String what) {
        System.out.println((ok ? "ok   " : "FAIL ") + what);
        if (!ok) fails++;
    }

    static String read(String p) {
        try {
            return new String(Files.readAllBytes(Paths.get(p)), "UTF-8");
        } catch (Exception e) {
            return "";
        }
    }

    public static void main(String[] x) {
        List<ScenePath.Tab> only = ScenePath.of("Meadow", "Scene", null, "Thing", false);
        check(only.size() == 1, "nothing taken: one tab, the scene's");
        check(only.get(0).label.equals("Meadow") && only.get(0).chair, "the scene's tab carries its name and the chair");
        check(only.get(0).here && !only.get(0).tappable(), "nothing taken: the scene's tab is where you are, and does nothing when tapped");
        check(ScenePath.tap(only, 0) == ScenePath.Tap.NOTHING, "tapping the tab you are on asks nothing of the room");

        List<ScenePath.Tab> two = ScenePath.of("Meadow", "Scene", "Topps", "Thing", true);
        check(two.size() == 2, "something taken: two tabs");
        check(two.get(0).chair && two.get(0).label.equals("Meadow"), "the scene's tab is still first, with the chair");
        check(!two.get(0).here && two.get(0).tappable(), "something taken: the scene's tab is a parent that can be tapped");
        check(!two.get(1).chair && two.get(1).label.equals("Topps"), "the taken thing's tab follows, without a chair");
        check(two.get(1).here && !two.get(1).tappable(), "the taken thing's tab is where you are");
        check(ScenePath.tap(two, 0) == ScenePath.Tap.PUT_DOWN, "tapping the scene's tab puts the thing down");
        check(ScenePath.tap(two, 1) == ScenePath.Tap.NOTHING, "tapping the tab you are on asks nothing");
        check(ScenePath.tap(two, 2) == ScenePath.Tap.NOTHING && ScenePath.tap(two, -1) == ScenePath.Tap.NOTHING
                && ScenePath.tap(null, 0) == ScenePath.Tap.NOTHING, "a tap off the end of the path, or on no path, does nothing");

        int heres = 0;
        for (ScenePath.Tab t : two) if (t.here) heres++;
        check(heres == 1, "exactly one tab is where you are");

        check(ScenePath.of("  ", "Scene", null, "Thing", false).get(0).label.equals("Scene"), "a blank scene name shows the fallback, never an empty tab");
        check(ScenePath.of(null, "Scene", null, "Thing", false).get(0).label.equals("Scene"), "no scene name shows the fallback");
        check(ScenePath.of("Meadow", "Scene", "", "Thing", true).get(1).label.equals("Thing"), "a thing with no name shows the fallback");
        check(ScenePath.of("  Meadow ", "Scene", null, "Thing", false).get(0).label.equals("Meadow"), "names are trimmed");
        check(ScenePath.of("Meadow", "Scene", "Topps", "Thing", false).size() == 1, "an item name with nothing taken adds no tab");

        check(ScenePath.of("Meadow", "Scene", "Topps", "Thing", true).equals(two), "the same scene and thing give equal tabs (the header skips a redraw)");
        check(!ScenePath.of("Meadow", "Scene", "Pip", "Thing", true).equals(two), "another thing taken gives different tabs");
        check(!ScenePath.of("Night", "Scene", "Topps", "Thing", true).equals(two), "a renamed scene gives different tabs");
        check(!ScenePath.of("Meadow", "Scene", null, "Thing", false).equals(two), "taking something changes the path");
        check(!only.get(0).equals(two.get(0)), "the scene's tab lit and the scene's tab dimmed are not the same tab");
        try {
            ScenePath.of("Meadow", "Scene", null, "Thing", false).add(null);
            check(false, "the tabs cannot be changed from outside");
        } catch (UnsupportedOperationException e) {
            check(true, "the tabs cannot be changed from outside");
        }

        // AVA-e: a character of the scene worked on alone (the pilot's R.dive): "Meadow > Topps > Head"
        ScenePath.Tab dv = ScenePath.diveTab("Meadow", "Scene");
        check(dv.chair && dv.label.equals("Meadow"), "the dive's first tab is the scene's, with the chair");
        check(!dv.here && dv.tappable(), "the dive's scene tab is never where you are: it can be tapped");
        check(ScenePath.tapDive(dv) == ScenePath.Tap.TO_SCENE, "a tap on the dive's scene tab takes the scene back in hand");
        check(ScenePath.tapDive(null) == ScenePath.Tap.NOTHING, "no dive tab: a tap asks nothing");
        check(ScenePath.tapDive(two.get(1)) == ScenePath.Tap.NOTHING, "a tab without the chair never takes the scene back");
        check(ScenePath.tapDive(only.get(0)) == ScenePath.Tap.NOTHING, "the scene's tab where you are asks nothing");
        check(ScenePath.diveTab("  ", "Scene").label.equals("Scene") && ScenePath.diveTab(" Night ", "Scene").label.equals("Night"),
                "the dive's scene tab: a blank name shows the fallback, names are trimmed");
        check(ScenePath.diveTab("Meadow", "Scene").equals(dv) && !ScenePath.diveTab("Night", "Scene").equals(dv), "the same scene gives the same dive tab");
        check(ScenePath.stageLeavesDive(3), "Perform is always the whole scene: it leaves the dive");
        check(!ScenePath.stageLeavesDive(0) && !ScenePath.stageLeavesDive(1) && !ScenePath.stageLeavesDive(2), "Set up, Arrange and Motion stay with the character");
        check(ScenePath.divesOnTwoTaps("cast", 0) && ScenePath.divesOnTwoTaps("cast", 1) && ScenePath.divesOnTwoTaps("cast", 2),
                "two taps on a character dive on Set up, Arrange and Motion");
        check(!ScenePath.divesOnTwoTaps("cast", 3), "two taps on a character in Perform do not dive");
        check(!ScenePath.divesOnTwoTaps("obj", 1) && !ScenePath.divesOnTwoTaps("back", 0) && !ScenePath.divesOnTwoTaps(null, 0),
                "only a character dives (not an object, a backdrop or nothing)");
        check(!ScenePath.divesOnTwoTaps("cast", -1), "no stage: no dive");

        String head = read(UI + "MapHeader.java"), room = read(UI + "SceneRoom.java"),
                act = read("app/src/main/java/cc/joycreator/avatar/AvatarRoomActivity.java"),
                strings = read("app/src/main/res/values/strings_avatar_room.xml");
        check(head.contains("ScenePath.of(") && head.contains("av_scene_chair"), "the header draws the scene's tabs from ScenePath, with the chair");
        check(head.contains("TooltipCompat.setTooltipText(tab, hover)") && head.contains("avatar_hover_path_scene_back"), "the scene's backing-out tab has its hover label");
        check(head.contains("ScenePath.tap(sceneTabs, at) != ScenePath.Tap.PUT_DOWN"), "a tap on a tab goes through ScenePath.tap");
        check(room.contains("host.selectionChanged()") && room.contains("public void putDown()"), "the room tells the header when what is taken changes, and can put it down");
        check(act.contains("public void selectionChanged()") && act.contains("sceneRoom::putDown") && act.contains("sceneRoom.selectedName()"),
                "the Avatar room hands the header the taken thing and the way back");
        check(head.contains("ScenePath.tapDive(diveTab) != ScenePath.Tap.TO_SCENE") && head.contains("ScenePath.diveTab("),
                "the header's dive tab comes from ScenePath and its tap goes through ScenePath.tapDive");
        check(room.contains("ScenePath.divesOnTwoTaps(") && room.contains("public void diveIn(") && room.contains("public void toScene("),
                "the scene dives on two taps through ScenePath and has a way in and back");
        check(act.contains("ScenePath.stageLeavesDive(idx)) sceneRoom.toScene(idx)") && act.contains("public void divedIn(") && act.contains("diveOut()"),
                "the Avatar room leaves the dive on Perform and takes the character in and hands it back");
        for (String k : new String[]{"avatar_path_scene_fallback", "avatar_path_item_fallback", "avatar_hover_path_scene_back", "avatar_hover_path_dive_back"})
            check(strings.contains("name=\"" + k + "\""), "string " + k + " is in strings_avatar_room.xml");

        System.out.println(fails == 0 ? "ALL PASS" : fails + " FAIL");
        System.exit(fails == 0 ? 0 : 1);
    }
}
