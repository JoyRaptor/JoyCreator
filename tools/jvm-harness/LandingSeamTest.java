import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;

/**
 * W1-P022: every move on the timeline lands with the same purple seam — carrying a clip,
 * dropping a block in reorder mode, trimming a clip's edge and trimming an object's edge.
 * A source check: the drawing is Canvas-only and cannot run on the JVM.
 */
public class LandingSeamTest {
    static int failed = 0;
    static void check(String n, boolean ok) { if (!ok) { failed++; System.out.println("FAIL " + n); } else System.out.println("ok   " + n); }
    static int count(String s, String needle) { int c = 0, i = 0; while ((i = s.indexOf(needle, i)) >= 0) { c++; i += needle.length(); } return c; }

    public static void main(String[] a) throws Exception {
        String base = "app/src/main/java/com/fadcam/ui/faditor/";
        String evt = new String(Files.readAllBytes(Paths.get(base + "timeline/EditorTimelineView.java")), StandardCharsets.UTF_8);
        String lrr = new String(Files.readAllBytes(Paths.get(base + "layers/LayerRowRenderer.java")), StandardCharsets.UTF_8);
        String lgc = new String(Files.readAllBytes(Paths.get(base + "layers/LayerGestureController.java")), StandardCharsets.UTF_8);

        check("one seam helper on the timeline", evt.contains("private void drawLandingSeam("));
        // carry seam + reorder drop + left trim + right trim
        check("carry, reorder and a trimmed edge draw it", count(evt, "drawLandingSeam(canvas,") >= 4 && evt.contains("if (left || right) drawLandingSeam(canvas, trimDragX"));
        check("one Done in the Reorder window is one undo step", evt.contains("if (joins[0]) listener.onNextMoveJoins();"));
        check("reorder's old blue line is gone", !evt.contains("reorderDropIndicatorPaint"));
        check("object trims draw the seam on the moving edge",
                lrr.contains("drawLandingSeam(canvas, trimmingLeftEdge ? x0 : x1"));
        check("the seam is the drop purple", lrr.contains("COLOR_DROP_TARGET_RING = Studio.ROOM_AVATAR_DEEP")
                && evt.contains("spineDropPaint.setColor(Studio.ROOM_AVATAR_DEEP)"));
        check("the gesture says which edge", lgc.contains("setTrimmingLeftEdge(left)"));

        System.out.println(failed == 0 ? "LandingSeamTest: all passed" : "LandingSeamTest: " + failed + " failed");
        if (failed > 0) System.exit(1);
    }
}
