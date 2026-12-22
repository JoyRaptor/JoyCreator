import com.fadcam.ui.library.LibraryItem;
import com.fadcam.ui.library.LibraryKind;
import com.fadcam.ui.library.LibraryShelf;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * LIB-x2: a new export shows in the Library at once and never leaves the screen and comes back. Run by
 * tools/jvm-harness/run-libraryshelf.sh. The CONTROL is the old way (the first pass carried only the app's own
 * items; nothing knew of an export until a folder walk found it): its checks must fail.
 */
public class LibraryShelfTest {

    private static int pass, fail, controlFail;
    private static boolean control;

    private static void check(boolean ok, String what) {
        if (control) { if (!ok) controlFail++; return; }
        if (ok) pass++; else { fail++; System.out.println("FAIL: " + what); }
    }

    /** The two ways of painting a Library read. */
    interface Paint {
        List<LibraryItem> first(List<LibraryItem> app, long now);
        List<LibraryItem> full(List<LibraryItem> app, List<LibraryItem> outside, long now);
        void arrived(LibraryItem it, long now);
    }

    static final class NewWay implements Paint {
        final LibraryShelf s = new LibraryShelf();
        public List<LibraryItem> first(List<LibraryItem> app, long now) { return s.firstPass(app, now); }
        public List<LibraryItem> full(List<LibraryItem> app, List<LibraryItem> o, long now) { return s.fullPass(app, o, now); }
        public void arrived(LibraryItem it, long now) { s.arrived(it, now); }
    }

    static final class OldWay implements Paint {
        public List<LibraryItem> first(List<LibraryItem> app, long now) { return new ArrayList<>(app); }
        public List<LibraryItem> full(List<LibraryItem> app, List<LibraryItem> o, long now) {
            List<LibraryItem> out = new ArrayList<>(app); out.addAll(o); return out;
        }
        public void arrived(LibraryItem it, long now) { }
    }

    static LibraryItem item(String key) {
        return new LibraryItem(key, LibraryKind.EXPORTS, key, 1L, 1L, false);
    }

    static int count(List<LibraryItem> l, String key) {
        int n = 0;
        for (LibraryItem i : l) if (i.key.equals(key)) n++;
        return n;
    }

    public static void main(String[] a) {
        run(new NewWay());
        control = true;
        run(new OldWay());
        control = false;
        // The shelf's own bookkeeping.
        LibraryShelf s = new LibraryShelf();
        final int[] told = {0};
        s.addListener(it -> told[0]++);
        s.arrived(item("folder:Exports/a.mp4"), 0);
        check(told[0] == 1, "an open Library is told of a finished export");
        s.fullPass(new ArrayList<>(), Arrays.asList(item("folder:Exports/a.mp4")), 10);
        check(s.waiting().isEmpty(), "a file the folder read found stops waiting");
        // LIB-v5: a renamed or moved file swaps its card at once: never the old name and the new one, never neither
        s.replaced("folder:Exports/a.mp4", item("folder:Keep/a.mp4"), 20);
        List<LibraryItem> quick = s.firstPass(new ArrayList<>(), 21);
        check(count(quick, "folder:Exports/a.mp4") == 0 && count(quick, "folder:Keep/a.mp4") == 1,
                "after a move the quick pass shows the file once, where it is now");
        System.out.println("library shelf: " + pass + " passed, " + fail + " failed; control (old way) failed "
                + controlFail + " of its checks");
        if (fail > 0 || controlFail == 0) System.exit(1);
    }

    static void run(Paint p) {
        List<LibraryItem> app = Arrays.asList(item("project:1"), item("drawing:2"));
        List<LibraryItem> folder = new ArrayList<>(Arrays.asList(item("folder:Exports/old.mp4")));
        String fresh = "folder:Exports/new.mp4";

        // A first read: both passes.
        p.first(app, 0);
        p.full(app, folder, 100);

        // 1. The next read's quick pass keeps the folder's files (the vanish half of the flicker).
        List<LibraryItem> again = p.first(app, 1_000);
        check(count(again, "folder:Exports/old.mp4") == 1, "a folder file stays on screen through the quick pass");

        // 2. An export finishes; the Library paints before any folder walk has seen the file.
        p.arrived(item(fresh), 2_000);
        List<LibraryItem> quick = p.first(app, 2_100);
        check(count(quick, fresh) == 1, "a just-finished export shows on the quick pass, before the folder walk");

        // 3. The walk lands but its cached listing does not have the file yet: it stays.
        List<LibraryItem> lagging = p.full(app, folder, 2_600);
        check(count(lagging, fresh) == 1, "the export stays when a folder read has not caught up with it");

        // 4. The walk finds it: one card, never two.
        List<LibraryItem> withIt = new ArrayList<>(folder);
        withIt.add(item(fresh));
        List<LibraryItem> found = p.full(app, withIt, 3_000);
        check(count(found, fresh) == 1, "once the folder read finds the export it is one card");

        // 5. No paint in the whole sequence ever showed fewer cards than the one before it.
        int[] sizes = {again.size(), quick.size(), lagging.size(), found.size(), p.first(app, 4_000).size()};
        boolean neverDrops = true;
        for (int i = 1; i < sizes.length; i++) neverDrops &= sizes[i] >= sizes[i - 1];
        check(neverDrops, "the card count never drops while nothing was removed " + Arrays.toString(sizes));

        // 6. A reported file that never reaches the folder (deleted, failed) is let go in the end.
        Paint q = p instanceof NewWay ? new NewWay() : new OldWay();
        q.arrived(item("folder:Exports/gone.mp4"), 0);
        boolean shownAtFirst = count(q.full(app, folder, 1_000), "folder:Exports/gone.mp4") == 1;
        boolean goneLater = count(q.full(app, folder, LibraryShelf.NEWS_KEEP_MS + 1_000), "folder:Exports/gone.mp4") == 0;
        check(shownAtFirst && goneLater, "a reported file the folder never gets is shown, then let go");
        if (p instanceof NewWay) exportWords();
    }

    /** JBO-12: the export notice's first button says what a tap does ("Watch" stood on a Photoshop file). */
    private static void exportWords() {
        String[][] want = {{"a.jpg", "LOOK"}, {"a.mp4", "WATCH"}, {"a.m4a", "PLAY"}, {"a.psd", "OPEN"}, {"a.svg", "OPEN"}};
        for (String[] w : want) {
            LibraryItem it = item("folder:Exports/" + w[0]);
            it.fileKind = com.fadcam.joyfolder.FileKind.of(w[0]);
            check(it.exportVerb().name().equals(w[1]), w[0] + " offers " + it.exportVerb() + ", wanted " + w[1]);
        }
    }
}
