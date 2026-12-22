import com.fadcam.ui.player.edit.EditStack;
import com.fadcam.ui.player.edit.RenderCache;
import com.fadcam.ui.player.edit.SpaceCheck;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.util.Collections;
import java.util.HashMap;
import java.util.Map;

/**
 * PTK-r (owner 12-18): quick edits are a recipe on the original, not a copy per tweak. The recipe keeps undo, redo
 * and a way back; heavy steps bake into ONE cached render per source under a size budget that evicts the least
 * recently used; a real file is written only on Export / Save as new, and never when it would leave the phone
 * nearly full. Before 12-18 none of these classes existed.
 */
public final class RecipeEditTest {
    private static int passed, failed;

    public static void main(String[] args) throws Exception {
        stack();
        stackFile();
        twentyTweaksOneFile();
        budgetEvicts();
        budgetSize();
        space();
        System.out.println("RecipeEditTest: " + passed + " passed, " + failed + " failed");
        if (failed > 0) System.exit(1);
    }

    static EditStack.Step step(String id, double v) {
        Map<String, Double> m = new HashMap<>();
        m.put("amount", v);
        return new EditStack.Step(id, m, 1.5);
    }

    static void stack() {
        EditStack s = new EditStack();
        String k = "Videos/holiday.mp4";
        check(!s.edited(k) && s.steps(k).isEmpty(), "a file with no recipe is not edited");
        s.add(k, step("look_bw", 100), 1);
        s.add(k, step("turn_right", 0), 2);
        s.add(k, step("cut_before", 0), 3);
        check(s.edited(k) && s.steps(k).size() == 3, "three edits are three steps of one recipe");
        check(s.undo(k) && s.steps(k).size() == 2, "undo walks one step back");
        check(s.canRedo(k) && s.redo(k) && s.steps(k).size() == 3, "redo walks it forward again");
        s.undo(k);
        s.add(k, step("look_warm", 40), 4);
        check(s.steps(k).size() == 3 && "look_warm".equals(s.steps(k).get(2).id) && !s.canRedo(k),
                "a new edit after undo replaces the undone step (no redo of the old one)");
        String before = s.fingerprint(k);
        s.revert(k);
        check(!s.edited(k) && s.steps(k).isEmpty(), "revert to original: no steps play");
        check(s.canRedo(k), "revert is itself undoable (redo brings the edits back)");
        while (s.redo(k)) { }
        check(before.equals(s.fingerprint(k)), "after redoing everything the recipe is the same one: " + s.fingerprint(k));
        check(!s.fingerprint(k).equals(new EditStack().fingerprint(k)), "an edited recipe has its own fingerprint");
        EditStack t = new EditStack();
        t.add(k, step("look_bw", 100), 1);
        t.add(k, step("turn_right", 0), 2);
        EditStack u = new EditStack();
        u.add(k, step("look_bw", 100), 1);
        u.add(k, step("turn_right", 0), 2);
        check(t.fingerprint(k).equals(u.fingerprint(k)), "the same steps make the same fingerprint");
        check(t.fingerprint(k, 1).equals(u.fingerprint(k, 1)) && !t.fingerprint(k, 1).equals(t.fingerprint(k)),
                "a part of the recipe has its own fingerprint (the cache knows which prefix it holds)");
        s.renamed(k, "Videos/beach.mp4");
        check(!s.edited(k) && s.edited("Videos/beach.mp4"), "a renamed file keeps its recipe");
        s.forget("Videos/beach.mp4");
        check(!s.edited("Videos/beach.mp4"), "a forgotten file has no recipe");
    }

    static void stackFile() {
        EditStack s = new EditStack();
        s.add("a.mp4", step("look_bw", 70), 10);
        s.add("a.mp4", step("speed", 2), 11);
        s.undo("a.mp4");
        s.add("uri:content://x/1", step("crop_tall", 0), 12);
        EditStack r = EditStack.parse(s.toJson());
        check(r.steps("a.mp4").size() == 1 && r.canRedo("a.mp4"), "the recipe file keeps steps and the redo");
        check(r.steps("a.mp4").get(0).values.get("amount") == 70.0 && r.steps("a.mp4").get(0).playheadS == 1.5,
                "a step keeps its slider values and playhead");
        check(r.fingerprint("a.mp4").equals(s.fingerprint("a.mp4")), "the fingerprint survives a save");
        check(r.edited("uri:content://x/1"), "a file outside the folder keeps its recipe too");
        check(!EditStack.parse("{broken").edited("a.mp4") && !EditStack.parse(null).edited("a.mp4"),
                "a damaged or missing file reads as no recipes, never a crash");
        // PTK-16/19: a step can hold a chosen file or words (music, a title), and a step without them reads as before
        java.util.Map<String, String> tx = new java.util.HashMap<>();
        tx.put("file", "content://music/1");
        tx.put("name", "a \"song\"; b=c.mp3");
        EditStack m = new EditStack();
        m.add("a.mp4", new EditStack.Step("music", null, tx, 0), 1);
        EditStack m2 = EditStack.parse(m.toJson());
        check(tx.equals(m2.steps("a.mp4").get(0).texts), "a step keeps its file and words, quotes and all");
        check(m2.fingerprint("a.mp4").equals(m.fingerprint("a.mp4")), "and its fingerprint");
        tx.put("file", "content://music/2");
        EditStack m3 = new EditStack();
        m3.add("a.mp4", new EditStack.Step("music", null, tx, 0), 1);
        check(!m3.fingerprint("a.mp4").equals(m.fingerprint("a.mp4")), "another song is another render");
        check(EditStack.fingerprintOf(java.util.Collections.singletonList(step("look_bw", 100)))
                .equals(EditStack.fingerprintOf(java.util.Collections.singletonList(new EditStack.Step("look_bw", step("look_bw", 100).values, null, 1.5)))),
                "a step without words keeps the fingerprint it had: old renders stay good");
        check(s.toJson().contains("\n"), "the recipe file is readable (one step to a line)");
    }

