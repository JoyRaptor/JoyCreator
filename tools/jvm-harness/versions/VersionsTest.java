package com.fadcam.joyfolder;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.List;
import java.util.TimeZone;

/** P084 earlier versions: the REAL JoyFolder and Versions on a temporary folder. */
public class VersionsTest {
    static int pass, fail;
    static long t;

    static void check(String what, boolean ok, String detail) {
        if (ok) { pass++; System.out.println("PASS  " + what); }
        else { fail++; System.out.println("FAIL  " + what + "   " + detail); }
    }

    static String text(JoyFolder jf, String rel) throws Exception {
        return new String(Versions.read(jf.fs, rel), StandardCharsets.UTF_8);
    }

    static void save(JoyFolder jf, String rel, String s) throws Exception {
        jf.writeAtomic(rel, s.getBytes(StandardCharsets.UTF_8));
    }

    public static void main(String[] a) throws Exception {
        File root = Files.createTempDirectory("versions").toFile();
        try {
            Versions.zone = TimeZone.getTimeZone("UTC");
            t = 1_765_300_000_000L;                       // 2025-12-09 17:06 UTC
            Versions.clock = () -> t;
            JoyFolder jf = JoyFolder.open(new FileJoyFs(root));

            // a project saved for the first time: nothing replaced, nothing kept
            save(jf, "Promo.joyproject", "v1");
            check("first save keeps no version", Versions.list(jf.fs, "Promo.joyproject").isEmpty(), "");

            // saved again: the replaced copy is kept, stamped, in the hidden Versions folder
            t += 60_000;
            save(jf, "Promo.joyproject", "v2");
            List<Versions.Version> v = Versions.list(jf.fs, "Promo.joyproject");
            check("second save keeps the replaced copy", v.size() == 1, "" + v.size());
            check("the kept copy holds the old words", v.size() == 1 && text(jf, v.get(0).rel).equals("v1"), "");
            check("current file is the new one", text(jf, "Promo.joyproject").equals("v2"), "");
            check("kept under .joycreator/Versions/<path>/<stamp> <name>",
                    v.size() == 1 && v.get(0).rel.equals(".joycreator/Versions/Promo.joyproject/2025-12-09 17.07 Promo.joyproject"),
                    v.isEmpty() ? "" : v.get(0).rel);
            check("no .joyold left beside it", jf.fs.stat("Promo.joyproject.joyold") == null, "");

            // autosaves within ten minutes keep nothing more
            for (int i = 0; i < 5; i++) { t += 7_000; save(jf, "Promo.joyproject", "auto" + i); }
            check("autosaves inside ten minutes keep no more", Versions.list(jf.fs, "Promo.joyproject").size() == 1,
                    "" + Versions.list(jf.fs, "Promo.joyproject").size());

            // after ten minutes the next save keeps another, newest first
            t += Versions.SPACING_MS;
            save(jf, "Promo.joyproject", "v3");
            v = Versions.list(jf.fs, "Promo.joyproject");
            check("after ten minutes another is kept", v.size() == 2, "" + v.size());
            check("newest first: holds the last autosave", v.size() == 2 && text(jf, v.get(0).rel).equals("auto4"), "");

            // in a subfolder, and supplies too
            save(jf, "Client A/Logo.joyproject", "a1");
            t += 1000;
            save(jf, "Client A/Logo.joyproject", "a2");
            check("a project in a subfolder keeps its versions by path",
                    Versions.list(jf.fs, "Client A/Logo.joyproject").size() == 1, "");
            save(jf, "Supplies/Looks/Gold.text.json", "g1");
            t += 1000;
            save(jf, "Supplies/Looks/Gold.text.json", "g2");
            check("a look (supply) keeps versions", Versions.list(jf.fs, "Supplies/Looks/Gold.text.json").size() == 1, "");

            // the app's own bookkeeping and plain material keep none
            check("index.json is not versioned", !Versions.keeps(".joycreator/index.json"), "");
            check("a video is not versioned", !Versions.keeps("Clip.mp4"), "");
            check("a hidden file is not versioned", !Versions.keeps("Client A/.notes.joyproject"), "");
            jf.saveIndex();
            t += Versions.SPACING_MS;
            jf.saveIndex();
            check("saving the index twice keeps nothing", Versions.list(jf.fs, ".joycreator/index.json").isEmpty(), "");

            // more than KEEP: the oldest go to Trash, not deleted
            int trashBefore = jf.trashItems().size();
            for (int i = 0; i < Versions.KEEP + 2; i++) { t += Versions.SPACING_MS; save(jf, "Promo.joyproject", "w" + i); }
            v = Versions.list(jf.fs, "Promo.joyproject");
            check("at most KEEP versions kept", v.size() == Versions.KEEP, "" + v.size());
            check("the oldest went to Trash (not deleted)", jf.trashItems().size() > trashBefore,
                    trashBefore + " -> " + jf.trashItems().size());

            // bring one back as a copy beside the current file
            Versions.Version old = v.get(v.size() - 1);
            String to = Versions.restoreAsCopy(jf, old, "Promo.joyproject");
            check("restore makes a new item beside it, named by its time",
                    to.equals("Promo (" + old.stamp + ").joyproject"), to);
            check("the copy holds that version", text(jf, to).equals(text(jf, old.rel)), "");
            check("the current file is untouched", text(jf, "Promo.joyproject").equals("w" + (Versions.KEEP + 1)), "");
            check("restoring a double ending keeps it",
                    Versions.restoreAsCopy(jf, Versions.list(jf.fs, "Supplies/Looks/Gold.text.json").get(0), "Supplies/Looks/Gold.text.json")
                            .startsWith("Supplies/Looks/Gold (") , "");
            check("stampOf rejects a name without a stamp", Versions.stampOf("Promo.joyproject") == -1, "");
        } finally {
            deleteTree(root);
        }
        System.out.println(pass + " passed, " + fail + " failed");
        if (fail > 0) System.exit(1);
    }

    static void deleteTree(File f) {
        File[] kids = f.listFiles();
        if (kids != null) for (File k : kids) deleteTree(k);
        f.delete();
    }
}
