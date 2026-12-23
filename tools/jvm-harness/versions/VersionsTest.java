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
            // the lead's ruling 12-23: earlier versions go to Trash with their item, and come back with it
            String waiting = ".joycreator/Trash versions";
            String logo = "Client A/Logo.joyproject";
            String kept = text(jf, Versions.list(jf.fs, logo).get(0).rel);
            long before = jf.fs.stat(logo).size;
            String gone = jf.trash(logo, t);
            check("deleting takes the versions out of the versions folder", jf.fs.stat(Versions.dirFor(logo)) == null, "");
            check("Trash lists the item once, not its versions",
                    jf.trashItems().stream().filter(i -> i.from.contains("Logo")).count() == 1, "");
            check("Trash counts their size with the item", jf.trashSizes().get(gone) == before + kept.length(),
                    "" + jf.trashSizes().get(gone));
            save(jf, logo, "another");
            check("a new item of that name has none of them", Versions.list(jf.fs, logo).isEmpty(), "");
            String back = jf.restore(gone);
            v = Versions.list(jf.fs, back);
            check("put back beside it, its versions come with it", back.equals("Client A/Logo 2.joyproject")
                    && v.size() == 1 && text(jf, v.get(0).rel).equals(kept), back + " " + v.size());
            check("the other item still has none", Versions.list(jf.fs, logo).isEmpty(), "");

            // renamed or moved, an item keeps its versions, so they are found when it is deleted
            String named = jf.renameFile(back, "Badge");
            check("a renamed item keeps its versions",
                    Versions.list(jf.fs, named).size() == 1 && Versions.list(jf.fs, back).isEmpty(), named);
            named = jf.moveFile(named, "");
            check("a moved item keeps its versions", Versions.list(jf.fs, named).size() == 1, named);

            // coming back where a version of the same name already is: both are kept
            String same = "2025-12-09 17.07 Badge.joyproject";
            save(jf, Versions.dirFor(named) + "/" + same, "first");
            gone = jf.trash(named, t);
            save(jf, Versions.dirFor(named) + "/" + same, "stray");
            back = jf.restore(gone);
            check("nothing is overwritten when versions meet",
                    back.equals(named) && Versions.list(jf.fs, back).size() == 3, "" + Versions.list(jf.fs, back).size());

            // when Trash lets the item go, its versions go too, and not before
            for (int how = 0; how < 3; how++) {
                gone = jf.trash(back, t);
                check("its versions wait in Trash " + how, jf.fs.list(waiting).size() == 1, "" + jf.fs.list(waiting).size());
                if (how == 0) jf.deleteFromTrash(gone);
                else if (how == 1) jf.emptyTrash();
                else jf.emptyOlderThan(t + 10, 1);
                check("gone for good with it " + how, jf.fs.list(waiting).isEmpty(), "" + jf.fs.list(waiting).size());
                save(jf, back, "n" + how);
                t += Versions.SPACING_MS;
                save(jf, back, "m" + how);
            }

            // versions kept elsewhere (JoyBrush's own) join the item's by the time of the work in them, never over another
            Versions.add(jf, back, 1_765_000_000_000L, new java.io.ByteArrayInputStream("p1".getBytes(StandardCharsets.UTF_8)));
            Versions.add(jf, back, 1_765_000_000_000L, new java.io.ByteArrayInputStream("p2".getBytes(StandardCharsets.UTF_8)));
            v = Versions.list(jf.fs, back);
            check("versions added from elsewhere are listed", v.size() == 3
                    && v.get(2).at / 60_000 == 1_765_000_000_000L / 60_000, "" + v.size());

            check("a backup leaves them out, as it does Trash", !FolderBackup.backsUp(waiting + "/x/y.joyproject"), "");

            // versions that cannot be moved never stop a delete, and are not lost
            int had = Versions.list(jf.fs, back).size();
            JoyFs plain = new FileJoyFs(root);
            JoyFolder stuck = JoyFolder.open((JoyFs) java.lang.reflect.Proxy.newProxyInstance(JoyFs.class.getClassLoader(),
                    new Class<?>[]{JoyFs.class}, (proxy, method, args) -> {
                if (method.getName().equals("move") && ((String) args[1]).startsWith(waiting)) return false;
                return method.invoke(plain, args);
            }));
            stuck.trash(back, t);
            check("versions that cannot be moved stay where they were, under their names",
                    stuck.fs.stat(back) == null && Versions.list(stuck.fs, back).size() == had && had > 0,
                    Versions.list(stuck.fs, back).size() + "/" + had);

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
