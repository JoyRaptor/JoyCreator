import com.fadcam.ui.faditor.model.NoFilmCanvas;

import java.nio.file.Files;
import java.nio.file.Paths;

/**
 * DOOR-4 limit (12-05): a project with no film (only the black spacer on its spine, e.g. a blank audio project with a
 * picture layer) previewed square but exported 9:16. The preview measured the 16x16 spacer; the export used its
 * portrait default. Both now take NoFilmCanvas.
 */
public class NoFilmCanvasTest {
    static int pass = 0, fail = 0;
    static void check(boolean ok, String name) { if (ok) pass++; else { fail++; System.out.println("FAIL " + name); } }

    static String read(String p) throws Exception {
        return new String(Files.readAllBytes(Paths.get(p)), "UTF-8").replace("\r\n", "\n");
    }

    static String method(String src, String signature) {
        int i = src.indexOf(signature);
        if (i < 0) return "";
        int end = src.indexOf("\n    }\n", i);
        return end < 0 ? src.substring(i) : src.substring(i, end);
    }

    public static void main(String[] a) throws Exception {
        check(Math.abs(NoFilmCanvas.aspect() - 9f / 16f) < 1e-6, "no film: a 9:16 canvas");
        check(NoFilmCanvas.isSpacer("file:///data/user/0/com.fadcam.beta/files/images/faditor_gap_black.png"), "the spacer is a spacer");
        check(!NoFilmCanvas.isSpacer("content://media/external/images/media/12"), "a real picture is not");
        check(!NoFilmCanvas.isSpacer(null), "no address is not a spacer");

        String ed = read("app/src/main/java/com/fadcam/ui/faditor/FaditorEditorActivity.java");
        String first = method(ed, "private Clip firstAspectBearingClip() {");
        check(!first.isEmpty(), "firstAspectBearingClip found");
        check(!first.contains("return n > 0 ? tl.getClip(0) : null;"),
                "the preview no longer falls back to the 16x16 spacer for its shape");
        String aspect = method(ed, "private float resolveCanvasAspect() {");
        check(aspect.contains("NoFilmCanvas.aspect()"), "the preview's canvas for no film is NoFilmCanvas");

        String ex = read("app/src/main/java/com/fadcam/ui/faditor/export/ExportManager.java");
        String infer = method(ex, "private int[] inferSourceDims(@NonNull Timeline timeline) {");
        check(infer.contains("NoFilmCanvas.WIDTH") && infer.contains("NoFilmCanvas.HEIGHT"),
                "the export's canvas for no film is NoFilmCanvas");

        System.out.println("NoFilmCanvasTest: " + pass + " passed, " + fail + " failed");
        if (fail > 0) System.exit(1);
    }
}
