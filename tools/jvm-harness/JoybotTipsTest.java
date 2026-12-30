import cc.joycreator.avatar.ui.JoybotTipList;
import java.nio.file.*;
import java.util.Arrays;
import java.util.List;

/**
 * Checklist 7, BOT-g1: the room's Joybot button opens his chat, and the pilot's tips (al-app.js app.joybot, al-scene-ui.js) stand in
 * it, never as a sheet of their own (owner 12-27). Checks: the tips and their order in the character room and in a scene, the pilot's
 * titles in the strings, the menu nudge's numbers read from the pilot's own files, and the wiring (every tip does something).
 */
public class JoybotTipsTest {
    static int fails = 0;

    static void ok(String what, boolean good, String got) {
        System.out.println((good ? "ok   " : "FAIL ") + what + "  " + got);
        if (!good) fails++;
    }

    static String read(String path) throws Exception {
        return new String(Files.readAllBytes(Paths.get(path)), "UTF-8");
    }

    static String method(String s, String sig) {
        int i = s.indexOf(sig);
        if (i < 0) return "";
        int j = s.indexOf("\n    }\n", i);
        return j < 0 ? s.substring(i) : s.substring(i, j);
    }

    public static void main(String[] a) throws Exception {
        List<String> ch = JoybotTipList.character(false, true);
        ok("character room: new, piece, fours, colours, alive", ch.equals(Arrays.asList("new", "piece", "fours", "colours", "alive")), ch.toString());
        ch = JoybotTipList.character(true, false);
        ok("no body, in Perform: new, piece, build", ch.equals(Arrays.asList("new", "piece", "build")), ch.toString());
        List<String> sc = JoybotTipList.scene(0);
        ok("empty scene: someone first, object, upright", sc.equals(Arrays.asList("cast_first", "object", "upright")), sc.toString());
        sc = JoybotTipList.scene(1);
        ok("cast of one: talk, object, close-up, upright", sc.equals(Arrays.asList("talk", "object", "close", "upright")), sc.toString());
        sc = JoybotTipList.scene(2);
        ok("cast of two adds record everyone", sc.equals(Arrays.asList("talk", "object", "close", "upright", "everyone")), sc.toString());
        ok("upright flips 16:9 and 9:16", JoybotTipList.uprightShape("16:9").equals("9:16") && JoybotTipList.uprightShape("9:16").equals("16:9"), "");

        // the nudge: the pilot's own numbers
        String html = read("tools/avatarlab/index.html"), app = read("tools/avatarlab/al-app.js"), scn = read("tools/avatarlab/al-scene-ui.js");
        ok("nudge .5 s three times to 1.18 (pilot index.html)", html.contains("joynudge .5s ease-in-out 3") && html.contains("scale(1.18)")
                && JoybotTipList.NUDGE_MS == 500 && JoybotTipList.NUDGE_TIMES == 3 && JoybotTipList.NUDGE_SCALE == 1.18f, "");
        ok("menu opens at 1.5 s (pilot al-app.js)", app.contains("m.click(); }, 1500)") && JoybotTipList.NUDGE_OPEN_MS == 1500, "");

        // the words: each title is the pilot's
        String xml = read("app/src/main/res/values/strings_avatar_room.xml");
        String[] titles = {"Start a new character", "Put a piece in the right place", "Make it go onto all fours", "Change its colours", "See it alive",
                "Go back to building", "Give them someone to talk to", "Put someone in the scene", "Put something on the stage", "Cut to a close-up",
                "Make it upright for a phone", "Record everyone, one at a time"};
        for (String t : titles) ok("title \"" + t + "\" in the pilot and the strings", (app.contains("'" + t + "'") || scn.contains("'" + t + "'")) && xml.contains(">" + t + "<"), "");

        // the wiring
        String room = read("app/src/main/java/cc/joycreator/avatar/AvatarRoomActivity.java");
        String tips = read("app/src/main/java/cc/joycreator/avatar/ui/JoybotTips.java");
        int at = room.indexOf("joy.setOnClickListener(");
        String orb = at < 0 ? "" : room.substring(at, room.indexOf("});", at));
        ok("the orb opens his chat (BOT-g1)", orb.contains("roomChat.open("), orb.trim().isEmpty() ? "(no orb handler)" : "");
        ok("no sheet of its own in front of him", !orb.contains("JoybotTips") && !tips.contains("new Dialog(") && !xml.contains("Talk to Joybot"), "");
        ok("the tips stand in his chat", room.contains("JoybotTips.rows(chat, joybotTips") && room.contains("tipRows);")
                && read("app/src/main/java/com/fadcam/ui/faditor/ai/ChatPane.java").contains("roomCard.show(null)"), "");
        String act = method(tips, "static void act(");
        String[] ids = {"NEW", "PIECE", "FOURS", "COLOURS", "ALIVE", "BUILD", "CAST_FIRST", "TALK", "OBJECT", "CLOSE", "UPRIGHT"};
        boolean all = true;
        for (String id : ids) all &= act.contains("case JoybotTipList." + id + ":");
        ok("every tip has an action (record everyone is the default)", all && act.contains("default:"), "");
        ok("new character nudges the menu, then opens it", act.contains("nudge(m, host::openMenu)") && room.contains("menuButton = menu;"), "");
        ok("upright and shots go through the strip's settings (one step)", act.contains("ui.prefsChanged()")
                && read("app/src/main/java/cc/joycreator/avatar/ui/SceneUi.java").contains("public void prefsChanged()"), "");

        System.out.println(fails == 0 ? "JoybotTipsTest: all passed" : "JoybotTipsTest: " + fails + " FAILED");
        if (fails > 0) System.exit(1);
    }
}
