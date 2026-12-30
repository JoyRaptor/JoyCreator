import cc.joycreator.avatar.ui.RoomMotion;
import java.nio.file.*;
import java.util.Arrays;
import java.util.Collections;

/**
 * Audit item 3: the room moves as the pilot does. The numbers are the pilot's (crumbIn .22 s ease-out from 26 px left at 30%
 * width, crumbOut .15 s ease-in to 20%, state changes .15 s), the tabs from the first changed one slide in and none on the first
 * show, and the room actually plays them: the path tabs slide in and fold out, a panel fades in when the stage changes, the hint
 * line comes in, the stage rail and Parts/Layers switch and chips ease their colour, and the Menu sheets rise.
 */
public class RoomMotionTest {
    static int fails = 0;

    static void ok(String what, boolean good, String got) {
        System.out.println((good ? "ok   " : "FAIL ") + what + "  " + got);
        if (!good) fails++;
    }

    static boolean near(float a, float b) {
        return Math.abs(a - b) < 0.01f;
    }

    static String src(String rel) throws Exception {
        return new String(Files.readAllBytes(Paths.get("app/src/main/java/cc/joycreator/avatar/" + rel)), "UTF-8");
    }

    /** The text of a method body, from its signature to the next method at the same indent. */
    static String method(String s, String sig) {
        int i = s.indexOf(sig);
        if (i < 0) return "";
        int j = s.indexOf("\n    }\n", i);
        return j < 0 ? s.substring(i) : s.substring(i, j);
    }

    static int count(String s, String what) {
        int n = 0;
        for (int i = s.indexOf(what); i >= 0; i = s.indexOf(what, i + 1)) n++;
        return n;
    }

    public static void main(String[] a) throws Exception {
        ok("crumbIn .22 s, crumbOut .15 s, state .15 s", RoomMotion.CRUMB_IN_MS == 220 && RoomMotion.CRUMB_OUT_MS == 150 && RoomMotion.STATE_MS == 150,
                RoomMotion.CRUMB_IN_MS + "/" + RoomMotion.CRUMB_OUT_MS + "/" + RoomMotion.STATE_MS);
        float[] i0 = RoomMotion.crumbIn(0f), i1 = RoomMotion.crumbIn(1f), o1 = RoomMotion.crumbOut(1f);
        ok("crumbIn starts 26 left, 30% wide, unseen", near(i0[0], -26f) && near(i0[1], 0.3f) && near(i0[2], 0f), Arrays.toString(i0));
        ok("crumbIn ends in place", near(i1[0], 0f) && near(i1[1], 1f) && near(i1[2], 1f), Arrays.toString(i1));
        ok("crumbOut ends 26 left, 20% wide, unseen", near(o1[0], -26f) && near(o1[1], 0.2f) && near(o1[2], 0f), Arrays.toString(o1));
        float in5 = RoomMotion.crumbIn(0.5f)[2], out5 = 1f - RoomMotion.crumbOut(0.5f)[2];
        ok("ease-out is past half at half time", in5 > 0.6f && in5 < 0.8f, "" + in5);
        ok("ease-in is short of half at half time", out5 > 0.2f && out5 < 0.4f, "" + out5);
        ok("first show: nothing slides", RoomMotion.firstNew(Collections.emptyList(), Arrays.asList("c", "head")) == 2, "");
        ok("deeper: only the new tab slides", RoomMotion.firstNew(Arrays.asList("c", "head"), Arrays.asList("c", "head", "eyeL")) == 2, "");
        ok("sideways: from the first changed tab", RoomMotion.firstNew(Arrays.asList("c", "head", "eyeL"), Arrays.asList("c", "armL")) == 1, "");
        ok("same path: nothing slides", RoomMotion.firstNew(Arrays.asList("c", "head"), Arrays.asList("c", "head")) == 2, "");

        String map = src("ui/MapHeader.java");
        ok("path tabs slide in", map.contains("RoomAnim.crumbIn("), "MapHeader");
        ok("path tabs fold out before backing out", map.contains("RoomAnim.crumbOut("), "MapHeader");
        ok("path tabs use the pilot's which-slide rule", map.contains("RoomMotion.firstNew("), "MapHeader");
        String room = src("AvatarRoomActivity.java");
        ok("a panel fades in on a stage change", method(room, "private void applyPanels()").contains("RoomAnim.fadeIn("), "applyPanels");
        ok("the hint line comes in when it changes", method(room, "private void showHint(").contains("RoomAnim.fadeIn("), "showHint");
        ok("the stage rail eases its colour", method(room, "    void selectStage(int idx)").contains("RoomAnim.pill("), "selectStage");
        ok("Parts/Layers eases its colour", method(room, "private void setLayersShown(").contains("RoomAnim.pill("), "setLayersShown");
        ok("chips ease their colour", method(src("ui/RoomChip.java"), "public static void paint(").contains("RoomAnim.pill("), "RoomChip.paint");
        String menu = src("ui/RoomMenu.java");
        ok("the Menu and Create sheets rise", count(menu, "RoomAnim.sheetUp(") >= 2, count(menu, "RoomAnim.sheetUp(") + " sheets");

        System.out.println(fails == 0 ? "RoomMotionTest: all passed" : "RoomMotionTest: " + fails + " FAILED");
        System.exit(fails == 0 ? 0 : 1);
    }
}
