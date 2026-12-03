import com.fadcam.ui.faditor.ai.joybot.LibraryTagIndex;
import com.fadcam.ui.faditor.ai.joybot.LibraryTagIndex.*;

import java.util.*;

/** Library-wide B-roll index (BOT-4 M8): what gets tagged next, what is cached, what is searched. */
public class LibraryTagIndexTest {
    static int fails;
    static void check(String what, boolean ok) {
        if (!ok) { fails++; System.out.println("FAIL " + what); }
    }
    static Candidate c(String key, long size, long mod, boolean video) {
        return new Candidate(key, key, size, mod, video);
    }
    static Entry e(String key, long size, long mod, String tags, String desc) {
        return new Entry(key, size, mod, Arrays.asList(tags.split(",")), desc, 1L);
    }

    public static void main(String[] a) {
        Map<String, Entry> idx = new HashMap<>();
        idx.put("a", e("a", 10, 100, "beach,sea", "waves on a beach"));
        idx.put("b", e("b", 20, 200, "dog", "a dog in a park"));
        List<Candidate> all = Arrays.asList(
                c("a", 10, 100, false),     // cached
                c("b", 21, 200, false),     // replaced: size changed
                c("c", 5, 300, false),      // new, newest
                c("d", 5, 50, true));       // new, older

        check("fresh when same size and time", LibraryTagIndex.fresh(all.get(0), idx.get("a")));
        check("stale when size changed", !LibraryTagIndex.fresh(all.get(1), idx.get("b")));
        check("untagged is not fresh", !LibraryTagIndex.fresh(all.get(2), null));
        check("empty entry is not fresh", !LibraryTagIndex.fresh(all.get(0), e("a", 10, 100, "", "")));

        List<Candidate> p = LibraryTagIndex.plan(all, idx, 10, false);
        check("plan skips cached", p.size() == 3);
        check("plan newest first", p.get(0).key.equals("c") && p.get(1).key.equals("b") && p.get(2).key.equals("d"));
        check("plan caps the batch", LibraryTagIndex.plan(all, idx, 2, false).size() == 2);
        check("force re-plans cached", LibraryTagIndex.plan(all, idx, 10, true).size() == 4);
        check("plan with max 0 is empty", LibraryTagIndex.plan(all, idx, 0, false).isEmpty());

        Candidate font = new Candidate("f", "f", 1, 1, false, true);
        check("fonts are never tagged", LibraryTagIndex.plan(Arrays.asList(font), idx, 5, false).isEmpty());

        Set<String> gone = LibraryTagIndex.gone(Arrays.asList(all.get(0)), idx);
        check("entries of removed files are pruned", gone.size() == 1 && gone.contains("b"));

        Counts n = LibraryTagIndex.count(all, idx);
        check("counts", n.total == 4 && n.tagged == 1 && n.waiting == 3);

        List<Hit> h = LibraryTagIndex.search("beach waves", all, idx, 5);
        check("search finds by tag and description", h.size() == 1 && h.get(0).key.equals("a"));
        check("search ignores stale tags", LibraryTagIndex.search("dog", all, idx, 5).isEmpty());
        check("search is case blind", LibraryTagIndex.search("BEACH", all, idx, 5).size() == 1);
        check("blank search is empty", LibraryTagIndex.search("  ", all, idx, 5).isEmpty());
        idx.put("c", e("c", 5, 300, "beach,sunset", "a sunset over the sea"));
        List<Hit> two = LibraryTagIndex.search("beach sunset", all, idx, 5);
        check("more matched words rank higher", two.size() == 2 && two.get(0).key.equals("c"));
        check("search honours limit", LibraryTagIndex.search("beach", all, idx, 1).size() == 1);

        // rate limits
        check("free models: small batch", LibraryTagIndex.batchSize(true) < LibraryTagIndex.batchSize(false));
        check("free models: gap between calls", LibraryTagIndex.gapMs(true) >= 3000 && LibraryTagIndex.gapMs(false) == 0);
        long t = 1_000_000L;
        long c1 = LibraryTagIndex.cooldownUntil(t, 1);
        long c2 = LibraryTagIndex.cooldownUntil(t, 2);
        long c9 = LibraryTagIndex.cooldownUntil(t, 9);
        check("slow-down waits", c1 > t);
        check("repeat slow-downs wait longer", c2 > c1);
        check("wait is capped", c9 - t <= 30 * 60_000L);
        check("cooling down blocks a run", !LibraryTagIndex.mayRun(t + 1000, c1));
        check("after cooldown a run may start", LibraryTagIndex.mayRun(c1, c1));
        check("no cooldown means go", LibraryTagIndex.mayRun(t, 0));
        check("wait text is plain", LibraryTagIndex.waitText(t, c1).contains("minute")
                || LibraryTagIndex.waitText(t, c1).contains("second"));

        System.out.println(fails == 0 ? "LibraryTagIndexTest: all passed" : "LibraryTagIndexTest: " + fails + " FAILED");
        if (fails != 0) System.exit(1);
    }
}
