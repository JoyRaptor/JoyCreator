import java.io.File;
import java.nio.file.Files;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * STU-1o (Note 9, 2026-12-09): after a transition was removed the editor's total read 00:05 while
 * the project is 0:06 (right again after reopening). Clips overlap by a transition's blend, so a
 * transition is length, and nothing on the transition paths refreshed the total.
 *
 * <p>The fix puts the refresh where every transition change already passes: the player resync
 * ({@code resyncPlayerForTransitionChange}, used by add, remove, the pickers and every undo/redo
 * of them) and the length edit ({@code transitionLengthEdit}). This pins both, and that every
 * transition path still reaches one of them, so a new path cannot leave the total stale.</p>
 *
 * <p>Run: {@code bash tools/jvm-harness/run-transtotal.sh}</p>
 */
public class TransitionTotalTest {

    static int pass = 0, fail = 0;

    static void check(boolean ok, String name) {
        if (ok) pass++; else { fail++; System.out.println("FAIL " + name); }
    }

    static String body(String src, String signature) {
        int at = src.indexOf(signature);
        if (at < 0) return "";
        int open = src.indexOf('{', at);
        if (open < 0) return "";
        int depth = 0;
        for (int i = open; i < src.length(); i++) {
            char c = src.charAt(i);
            if (c == '{') depth++;
            else if (c == '}' && --depth == 0) return src.substring(open, i + 1);
        }
        return "";
    }

    /** True when {@code code} refreshes the total before any early return. */
    static boolean refreshesFirst(String code) {
        int r = code.indexOf("refreshTotalTimeDisplay();");
        if (r < 0) return false;
        int ret = code.indexOf("return;");
        return ret < 0 || r < ret;
    }

    public static void main(String[] args) throws Exception {
        String ed = new String(Files.readAllBytes(new File(
                "app/src/main/java/com/fadcam/ui/faditor/FaditorEditorActivity.java").toPath()), "UTF-8");

        String resync = body(ed, "private void resyncPlayerForTransitionChange(");
        check(!resync.isEmpty(), "the transition resync is found");
        check(refreshesFirst(resync),
                "the transition resync refreshes the total, before it can return early (no player yet)");
        String lengthEdit = body(ed, "private void transitionLengthEdit(");
        check(lengthEdit.contains("refreshTotalTimeDisplay();"), "a transition length edit refreshes the total");

        // Every transition path reaches one of the two.
        String[] paths = {
                "private void deleteTransition(",          // remove, and its undo and redo
                "private void addTransitionUndoable(",     // add / replace, and its undo and redo
                "private void applyTransitionLook(",       // picker undo / redo
                "private void setTransitionLength(",       // drag undo / redo
                "private void finishTransitionDrag(",      // the drag itself
                "private void recordTransitionChange(",    // a picker closing
        };
        for (String p : paths) {
            String b = body(ed, p);
            check(!b.isEmpty() && (b.contains("resyncPlayerForTransitionChange()")
                            || b.contains("transitionLengthEdit(")
                            || b.contains("applyTransitionLook(")
                            || b.contains("setTransitionLength(")),
                    p.replace("private void ", "").replace("(", "") + " reaches a refresh of the total");
        }
        // Removing a transition: its undo AND redo both resync (so both refresh).
        String del = body(ed, "private void deleteTransition(");
        Matcher m = Pattern.compile("resyncPlayerForTransitionChange\\(\\)").matcher(del);
        int n = 0;
        while (m.find()) n++;
        check(n >= 3, "removing a transition, its undo and its redo all refresh (" + n + " resyncs)");

        System.out.println("TransitionTotalTest: " + pass + " passed, " + fail + " failed");
        if (fail > 0) System.exit(1);
    }
}
