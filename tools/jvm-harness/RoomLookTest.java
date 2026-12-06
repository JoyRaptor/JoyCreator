import cc.joycreator.avatar.ui.RoomLook;
import java.nio.file.*;
import java.util.regex.*;

/** The phone room's look numbers equal the pilot's css (tools/avatarlab/index.html). */
public class RoomLookTest {
    static String css;
    static int fails = 0;

    static String rule(String sel) {
        Matcher m = Pattern.compile("(?m)^" + Pattern.quote(sel) + "\\{([^}]*)\\}").matcher(css);
        if (!m.find()) { System.out.println("FAIL no css rule " + sel); fails++; return ""; }
        return m.group(1);
    }

    static float num(String sel, String regex) {
        Matcher m = Pattern.compile(regex).matcher(rule(sel));
        if (!m.find()) { System.out.println("FAIL " + sel + " has no " + regex); fails++; return Float.NaN; }
        return Float.parseFloat(m.group(1));
    }

    static void eq(String what, float phone, float pilot) {
        boolean ok = phone == pilot;
        System.out.println((ok ? "ok   " : "FAIL ") + what + " phone=" + phone + " pilot=" + pilot);
        if (!ok) fails++;
    }

    /** The phone code must really use the constants (a number nobody reads proves nothing). */
    static void wired(String file, String... tokens) throws Exception {
        String src = new String(Files.readAllBytes(Paths.get(file)), "UTF-8");
        for (String t : tokens) {
            boolean ok = src.contains(t);
            System.out.println((ok ? "ok   " : "FAIL ") + file.substring(file.lastIndexOf('/') + 1) + " uses " + t);
            if (!ok) fails++;
        }
    }

