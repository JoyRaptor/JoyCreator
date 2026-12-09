import java.nio.file.Files;
import java.nio.file.Paths;

/**
 * STU-1o (Note 9 12-09): after removing a transition the editor's total read 00:05 for a 0:06 project until reopened.
 * With clips overlapping at a transition every transition edit changes the length, and no transition path refreshed
 * the total. They all end in resyncPlayerForTransitionChange, so the refresh lives there, before its early return.
 * Source checks. Run: {@code bash tools/jvm-harness/run-transtotal.sh}
 */
public class TransitionTotalTest {
    static int pass = 0, fail = 0;
    static void check(boolean ok, String name) { if (ok) pass++; else { fail++; System.out.println("FAIL " + name); } }

    static String body(String src, String signature) {
        int at = src.indexOf(signature);
        if (at < 0) return "";
        int open = src.indexOf('{', at), depth = 0;
        for (int i = open; i < src.length(); i++) {
            char c = src.charAt(i);
            if (c == '{') depth++;
            else if (c == '}' && --depth == 0) return src.substring(open, i + 1);
        }
        return "";
    }

    public static void main(String[] args) throws Exception {
        String act = new String(Files.readAllBytes(Paths.get(
                "app/src/main/java/com/fadcam/ui/faditor/FaditorEditorActivity.java")), "UTF-8");
        String resync = body(act, "private void resyncPlayerForTransitionChange()");
        int refresh = resync.indexOf("refreshTotalTimeDisplay();");
        int early = resync.indexOf("if (playerManager == null) return;");
        check(refresh >= 0, "the transition resync refreshes the total");
        check(refresh >= 0 && early >= 0 && refresh < early, "before its no-player early return");
        // Every transition path reaches it.
        check(body(act, "private void deleteTransition(int index)").split("resyncPlayerForTransitionChange\\(\\)", -1).length - 1 >= 3,
                "Remove, and its undo and redo");
        check(body(act, "private void addTransitionUndoable(").split("resyncPlayerForTransitionChange\\(\\)", -1).length - 1 >= 3,
                "Add, and its undo and redo");
        check(body(act, "private void setTransitionLength(").contains("resyncPlayerForTransitionChange()"),
                "a dragged length's undo and redo");
        check(body(act, "private void applyTransitionLook(").contains("resyncPlayerForTransitionChange()"),
                "a picker's undo and redo");
        System.out.println("TransitionTotalTest: " + pass + " passed, " + fail + " failed");
        if (fail > 0) System.exit(1);
    }
}
