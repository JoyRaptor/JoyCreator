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

        // The code, not only the plan: the chunked export's render-cache prune runs after "done" (it ran first,
        // holding the person at 100 percent while it walked every project's parts).
        String src;
        try {
            src = new String(java.nio.file.Files.readAllBytes(java.nio.file.Paths.get(
                    "app/src/main/java/com/fadcam/ui/faditor/export/ExportManager.java")), "UTF-8");
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
        int at = src.indexOf("private void finishChunked(");
        int end = at < 0 ? -1 : src.indexOf("\n    }", at);
        String body = at < 0 || end < 0 ? "" : src.substring(at, end);
        check("the chunked export hands over to the finishing steps before its cache prune (finishChunked prunes "
                        + "nothing itself)", !body.isEmpty() && body.contains("finalizeExportAsync(")
                        && !body.substring(0, body.indexOf("finalizeExportAsync(")).contains("pruneRenderCache("));
        int fin = src.indexOf("private void finalizeExportAsync(");
        String fbody = fin < 0 ? "" : src.substring(fin, src.indexOf("}, \"faditor-loudness-finalize\")", fin));
        int told = fbody.indexOf("listener.onExportCompleted(finalPath, result);");
        int after = fbody.indexOf("afterDone.run()");
        check("the finishing thread runs the after-done work once done is told", told > 0 && after > told);

        // The prune never deletes what a next export (started once done is told) has written since.
        try {
            java.io.File dir = java.nio.file.Files.createTempDirectory("prune").toFile();
            java.io.File kept = new java.io.File(dir, "part_kept.mp4"), old = new java.io.File(dir, "part_old.mp4"),
                    fresh = new java.io.File(dir, "part_new.mp4");
            for (java.io.File f : new java.io.File[]{kept, old, fresh}) java.nio.file.Files.write(f.toPath(), new byte[100]);
            long finished = System.currentTimeMillis() - 10_000;
            kept.setLastModified(finished - 5_000);
            old.setLastModified(finished - 5_000);
            fresh.setLastModified(finished + 5_000);
            long freed = com.fadcam.ui.faditor.export.CachePrune.deleteUnkept(dir,
                    new java.util.HashSet<>(Arrays.asList("part_kept.mp4")), finished);
            check("the prune deletes an old unused part, keeps a used one and one written after done (freed " + freed + ")",
                    freed == 100 && kept.exists() && !old.exists() && fresh.exists());
            long ev = com.fadcam.ui.faditor.export.CachePrune.evict(dir, finished);
            check("evicting a project keeps a part written after done, and so its folder (freed " + ev + ")",
                    ev == 100 && !kept.exists() && fresh.exists() && dir.isDirectory());
            fresh.setLastModified(finished - 1);
            check("an evicted folder with nothing new goes entirely", com.fadcam.ui.faditor.export.CachePrune.evict(dir, finished) == 100
                    && !dir.exists());
        } catch (java.io.IOException e) {
            throw new RuntimeException(e);
        }

        System.out.println(passed + " passed, " + failed + " failed");
        if (failed > 0) System.exit(1);
    }
}