    public static void main(String[] a) throws Exception {
        css = new String(Files.readAllBytes(Paths.get("tools/avatarlab/index.html")), "UTF-8");
        eq("label sp", RoomLook.LABEL_SP, num(".lab", "font:\\d+ (\\d+(?:\\.\\d+)?)px"));
        eq("label spacing", RoomLook.LABEL_SPACING_EM, num(".lab", "letter-spacing:(\\.?\\d+(?:\\.\\d+)?)em"));
        eq("chip height", RoomLook.CHIP_H_DP, num(".chip", "height:(\\d+)px"));
        eq("chip pad", RoomLook.CHIP_PAD_DP, num(".chip", "padding:0 (\\d+)px"));
        eq("chip sp", RoomLook.CHIP_SP, num(".chip", "font:\\d+ (\\d+(?:\\.\\d+)?)px"));
        eq("slider label col", RoomLook.SLIDER_LABEL_DP, num(".sl", "grid-template-columns:(\\d+)px"));
        eq("slider value col", RoomLook.SLIDER_VALUE_DP, num(".sl", "1fr (\\d+)px"));
        eq("slider min h", RoomLook.SLIDER_MIN_H_DP, num(".sl", "min-height:(\\d+)px"));
        eq("slider label sp", RoomLook.SLIDER_LABEL_SP, num(".sl label", "font-size:(\\d+(?:\\.\\d+)?)px"));
        eq("slider value sp", RoomLook.SLIDER_VALUE_SP, num(".sl output", "font:\\d+ (\\d+(?:\\.\\d+)?)px"));
        eq("note sp", RoomLook.NOTE_SP, num(".note", "font-size:(\\d+(?:\\.\\d+)?)px"));
        eq("tick box", RoomLook.TICK_BOX_DP, num(".tg i", "width:(\\d+)px"));
        eq("tick radius", RoomLook.TICK_RADIUS_DP, num(".tg i", "border-radius:(\\d+)px"));
        eq("tick min h", RoomLook.TICK_MIN_H_DP, num(".tg", "min-height:(\\d+)px"));
        eq("tick sp", RoomLook.TICK_SP, num(".tg span", "font-size:(\\d+(?:\\.\\d+)?)px"));
        eq("top bar", RoomLook.TOP_BAR_DP, num("#top", "height:(\\d+)px"));
        eq("top round button", RoomLook.TOP_BUTTON_DP, num(".ib", "width:(\\d+)px"));
        eq("top name sp", RoomLook.TOP_NAME_SP, num("#top .name span", "font:\\d+ (\\d+(?:\\.\\d+)?)px"));
        eq("top dot", RoomLook.TOP_DOT_DP, num("#top .name i", "width:(\\d+)px"));
        eq("top joybot", RoomLook.TOP_JOYBOT_DP, num("#bjoy", "width:(\\d+)px"));
        // audit item 6: the stage's quiet grid (#stage::before) under the character
        eq("stage grid", RoomLook.GRID_DP, num("#stage::before", "background-size:(\\d+)px"));
        eq("stage grid alpha", RoomLook.GRID_ALPHA, num("#stage::before", "opacity:(\\.?\\d+(?:\\.\\d+)?)"));
        // audit item 4: the Menu is the pilot's sheet with its picture cards
        eq("menu sheet alpha", RoomLook.SHEET_ALPHA, num("#sheet", "background:rgba\\(17,17,20,(\\.\\d+)\\)"));
        eq("menu card w", RoomLook.CARD_W_DP, num(".shelf", "--scw:(\\d+)px"));
        eq("menu card h", RoomLook.CARD_H_DP, num(".sc", "height:(\\d+)px"));
        eq("menu card corner", RoomLook.CARD_RADIUS_DP, num(".sc", "border-radius:(\\d+)px"));
        eq("panel fraction", RoomLook.PANEL_FRACTION * 100, num("#panel", "height:(\\d+)%"));
        eq("rail sp", RoomLook.RAIL_SP, num(".rail button", "font:\\d+ (\\d+(?:\\.\\d+)?)px"));
        String d = "app/src/main/java/cc/joycreator/avatar/";
        wired(d + "ui/RoomType.java", "RoomLook.LABEL_SP", "RoomLook.LABEL_SPACING_EM");
        wired(d + "ui/RoomChip.java", "RoomLook.CHIP_SP", "RoomLook.CHIP_PAD_DP", "RoomLook.CHIP_H_DP");
        wired(d + "ui/MotionSections.java", "RoomLook.SLIDER_LABEL_DP", "RoomLook.SLIDER_VALUE_DP", "RoomLook.SLIDER_MIN_H_DP", "RoomLook.SLIDER_LABEL_SP", "RoomLook.SLIDER_VALUE_SP", "RoomLook.NOTE_SP");
        // audit items 30-34 (lane C): Perform as the pilot's: the ring record button, Hold to talk's height, the take bar pinned
        // above the scrolling controls, habits as lit chips, chips that wrap, Weather and Turn right round as slider rows
        eq("record ring", RoomLook.RECORD_DP, num(".recb", "width:(\\d+)px"));
        eq("hold to talk h", RoomLook.TALK_H_DP, num(".talk", "height:(\\d+)px"));
        wired(d + "ui/PerformPanel.java", "new RecordRing(c)", "barBox.addView(takeBar(c))", "scroll.addView(column", "aliveChip(c, \"blinkAuto\"",
                "new ChipWrap(", "MotionSections.slider(c, c.getString(R.string.avatar_breeze_slider)", "holdChip(c, c.getString(R.string.avatar_blink)");
        wired(d + "AvatarRoomActivity.java", "headMap.railOnly(stageIndex == 3)", "i == 3 ? Studio.LIVE : Studio.ARMED");
        wired(d + "AvatarRoomActivity.java", "RoomLook.TOP_BAR_DP", "RoomLook.PANEL_FRACTION", "RoomLook.RAIL_SP");
        // audit item 5: the top bar carries the character's name (tap renames) and Joybot's orb, as the pilot's #top
        wired(d + "AvatarRoomActivity.java", "RoomLook.TOP_BUTTON_DP", "RoomLook.TOP_NAME_SP", "RoomLook.TOP_DOT_DP", "RoomLook.TOP_JOYBOT_DP",
                "R.drawable.joybot_orb", "EXTRA_ROOM, \"AVATAR\"", "JoybotOpen.markButton(joy)", "askRenameCharacter");
        // audit item 6: the grid is drawn under the character, the pilot's fit frames it, the live aids are fed every frame
        wired(d + "ui/SolverStage.java", "ground.draw(width, height, density)");
        wired(d + "draw/StageGroundGl.java", "RoomLook.GRID_DP", "RoomLook.GRID_ALPHA");
        wired(d + "ui/StageView.java", "StageFit.box(", "StageFit.fit(", "drawLiveAids(");
        wired(d + "ui/MenuShelf.java", "RoomLook.CARD_W_DP", "RoomLook.CARD_H_DP", "RoomLook.CARD_RADIUS_DP", "t.ofDrawing(d.root");
        // emulator pair, 12-05: without the pilot's 18 px blur (the Note 9 is API 29) the 72% ground let the panel's words read through
        wired(d + "ui/RoomMenu.java", "RoomLook.SHEET_ALPHA_NO_BLUR", "isCrossWindowBlurEnabled()");
        // checklist 19 (Note 9, 12-06): at 90% a lit chip behind still printed through, 10% of its colour (measured on the checker's
        // screen: ground 16,15,20, a cyan chip 17,36,42). Without blur what comes through must be a hint, not words: the cyan
        // (#22d3ee, its brightest channel 238) over the panel grey (blue 20) shows at most 9 levels and at least 4 (never solid)
        float through = (1f - RoomLook.SHEET_ALPHA_NO_BLUR) * (238 - 20);
        boolean hint = through <= 9f && through >= 4f && RoomLook.SHEET_ALPHA_NO_BLUR < 1f;
        System.out.println((hint ? "ok   " : "FAIL ") + "menu without blur lets a lit chip through by " + through + " levels (want 4 to 9)");
        if (!hint) fails++;
        wired(d + "ui/RoomMenu.java", "RoomLook.SHEET_ALPHA", "MenuShelf.create(", "MenuShelf.character(", "avatar_new_scene_card", "host.newScene()", "createSheet(c, host)",
                "mineNames.contains(");
        wired(d + "AvatarRoomActivity.java", "stageAidsFrame();", "sceneUi.coveredBottom()", "walker.groundLine()", "glStage.rings()");
        System.out.println(fails == 0 ? "RoomLookTest: all passed" : "RoomLookTest: " + fails + " FAILED");
        System.exit(fails == 0 ? 0 : 1);
    }
}
