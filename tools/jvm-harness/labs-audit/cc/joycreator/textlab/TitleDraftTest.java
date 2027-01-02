package cc.joycreator.textlab;

import java.io.File;
import java.nio.file.Files;
import java.util.HashSet;
import java.util.Set;

/** STU-TITLEDRAFT: what becomes of changes to a Studio title's look that were not used, with the REAL TlTitleDraft and TlDraft. */
public final class TitleDraftTest {
    private static int failed;
    private static final long DAY = 24L * 60 * 60 * 1000;

    private static void check(String what, boolean ok) {
        System.out.println((ok ? "ok   " : "FAIL ") + what);
        if (!ok) failed++;
    }

    private static TlDraft draft(String look, String savedLook, String savedWords, boolean used) {
        TlDraft d = new TlDraft(look, savedWords, savedLook, savedWords, null, "Dust", null);
        d.used = used;
        return d;
    }

    public static void main(String[] a) throws Exception {
        check("a place", "p1_t-1".equals(TlTitleDraft.place("p1", "t-1")));
        check("no way out of the folder", TlTitleDraft.place("../x", "t") == null && TlTitleDraft.place("p", "a/b") == null && TlTitleDraft.place(null, "t") == null);

        String was = "{\"s\":1,\"p\":{\"a\":2,\"b\":[1,2]}}", written = "{\"p\":{\"b\":[1.0,2],\"a\":2.0},\"s\":1}", other = "{\"s\":3,\"p\":{\"a\":2,\"b\":[1,2]}}";
        check("the same look after a save", TlTitleDraft.same(was, written));
        check("another number", !TlTitleDraft.same(was, other));
        check("one part more", !TlTitleDraft.same(was, "{\"s\":1,\"p\":{\"a\":2,\"b\":[1,2]},\"x\":0}"));

        TlDraft d = draft(other, was, "HI", false);
        check("offered", TlTitleDraft.found(d, written, "HI") == TlTitleDraft.Found.OFFER);
        check("the look changed since: offered, and said", TlTitleDraft.found(d, "{\"s\":9}", "HI") == TlTitleDraft.Found.OFFER_TITLE_CHANGED);
        check("the words changed since: offered, and said", TlTitleDraft.found(d, was, "HO") == TlTitleDraft.Found.OFFER_TITLE_CHANGED);
        TlDraft u = TlDraft.parse(draft(other, was, "HI", true).toJson());
        check("used is kept in the file", u != null && u.used && !TlDraft.parse(d.toJson()).used);
        check("used and saved: not offered", TlTitleDraft.found(u, other, "HI") == TlTitleDraft.Found.IN_THE_TITLE);
        check("used, and the app ended before Studio saved: offered", TlTitleDraft.found(u, written, "HI") == TlTitleDraft.Found.OFFER);

        File files = Files.createTempDirectory("tltitle").toFile();
        File one = TlTitleDraft.file(files, "p1_t1"), two = TlTitleDraft.file(files, "p2_t1"), room = TlDraft.file(files);
        TlDraft.write(room, d.toJson());
        TlDraft.write(one, d.toJson());
        TlDraft.write(two, d.toJson());
        TlTitleDraft.saved(files, "p1_t1");
        check("a save takes no draft that was not used", one.isFile());
        TlDraft.delete(one);
        TlDraft.write(one, u.toJson());
        TlTitleDraft.saved(files, "p1_t1");
        check("a save takes the used one, and no other", !one.exists() && two.isFile() && room.isFile());

        Set<String> on = new HashSet<>();
        on.add("p2");
        long now = System.currentTimeMillis();
        check("old, on the phone", two.setLastModified(now - 400 * DAY));
        TlTitleDraft.sweep(files, on::contains, now);
        check("a project that is there keeps its draft however old", two.isFile());
        on.clear();
        TlTitleDraft.sweep(files, on::contains, now);
        check("in the Trash: set aside", !two.isFile());
        TlTitleDraft.sweep(files, on::contains, now + 30 * DAY);
        on.add("p2");
        check("fetched back on the last day: its draft is there", TlDraft.read(TlTitleDraft.file(files, "p2_t1")) != null);
        on.clear();
        TlTitleDraft.sweep(files, on::contains, now);
        on.add("p2");
        TlTitleDraft.sweep(files, on::contains, now + 40 * DAY);
        check("fetched back, and another title opened first", two.isFile());
        on.clear();
        TlTitleDraft.sweep(files, on::contains, now);
        TlTitleDraft.sweep(files, on::contains, now + 32 * DAY);
        check("gone for good: deleted", TlDraft.read(TlTitleDraft.file(files, "p2_t1")) == null && new File(files, "textlab/titles").list().length == 0);
        check("the room's own draft is not touched", TlDraft.read(room) != null);

        System.out.println("title draft: " + failed + " failed");
        if (failed > 0) System.exit(1);
    }
}
