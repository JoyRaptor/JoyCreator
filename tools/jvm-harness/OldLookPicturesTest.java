package cc.joycreator.textlab;

import java.io.File;
import java.nio.file.Files;

/** STU-1td: look pictures from an older look engine are cleared; today's, and ones of unknown age, are kept. */
public class OldLookPicturesTest {
    static int failed;

    static void check(String what, boolean ok) {
        System.out.println((ok ? "ok   " : "FAIL ") + what);
        if (!ok) failed++;
    }

    static int pictures(File d) {
        int n = 0;
        for (File f : d.listFiles()) if (!f.getName().equals(OldLookPictures.NOTE)) n++;
        return n;
    }

    static void add(File d, String name) throws Exception {
        Files.write(new File(d, name).toPath(), new byte[]{1});
    }

    public static void main(String[] a) throws Exception {
        File d = Files.createTempDirectory("TEST_looks").toFile();
        check("no folder: nothing to do", !OldLookPictures.due(new File(d, "none"), "e1"));
        add(d, "chrome-84.aa.5x4.sprite.webp");
        check("no note yet: a note is due", OldLookPictures.due(d, "e1"));
        check("and nothing goes", OldLookPictures.clear(d, "e1") == 0 && pictures(d) == 1);
        check("same engine: not due again", !OldLookPictures.due(d, "e1"));
        add(d, "chrome-84.bb.5x4.sprite.webp");
        check("same engine keeps them all", OldLookPictures.clear(d, "e1") == 0 && pictures(d) == 2);
        check("a new engine: due", OldLookPictures.due(d, "e2"));
        check("and the old ones go", OldLookPictures.clear(d, "e2") == 2 && pictures(d) == 0);
        add(d, "chrome-84.cc.5x4.sprite.webp");
        check("the new ones stay", !OldLookPictures.due(d, "e2") && OldLookPictures.clear(d, "e2") == 0 && pictures(d) == 1);
        System.out.println(failed == 0 ? "OldLookPicturesTest: all passed" : "OldLookPicturesTest: " + failed + " failed");
        if (failed > 0) System.exit(1);
    }
}
