package cc.joycreator.quiet;

import java.io.File;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import java.util.TreeSet;

/** The usage reports an older version left behind: only they go, once, and a failure is tried again a few times at most. */
public final class OldReportsTest {
    static int pass, fail;

    static void check(String what, Object want, Object got) {
        boolean ok = want.equals(got);
        if (ok) pass++; else fail++;
        System.out.println((ok ? "PASS " : "FAIL ") + what + (ok ? "" : ": wanted " + want + ", got " + got));
    }

    static File folder(String... names) throws Exception {
        File d = Files.createTempDirectory("oldreports").toFile();
        for (String n : names) Files.write(new File(d, n).toPath(), new byte[]{1, 2, 3});
        return d;
    }

    static String names(File d) { return new TreeSet<>(java.util.Arrays.asList(d.list())).toString(); }

    public static void main(String[] a) throws Exception {
        String s = "com.google.android.datatransport.events";
        List<Integer> kept = new ArrayList<>();

        String[] neighbours = {"video_index.db", "video_index.db-wal", s + "2", s + ".bak", s + "-old", "com.google.android.datatransport"};
        File d = folder(s, s + "-journal", s + "-wal", s + "-shm");
        for (String n : neighbours) Files.write(new File(d, n).toPath(), new byte[]{1});
        check("the store goes: nothing left to try", 0, StoredReports.clear(d, 3, File::delete, kept::add));
        check("only the store and its own journals went", new TreeSet<>(java.util.Arrays.asList(neighbours)).toString(), names(d));
        check("a try is written down before anything is touched, then that it is done", "[2, 0]", kept.toString());

        kept.clear();
        Files.write(new File(d, s).toPath(), new byte[]{1});
        check("once done it never looks again", 0, StoredReports.clear(d, 0, File::delete, kept::add));
        check("a store made later is not touched", true, new File(d, s).exists());
        check("and nothing is written down", "[]", kept.toString());

        kept.clear();
        check("a phone that never had one is done at once", 0, StoredReports.clear(folder(), 3, File::delete, kept::add));
        check("a folder that is not there is done at once", 0, StoredReports.clear(new File(d, "none"), 3, File::delete, kept::add));

        d = folder(s, s + "-wal");
        int left = StoredReports.TRIES, starts = 0;
        final int[] asked = {0};
        while (left > 0 && starts < 20) { left = StoredReports.clear(d, left, f -> { asked[0]++; return false; }, n -> { }); starts++; }
        check("a file that will not go: this many starts try", 3, starts);
        check("two files, three starts", 6, asked[0]);

        d = folder(s, s + "-journal");
        final String stuck = s + "-journal";
        left = StoredReports.clear(d, 3, f -> !f.getName().equals(stuck) && f.delete(), n -> { });
        check("one that will not go does not keep the others", "[" + stuck + "]", names(d));
        check("and the next start tries again", 2, left);
        check("which makes it whole", 0, StoredReports.clear(d, left, File::delete, n -> { }));
        check("nothing left", "[]", names(d));

        d = folder(s);
        kept.clear();
        try { StoredReports.clear(d, 3, f -> { throw new SecurityException("no"); }, kept::add); } catch (SecurityException e) { }
        check("a start that dies half-way has used its try", "[2]", kept.toString());

        System.out.println("old reports: " + pass + " passed, " + fail + " failed");
        if (fail > 0) System.exit(1);
    }
}