    static File made(File dir, String name, int bytes) throws IOException {
        File f = new File(dir, name);
        try (FileOutputStream o = new FileOutputStream(f)) { o.write(new byte[bytes]); }
        return f;
    }

    static int filesFor(File dir, String ext) {
        int n = 0;
        File[] all = dir.listFiles();
        if (all != null) for (File f : all) if (f.getName().endsWith(ext)) n++;
        return n;
    }

    static void twentyTweaksOneFile() throws IOException {
        File root = Files.createTempDirectory("ptk-cache").toFile();
        File work = new File(root, "work");
        work.mkdirs();
        RenderCache c = new RenderCache(new File(root, "render"));
        EditStack s = new EditStack();
        String k = "Videos/holiday.mp4";
        long budget = 1L << 30;
        for (int i = 0; i < 20; i++) {
            s.add(k, step("look_warm", i), i);
            c.put(k, s.fingerprint(k), made(work, "edit-" + i + ".mp4", 1000 + i), i, budget);
        }
        check(filesFor(new File(root, "render"), ".mp4") == 1, "20 tweaks leave one cached file for the source: "
                + filesFor(new File(root, "render"), ".mp4"));
        check(filesFor(work, ".mp4") == 0, "each render is moved into the cache, never left behind");
        File got = c.get(k, s.fingerprint(k), 30);
        check(got != null && got.length() == 1019, "the cache gives back the newest render");
        check(c.get(k, s.fingerprint(k, 19), 31) == null, "an older recipe is not served from it");
        s.add("Videos/other.mp4", step("look_bw", 100), 40);
        c.put("Videos/other.mp4", s.fingerprint("Videos/other.mp4"), made(work, "o.mp4", 500), 40, budget);
        check(filesFor(new File(root, "render"), ".mp4") == 2, "two edited sources: two files");
        RenderCache again = new RenderCache(new File(root, "render"));
        check(again.get(k, s.fingerprint(k), 50) != null, "the cache remembers its files after a restart");
        check(again.bytes() == 1019 + 500, "it knows how big it is: " + again.bytes());
        again.forget(k);
        check(again.get(k, s.fingerprint(k), 51) == null && filesFor(new File(root, "render"), ".mp4") == 1,
                "forgetting a source (revert) removes its file");
        again.clear();
        check(filesFor(new File(root, "render"), ".mp4") == 0 && again.bytes() == 0, "Clear edit cache empties it");
    }

    static void budgetEvicts() throws IOException {
        File root = Files.createTempDirectory("ptk-budget").toFile();
        RenderCache c = new RenderCache(new File(root, "render"));
        long budget = 2500;
        c.put("a", "fa", made(root, "a.mp4", 1000), 1, budget);
        c.put("b", "fb", made(root, "b.mp4", 1000), 2, budget);
        c.get("a", "fa", 3);   // a was watched since: b is now the least recently used
        c.put("c", "fc", made(root, "c.mp4", 1000), 4, budget);
        check(c.bytes() <= budget, "the cache stays under its budget: " + c.bytes());
        check(c.get("b", "fb", 5) == null, "the least recently used render went");
        check(c.get("a", "fa", 6) != null && c.get("c", "fc", 7) != null, "the recent ones stay");
        c.put("d", "fd", made(root, "d.mp4", 4000), 8, budget);
        check(c.get("d", "fd", 9) != null, "a render bigger than the budget is still kept while it plays");
        check(c.get("a", "fa", 10) == null && c.get("c", "fc", 10) == null, "and everything else made room for it");
    }

    static void budgetSize() {
        long gb = 1L << 30;
        check(RenderCache.budget(100 * gb) == 2 * gb, "lots of room: 2 GB at most");
        check(RenderCache.budget(10 * gb) == 10 * gb / 20, "little room: 5% of what is free");
        check(RenderCache.budget(0) == 0, "no room: no budget");
    }

    static void space() {
        long gb = 1L << 30, mb = 1L << 20;
        check(SpaceCheck.refusal(20 * gb, 300 * mb) == null, "plenty of room: the export goes ahead");
        String r = SpaceCheck.refusal(2 * gb + 100 * mb, 300 * mb);
        check(r != null && r.contains("300 MB") && r.toLowerCase().contains("free"),
                "an export that would leave under 2 GB is refused, with the size in plain words: " + r);
        check(SpaceCheck.refusal(gb, 10 * mb) != null, "under 2 GB free already: refused");
        check(SpaceCheck.size(1536 * mb).equals("1.5 GB") && SpaceCheck.size(300 * mb).equals("300 MB")
                && SpaceCheck.size(900 * 1024).equals("1 MB"), "sizes read plainly");
        check(SpaceCheck.refusal(-1, 300 * mb) == null, "free space unknown: never block on a guess");
    }

    static void check(boolean ok, String what) {
        if (ok) { passed++; System.out.println("PASS " + what); }
        else { failed++; System.out.println("FAIL " + what); }
    }
}
