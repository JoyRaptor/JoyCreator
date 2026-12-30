import com.fadcam.ui.faditor.timeline.DrawnSpan;

import java.nio.file.Files;
import java.nio.file.Paths;

/**
 * STU-4 (Note 9, 12-05): a sound-only project drew no timeline at all (no ruler, playhead or clip) although it had a
 * length and played. The timeline measured itself by the spine alone and gave up when it had no clip. The span rule
 * (DrawnSpan) plus checks on the view that it no longer gives up early.
 */
public class DrawnSpanTest {
    static int pass = 0, fail = 0;
    static void check(boolean ok, String name) { if (ok) pass++; else { fail++; System.out.println("FAIL " + name); } }

    /** The body of one method of the view, from its signature to the first line that closes it at 4 spaces. */
    static String method(String src, String signature) {
        int i = src.indexOf(signature);
        if (i < 0) return "";
        int end = src.indexOf("\n    }\n", i);
        return end < 0 ? src.substring(i) : src.substring(i, end);
    }

    public static void main(String[] a) throws Exception {
        // the rule
        check(DrawnSpan.spanMs(0, 0, 15_000) == 15_000, "sound-only: the span is where the sound ends");
        check(DrawnSpan.spanMs(2, 6_000, 453_000) == 6_000, "with a spine: the spine's length, as before");
        check(DrawnSpan.spanMs(0, 0, 0) == 0, "empty project: nothing");
        check(DrawnSpan.drawsNothing(0, 0), "empty project draws nothing");
        check(!DrawnSpan.drawsNothing(0, 1), "a sound alone is drawn");
        check(!DrawnSpan.drawsNothing(3, 0), "a spine alone is drawn");

        // the view uses it
        String v = new String(Files.readAllBytes(Paths.get(
                "app/src/main/java/com/fadcam/ui/faditor/timeline/EditorTimelineView.java")), "UTF-8").replace("\r\n", "\n");
        String onDraw = method(v, "protected void onDraw(@NonNull Canvas canvas) {");
        check(!onDraw.isEmpty(), "onDraw found");
        check(!onDraw.contains("if (segments.isEmpty() || segRects.isEmpty()) return;"),
                "onDraw no longer stops when there is no picture clip");
        check(onDraw.contains("DrawnSpan.drawsNothing("), "onDraw stops only when there is nothing at all");
        String compute = method(v, "private void computeRects() {");
        int early = compute.indexOf("if (segments.isEmpty()) {");
        int ret = early < 0 ? -1 : compute.indexOf("return;", early);
        int audio = compute.indexOf("computeAudioClipRects();");
        check(audio > 0 && (ret < 0 || ret > audio), "computeRects lays out the sounds even with no picture clip");
        String sounds = method(v, "private void computeAudioClipRects() {");
        check(sounds.contains("audioClipRects.clear();") && sounds.contains("drawnSpanMs() <= 0) return;") && !sounds.contains("segments"),
                "the sounds' rects are laid out over the drawn span");
        check(method(v, "private void drawRuler(Canvas canvas, int viewW) {").contains("drawnSpanMs()"),
                "the ruler covers the drawn span");
        check(!method(v, "private float timeToX(long timeMs) {").contains("if (segRects.isEmpty()) return 0;"),
                "time-to-x works with no picture clip");
        check(!method(v, "private long xToTime(float x) {").contains("if (segments.isEmpty() || segRects.isEmpty()) return 0;"),
                "x-to-time works with no picture clip");

        System.out.println("DrawnSpanTest: " + pass + " passed, " + fail + " failed");
        if (fail > 0) System.exit(1);
    }
}
