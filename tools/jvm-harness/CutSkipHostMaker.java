import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;

/**
 * Writes the class CutSkipTest drives: the editor screen's OWN methods, copied out of FaditorEditorActivity as they stand
 * now, over a stand-in player and timeline view. The screen itself cannot run on a computer; its code for the playing tick can.
 */
public class CutSkipHostMaker {
    /** What the tick is made of. A name with "?" is taken when the screen has it. */
    private static final String[] METHODS = {
            "private void followPlayerPosition(", "private boolean syncSelectedIndexToSegment(", "?private void onTimelineSegmentCrossed(",
            "private void onGaplessSeam(", "private void nowSelected(", "private Clip getSelectedClip(", "private Clip clipUnderPlayhead(",
            "private boolean playerHoldsClip(", "private long getAbsolutePlayheadMs(", "private long segmentRelativeForAbsolute(",
            "private long totalEffectiveMs(", "private boolean jumpOverCutIfInside(", "private void restOnPicture(",
            "?private void restAtFilmsEnd(", "?private boolean atFilmsEnd(", "?private long drawnMoment(", "?private Clip clipThePlayerIsIn(", "private Clip findClipById(",
    };

    public static void main(String[] args) throws Exception {
        String src = new String(Files.readAllBytes(Paths.get("app/src/main/java/com/fadcam/ui/faditor/FaditorEditorActivity.java")), StandardCharsets.UTF_8);
        StringBuilder b = new StringBuilder("import androidx.annotation.NonNull;\nimport androidx.annotation.Nullable;\n"
                + "import com.fadcam.ui.faditor.model.*;\n\nclass CutSkipHost extends CutSkipStage {\n");
        for (String m : METHODS) {
            boolean may = m.startsWith("?");
            String text = method(src, may ? m.substring(1) : m);
            if (text == null) {
                if (may) continue;
                throw new AssertionError("the screen has no " + m);
            }
            b.append("    ").append(text.replaceFirst("private ", "")
                    .replace("com.fadcam.ui.faditor.compositor.LayerPreviewController.effectiveMasterVolume", "volumeOf")).append("\n\n");
        }
        Path out = Paths.get(args[0]);
        Files.createDirectories(out.getParent());
        Files.write(out, b.append("}\n").toString().getBytes(StandardCharsets.UTF_8));
    }

    /** From the declaration to its closing brace; braces in words and comments are passed over. */
    private static String method(String s, String decl) {
        int at = s.indexOf(decl);
        if (at < 0) return null;
        int depth = 0;
        for (int i = s.indexOf('{', at); i < s.length(); i++) {
            char c = s.charAt(i);
            if (c == '/' && s.charAt(i + 1) == '/') i = s.indexOf('\n', i);
            else if (c == '/' && s.charAt(i + 1) == '*') i = s.indexOf("*/", i) + 1;
            else if (c == '"' || c == '\'') {
                for (i++; s.charAt(i) != c; i++) if (s.charAt(i) == '\\') i++;
            } else if (c == '{') depth++;
            else if (c == '}' && --depth == 0) return s.substring(at, i + 1);
        }
        throw new AssertionError("no end of " + decl);
    }
}
