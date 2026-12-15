import com.fadcam.ui.faditor.export.FinishingSteps;

import java.util.Arrays;
import java.util.List;

/**
 * STU-8k: after the encoder, each finishing step has its own line and "done" is told before the
 * cache is pruned (the owner's report: it sat at 100 percent with no words and felt hung).
 */
public class FinishingStepsTest {
    static int passed = 0, failed = 0;

    static void check(String n, boolean ok) {
        if (ok) passed++; else { failed++; System.out.println("FAIL " + n); }
    }

    static List<String> plan(boolean loud, boolean clean, boolean chunked, boolean copy) {
        return FinishingSteps.plan(loud, clean, chunked, copy);
    }

    public static void main(String[] a) {
        // The old order, for the record: no step had a line of its own, and pruning ran BEFORE done.
        System.out.println("OLD order, every export: Finalizing (one line) -> [loudness] -> [copy] -> prune -> done");

        boolean[] bs = {false, true};
        int n = 0, bad = 0;
        for (boolean loud : bs) for (boolean clean : bs) for (boolean chunked : bs) for (boolean copy : bs) {
            List<String> p = plan(loud, clean, chunked, copy);
            n++;
            System.out.println("loud=" + loud + " clean=" + clean + " chunked=" + chunked + " copy=" + copy + " -> " + p);
            int done = p.indexOf(FinishingSteps.DONE), prune = p.indexOf(FinishingSteps.PRUNE);
            if (done < 0 || prune < 0 || done >= prune) bad++;
            if (prune != p.size() - 1 || done != p.size() - 2) bad++;
            if (p.contains(FinishingSteps.JOIN) != chunked) bad++;
            if (p.contains(FinishingSteps.SAVE) != copy) bad++;
            if (p.contains(FinishingSteps.CLEAN) != clean) bad++;
            if (p.contains(FinishingSteps.LOUDNESS) != (loud && !clean)) bad++;
            // join first, then the sound passes, then saving
            if (chunked && p.indexOf(FinishingSteps.JOIN) != 0) bad++;
            if (copy && p.indexOf(FinishingSteps.SAVE) != p.size() - 3) bad++;
            // no step twice
            if (new java.util.HashSet<>(p).size() != p.size()) bad++;
        }
        check("all " + n + " mixes: done before prune, both last; steps present only when they run (" + bad + " bad)", bad == 0);

        check("nothing on: just done, prune", plan(false, false, false, false).equals(Arrays.asList("done", "prune")));
        check("everything on: join, clean, save, done, prune",
                plan(true, true, true, true).equals(Arrays.asList("join", "clean", "save", "done", "prune")));
        check("loudness only: loudness, done, prune", plan(true, false, false, false).equals(Arrays.asList("loudness", "done", "prune")));
        check("clean and loudness together: one sound step (the same three passes)",
                plan(true, true, false, false).equals(Arrays.asList("clean", "done", "prune")));
        check("chunked with a folder copy: join, save, done, prune",
                plan(false, false, true, true).equals(Arrays.asList("join", "save", "done", "prune")));

        check("the sound steps run three passes", FinishingSteps.LOUDNESS_PASSES == 3);
        check("the progress mark is not a real item count", FinishingSteps.isMark(FinishingSteps.ITEMS_MARK)
                && !FinishingSteps.isMark(-1) && !FinishingSteps.isMark(0) && !FinishingSteps.isMark(7));

        System.out.println(passed + " passed, " + failed + " failed");
        if (failed > 0) System.exit(1);
    }
}
