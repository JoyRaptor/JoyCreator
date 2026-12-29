import com.fadcam.ui.library.Find;
import com.fadcam.ui.library.LibraryFilter;
import com.fadcam.ui.library.LibraryItem;
import com.fadcam.ui.library.LibraryKind;

import java.lang.management.ManagementFactory;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/**
 * A very full Library (5,000 things): what one typed letter, one press on Name order and one press on a chip cost. No
 * clock is trusted by itself: each is measured in processor time against reading every name once on the same machine,
 * so a busy or slow computer gives the same answer. The answers themselves are compared with the plain way.
 */
public final class LibraryFullTest {
    private static int failed;
    private static final int N = 5000;

    public static void main(String[] a) {
        List<LibraryItem> all = new ArrayList<>();
        String[] what = {"Beach day", "Café Müller", "Garden tour", "Birthday candles", "Harbour at night", "Piano lesson"};
        LibraryKind[] kinds = {LibraryKind.RECORDINGS, LibraryKind.PHOTOS, LibraryKind.PROJECTS, LibraryKind.DRAWINGS};
        for (int i = 0; i < N; i++) {
            LibraryItem it = new LibraryItem("k" + i, kinds[i % 4], what[i * 7 % 6] + " " + (i * 7919 % N), 1_700_000_000_000L + i * 60_000L, i, false);
            it.fileName = it.name.replace(' ', '_') + ".mp4";
            if (it.kind == LibraryKind.PROJECTS) { it.searchAlias = "Untitled " + i; it.tags = Arrays.asList("holiday", "Été " + i % 9); }
            all.add(it);
        }
        long unit = Long.MAX_VALUE;
        for (int r = 0; r < 9; r++) unit = Math.min(unit, cost(() -> { for (LibraryItem it : all) Find.fold(it.name); }));

        LibraryFilter f = new LibraryFilter();
        // Everything the screen asks of the filter for one letter.
        String[] typed = {"g", "ga", "gar", "gard", "garde", "garden", "garden 4", "zzzz", "hol", "ete 3"};
        f.setQuery("x"); screen(f, all);   // the first letter may read every name once
        long worst = 0;
        for (String q : typed) {
            long best = Long.MAX_VALUE;
            for (int r = 0; r < 7; r++) best = Math.min(best, cost(() -> { f.setQuery(q); screen(f, all); }));
            worst = Math.max(worst, best);
        }
        under("one more letter in the search", worst, unit, 6.0);

        f.setQuery("");
        long name = Long.MAX_VALUE;
        for (int r = 0; r < 7; r++) name = Math.min(name, cost(() -> { f.setSort(LibraryFilter.Sort.NAME); f.apply(all); }));
        under("putting them in name order", name, unit, 12.0);

        // The same answers as reading every word afresh.
        for (String q : typed) {
            f.setQuery(q);
            f.setSort(LibraryFilter.Sort.NAME);
            List<String> got = keys(f.apply(all));
            LibraryFilter g = new LibraryFilter();
            g.setQuery(q);
            g.setSort(LibraryFilter.Sort.NAME);
            List<LibraryItem> fresh = new ArrayList<>();
            for (LibraryItem it : all) fresh.add(again(it));
            check("the same things for \"" + q + "\", in the same order (" + got.size() + ")", got.equals(keys(g.apply(fresh))));
        }
        // What a card is found by may change after it was read: a tag added, a name learned.
        LibraryItem one = all.get(2);
        f.setQuery("grandma");
        check("not found before it is tagged", !f.found(one));
        one.tags = Collections.singletonList("Grandma");
        check("found by a tag added since", f.found(one));
        one.tags = Collections.emptyList();
        check("not found once the tag is gone", !f.found(one));
        one.searchAlias = "Grandma's house";
        check("found by another name learned since", f.found(one));
        one.searchAlias = null; one.parentName = "For Grandma";
        check("found by its project's name learned since", f.found(one));
        one.parentName = null; one.fileName = "grandma.mp4";
        check("found by its file's name learned since", f.found(one));
        System.out.println(failed == 0 ? "LibraryFullTest: all passed" : "LibraryFullTest: " + failed + " FAILED");
        if (failed > 0) System.exit(1);
    }

    private static void screen(LibraryFilter f, List<LibraryItem> all) {
        f.look(all); f.apply(all); f.counts(all); f.allCount(all); f.tagCounts(all);
    }

    private static LibraryItem again(LibraryItem o) {
        LibraryItem c = new LibraryItem(o.key, o.kind, o.name, o.modified, o.size, o.sharedIn);
        c.fileName = o.fileName; c.searchAlias = o.searchAlias; c.tags = o.tags;
        return c;
    }

    private static List<String> keys(List<LibraryItem> l) {
        List<String> out = new ArrayList<>();
        for (LibraryItem it : l) out.add(it.key);
        return out;
    }

    private static long cost(Runnable r) {
        java.lang.management.ThreadMXBean t = ManagementFactory.getThreadMXBean();
        long at = t.getCurrentThreadCpuTime();
        r.run();
        // Windows counts processor time in steps of about 16 ms, so short work is repeated until it can be read.
        int n = 1;
        long used = t.getCurrentThreadCpuTime() - at;
        while (used < 60_000_000L && n < 4000) { r.run(); n++; used = t.getCurrentThreadCpuTime() - at; }
        return used / n;
    }

    private static void under(String what, long got, long unit, double times) {
        double x = got / (double) Math.max(1, unit);
        check(String.format("%s: %.1f ms, %.1f times reading every name once (at most %.0f)", what, got / 1e6, x, times), x <= times);
    }

    private static void check(String what, boolean ok) {
        System.out.println((ok ? "PASS " : "FAIL ") + what);
        if (!ok) failed++;
    }
}
