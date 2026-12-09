import com.fadcam.ui.faditor.layout.FitBelowSiblingsLayout;

import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * STU-4e: on a wide screen with many tracks the tool row stays on screen.
 *
 * <p>Emulator 12-09 (stu4e_wide_tracks, turned): column 1080 px, grab bar 55, controls_section 1080 (measured against
 * the whole column because the preview is weighted), inside it timeline_scroll 950 and faditor_tools_overlay
 * SQUEEZED TO ZERO. Two parts: the controls are measured against the room under the bars above them
 * (FitBelowSiblingsLayout), and the timeline carries the weight inside so it is what gives way.</p>
 *
 * <p>Run: {@code bash tools/jvm-harness/run-widetools.sh}</p>
 */
public class WideToolsTest {
    static int pass = 0, fail = 0;
    static void check(boolean ok, String name) { if (ok) pass++; else { fail++; System.out.println("FAIL " + name); } }

    /** The attributes of the element whose id is {@code id}: from its opening tag to the first '>'. */
    static String tagOf(String xml, String id) {
        int at = xml.indexOf("android:id=\"@+id/" + id + "\"");
        if (at < 0) return "";
        int open = xml.lastIndexOf('<', at);
        int close = xml.indexOf('>', at);
        return open < 0 || close < 0 ? "" : xml.substring(open, close + 1);
    }

    public static void main(String[] args) throws Exception {
        // The measured case: top bar gone, transition panel gone, preview weighted, grab bar 55, then the controls.
        int[] h = {190, 0, 0, 55, 0, 0, 2220};
        boolean[] counted = {false, false, false, true, false, false, false};
        check(FitBelowSiblingsLayout.roomBelow(1080, h, counted, 4) == 1025, "turned: the controls get 1080 - 55 = 1025 px");
        // Upright: top bar 190 and grab bar 55 above.
        boolean[] up = {true, false, false, true, false, false, false};
        check(FitBelowSiblingsLayout.roomBelow(2220, h, up, 4) == 1975, "upright: 2220 - 190 - 55");
        check(FitBelowSiblingsLayout.roomBelow(100, new int[]{80, 80}, new boolean[]{true, true}, 2) == 0, "never below zero");
        check(FitBelowSiblingsLayout.roomBelow(500, new int[]{80, 0, 80}, new boolean[]{true, false, true}, 1) == 420,
                "only siblings before it count");

        String xml = new String(Files.readAllBytes(Paths.get("app/src/main/res/layout/activity_faditor_editor.xml")), "UTF-8");
        String controls = tagOf(xml, "controls_section");
        check(controls.startsWith("<com.fadcam.ui.faditor.layout.FitBelowSiblingsLayout"),
                "controls_section is measured against the room under the bars above it");
        check(controls.contains("android:orientation=\"vertical\""), "still a vertical column");
        String scroll = tagOf(xml, "timeline_scroll");
        Matcher w = Pattern.compile("android:layout_weight=\"([0-9.]+)\"").matcher(scroll);
        check(w.find() && Float.parseFloat(w.group(1)) > 0f, "the timeline is the part that gives way (layout_weight)");
        String tools = tagOf(xml, "faditor_tools_overlay");
        check(!tools.contains("layout_weight"), "the tool row keeps its own height");
        // The closing tag matches the new opening one.
        int ctl = xml.indexOf("android:id=\"@+id/controls_section\"");
        int toolsAt = xml.indexOf("android:id=\"@+id/faditor_tools_overlay\"");
        int closeNew = xml.indexOf("</com.fadcam.ui.faditor.layout.FitBelowSiblingsLayout>", toolsAt);
        check(ctl > 0 && closeNew > toolsAt, "the controls column is closed with its own class name");

        System.out.println("WideToolsTest: " + pass + " passed, " + fail + " failed");
        if (fail > 0) System.exit(1);
    }
}
