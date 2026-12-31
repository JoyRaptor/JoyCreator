import com.fadcam.ui.faditor.AddImageChoice;
import com.fadcam.ui.faditor.undo.OneStepInsert;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/** Getting pictures in: one "Add image" with three ways, and several shared files are one undo step. */
public final class AddImageTest {
    static int failed = 0;
    static void check(boolean ok, String what) {
        if (!ok) { failed++; System.out.println("FAIL " + what); } else System.out.println("ok   " + what);
    }

    /** A pretend undo stack: records are steps; a merge request folds the next record into the top step. */
    static final class Stack implements OneStepInsert.History {
        final List<List<String>> steps = new ArrayList<>();
        boolean merge;
        int version;
        @Override public int version() { return version; }
        @Override public void mergeNextIntoTop() { merge = true; }
        @Override public void clearMergeNextIntoTop() { merge = false; }
        void record(String what) {
            version++;
            if (merge && !steps.isEmpty()) steps.get(steps.size() - 1).add(what);
            else steps.add(new ArrayList<>(Arrays.asList(what)));
            merge = false;
        }
    }

    public static void main(String[] args) {
        check(Arrays.asList(AddImageChoice.values()).equals(Arrays.asList(
                AddImageChoice.LIBRARY, AddImageChoice.GENERATE, AddImageChoice.PAINT, AddImageChoice.PASTE, AddImageChoice.FILES)),
                "Library (STU-w-imagepick), Generate, Paint on this frame in JoyBrush (DOOR-4), Paste, Files");

        Stack s = new Stack();
        s.record("earlier edit");
        OneStepInsert.run(Arrays.asList("a", "b", "c"), s, s::record);
        check(s.steps.size() == 2 && s.steps.get(1).equals(Arrays.asList("a", "b", "c")),
                "three shared files are one step, apart from the earlier edit");
        check(!s.merge, "nothing left armed");

        s = new Stack();
        s.record("earlier edit");
        Stack f = s;
        OneStepInsert.run(Arrays.asList("broken", "b", "c"), s, item -> { if (!item.equals("broken")) f.record(item); });
        check(s.steps.size() == 2 && s.steps.get(1).equals(Arrays.asList("b", "c")),
                "a first file that fails never folds the others into an earlier edit");

        s = new Stack();
        s.record("earlier edit");
        Stack g = s;
        OneStepInsert.run(Arrays.asList("a", "broken"), s, item -> { if (!item.equals("broken")) g.record(item); });
        g.record("later edit");
        check(g.steps.size() == 3, "a failing last file leaves no merge armed for a later edit");

        System.out.println(failed == 0 ? "ALL PASS" : failed + " FAILED");
        System.exit(failed == 0 ? 0 : 1);
    }
}
