/**
 * Studio editor: Back and the export screen's back arrow always lead somewhere (Note 9 report, 2026-12-05).
 *
 * <p>The export screen covers the whole editor. When an export finished, its back arrow was made invisible (an
 * invisible view takes no taps, so a tap there landed on the screen and did nothing), and the editor's Back went
 * through the drawers hidden under the export screen first, then "press again to exit", never closing the screen the
 * person was looking at. These are source checks on FaditorEditorActivity: the Back handler closes the export screen
 * first (only Joybot's chat, laid over the whole window, comes before it), through the same method as the arrow, and
 * the arrow stays visible and working when the export is done.
 *
 * <p>Run: {@code bash tools/jvm-harness/run-studioback.sh}
 */
public class StudioBackTest {

    static int pass = 0, fail = 0;

    static void check(boolean ok, String name) { if (ok) pass++; else { fail++; System.out.println("FAIL " + name); } }

    static String read(String path) {
        try {
            return new String(java.nio.file.Files.readAllBytes(java.nio.file.Paths.get(path)), "UTF-8");
        } catch (java.io.IOException e) {
            throw new RuntimeException(e);
        }
    }

    /** The body of the first method whose declaration contains {@code decl}, braces balanced. */
    static String body(String src, String decl) {
        int at = src.indexOf(decl);
        if (at < 0) return "";
        int open = src.indexOf('{', at);
        int depth = 0;
        for (int i = open; i < src.length(); i++) {
            char c = src.charAt(i);
            if (c == '{') depth++;
            else if (c == '}' && --depth == 0) return src.substring(open, i + 1);
        }
        return "";
    }

    public static void main(String[] args) {
        String src = read("app/src/main/java/com/fadcam/ui/faditor/FaditorEditorActivity.java");
        String back = body(src, "private void initBackHandler()");
        check(!back.isEmpty(), "the Back handler is found");

        // 1. Back closes the export screen, through the arrow's own method, before anything under it.
        int export = back.indexOf("exportScreenBack()");
        check(export >= 0, "Back on the export screen does what its back arrow does (exportScreenBack)");
        int chat = back.indexOf("chatPane.finish()");
        int tools = back.indexOf("toolsDrawer.dismiss()");
        int object = back.indexOf("objectDrawer.hide()");
        int exit = back.indexOf("handleClose()");
        check(chat >= 0 && export > chat, "only Joybot's chat (over the whole window) comes before the export screen");
        check(tools >= 0 && export >= 0 && export < tools, "the export screen closes before the tools drawer under it");
        check(object >= 0 && export >= 0 && export < object, "the export screen closes before the object drawer under it");
        check(exit >= 0 && export >= 0 && export < exit, "the export screen closes before \"press again to exit\"");

        String exportBack = body(src, "private boolean exportScreenBack()");
        check(!exportBack.isEmpty(), "exportScreenBack exists");
        check(exportBack.contains("exportProgressOverlay.getVisibility() != View.VISIBLE")
                && exportBack.contains("return false"), "with no export screen up it lets Back go on");
        check(exportBack.contains("minimizeExportToBackground()"), "a running export goes to the background (never cancelled)");
        check(exportBack.contains("hideExportProgress()"), "a finished or stopped export screen closes");

        // 2. The arrow works through the same method.
        int arrow = src.indexOf("findViewById(R.id.export_btn_back).setOnClickListener(");
        String arrowLine = arrow < 0 ? "" : src.substring(arrow, src.indexOf(';', arrow) + 1);
        check(arrowLine.contains("exportScreenBack()"), "the export screen's back arrow calls exportScreenBack");

        // 3. A finished export keeps its back arrow: invisible views take no taps.
        check(!src.contains("backBtn.setVisibility(View.INVISIBLE)"), "the back arrow is never made invisible");
        check(!src.contains("backBtn.setVisibility(View.GONE)"), "the back arrow is never taken away");

        System.out.println("StudioBackTest: " + pass + " passed, " + fail + " failed");
        if (fail > 0) System.exit(1);
    }
}
