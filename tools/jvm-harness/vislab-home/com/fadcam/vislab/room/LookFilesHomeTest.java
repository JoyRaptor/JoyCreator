package com.fadcam.vislab.room;

import com.fadcam.joyfolder.FileJoyFs;
import com.fadcam.joyfolder.JoyFolder;

import java.io.File;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.HashSet;
import java.util.Set;

/**
 * Work-loss audit 2026-11-11: looks made on a day the Joy Creator folder was out of reach come
 * home to the folder the next time it is there (LookFiles.bringHome).
 */
public class LookFilesHomeTest {

    static int fails, passes;

    static void check(boolean ok, String what) {
        if (ok) passes++; else { fails++; System.out.println("FAIL " + what); }
    }

    static void write(File f, String text) throws Exception {
        f.getParentFile().mkdirs();
        try (FileOutputStream out = new FileOutputStream(f)) {
            out.write(text.getBytes(StandardCharsets.UTF_8));
        }
    }

    static String read(File f) throws Exception {
        return new String(Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8);
    }

    /** A phone with no room: the first half of a file is written, then nothing more. */
    static final class FullFs extends FileJoyFs {
        FullFs(File root) { super(root); }

        @Override public java.io.OutputStream create(String rel) throws java.io.IOException {
            final java.io.OutputStream o = super.create(rel);
            return new java.io.OutputStream() {
                @Override public void write(int b) throws java.io.IOException { o.write(b); }
                @Override public void write(byte[] b, int off, int len) throws java.io.IOException {
                    o.write(b, off, len / 2);
                    throw new java.io.IOException("write failed: ENOSPC (No space left on device)");
                }
                @Override public void close() throws java.io.IOException { o.close(); }
            };
        }
    }

    /** 12-25: the folder out of reach AND the phone full: the look as last saved must not be cut short by the save that failed. */
    static void aFullPhoneKeepsTheLastGoodLook() throws Exception {
        File app = Files.createTempDirectory("vislab-full").toFile();
        String good = "{\"id\":\"calm\",\"name\":\"Calm\",\"made\":\"yesterday\"}\n", now = good.replace("yesterday", "today, and longer than it was");
        LookFiles.Home h = new LookFiles.Home(new FileJoyFs(app), null, LookFiles.FALLBACK_DIR);
        String rel = LookFiles.write(h, null, "Calm", good);
        LookFiles.Home full = new LookFiles.Home(new FullFs(app), null, LookFiles.FALLBACK_DIR);
        boolean said = false;
        try { LookFiles.write(full, rel, "Calm", now); } catch (java.io.IOException e) { said = true; }
        check(said, "a full phone: the save says it failed");
        check(read(new File(app, rel)).equals(good), "and the look as last saved is still whole (" + read(new File(app, rel)).trim() + ")");
        try { LookFiles.write(full, null, "New one", now); } catch (java.io.IOException e) { /* as it should */ }
        String[] left = new File(app, LookFiles.FALLBACK_DIR).list();
        check(left != null && left.length == 1, "no half file is left (" + java.util.Arrays.toString(left) + ")");
        LookFiles.write(h, rel, "Calm", now);
        check(read(new File(app, rel)).equals(now), "with room again it is saved over");
        left = new File(app, LookFiles.FALLBACK_DIR).list();
        check(left != null && left.length == 1, "and stays one file (" + java.util.Arrays.toString(left) + ")");
        // the folder itself: a new file that does not fit leaves nothing either
        FileJoyFs f = new FullFs(app);
        try { f.writeNew("Photo.png", new byte[100]); } catch (java.io.IOException e) { /* as it should */ }
        check(!new File(app, "Photo.png").exists() && !new File(app, "Photo.png.joytmp").exists(), "a new file of the folder that does not fit leaves no half behind");
    }

    public static void main(String[] args) throws Exception {
        aFullPhoneKeepsTheLastGoodLook();
        // The app's own folder, as a day without the Joy Creator folder left it.
        File appFiles = Files.createTempDirectory("vislab-app").toFile();
        File away = new File(appFiles, LookFiles.FALLBACK_DIR);
        String builtIn = "{\"id\":\"outrun\",\"name\":\"Outrun\"}\n";
        String mine = "{\"id\":\"calm-ocean\",\"name\":\"Calm Ocean\",\"made\":\"that day\"}\n";
        String edited = "{\"id\":\"outrun\",\"name\":\"Outrun\",\"glow\":0.2}\n";
        String part = "{\"name\":\"Fire Aurora\",\"layer\":{}}";
        write(new File(away, "Outrun.vis.json"), builtIn);            // an untouched built-in copy
        write(new File(away, "Calm Ocean.vis.json"), mine);           // a look the person made
        write(new File(away, "Outrun edit.vis.json"), edited);        // a built-in they changed
        write(new File(away, "Fire Aurora.vispart.json"), part);      // a part they saved
        LookFiles.Home fallback = new LookFiles.Home(new FileJoyFs(appFiles), null, LookFiles.FALLBACK_DIR);

        // The Joy Creator folder, which already has a look called Calm Ocean (another one).
        File folderDir = Files.createTempDirectory("vislab-folder").toFile();
        JoyFolder jf = JoyFolder.open(new FileJoyFs(folderDir));
        // Where looks live in the folder: the same rule LookFiles.home() uses.
        String looksDir = com.fadcam.joyfolder.Placement.dirFor(com.fadcam.joyfolder.Placement.What.SUPPLY,
                null, null, com.fadcam.joyfolder.FileKind.LOOK, jf.roles).dir;
        LookFiles.Home probe = new LookFiles.Home(jf.fs, jf, looksDir);
        String older = "{\"id\":\"calm-ocean\",\"name\":\"Calm Ocean\",\"made\":\"last week\"}\n";
        write(new File(folderDir, looksDir + "/Calm Ocean.vis.json"), older);

        final Set<String> pristine = new HashSet<>();
        pristine.add(builtIn);
        int came = LookFiles.bringHome(fallback, probe, f -> pristine.contains(f.text));
        check(came == 3, "the person's two looks and their part come home, was " + came);

        File looks = new File(folderDir, looksDir);
        Set<String> texts = new HashSet<>();
        String[] names = looks.list();
        for (String n : names == null ? new String[0] : names) texts.add(read(new File(looks, n)));
        check(texts.contains(mine), "the look made that day is in the folder");
        check(texts.contains(edited), "the changed built-in is in the folder");
        check(texts.contains(part), "the part is in the folder");
        check(texts.contains(older), "the look already in the folder was not written over");
        check(!texts.contains(builtIn), "an untouched built-in copy is not brought in");
        check(read(new File(looks, "Calm Ocean.vis.json")).equals(older), "the name already taken keeps its file");
        check(new File(looks, "Calm Ocean 2.vis.json").isFile(), "the newcomer gets a free name");

        String[] left = away.list();
        check(left == null || left.length == 0, "nothing is left in the app's own folder");

        // A second run finds nothing to do and duplicates nothing.
        int again = LookFiles.bringHome(fallback, probe, f -> false);
        String[] after = looks.list();
        check(again == 0, "a second run brings nothing");
        check(after != null && names != null && after.length == names.length, "and adds no files");

        // A look whose exact text the folder already holds is not copied a second time.
        write(new File(away, "Copy.vis.json"), mine);
        int dup = LookFiles.bringHome(fallback, probe, f -> false);
        check(dup == 0, "the same look is not brought in twice");
        check(!new File(away, "Copy.vis.json").exists(), "and its stray copy is cleared");

        // With no Joy Creator folder there is nowhere to bring them: nothing is touched.
        write(new File(away, "Later.vis.json"), "{\"id\":\"later\"}\n");
        int none = LookFiles.bringHome(fallback, fallback, f -> false);
        check(none == 0 && new File(away, "Later.vis.json").isFile(), "no folder: the look stays where it is");

        // F7: the person changes their Joy Creator folder while the app runs. The new place is a
        // different home (the session notices and writes there); a look the new folder already
        // holds is adopted, and an unknown one is not mistaken for it.
        File folderB = Files.createTempDirectory("vislab-folder-b").toFile();
        JoyFolder jfB = JoyFolder.open(new FileJoyFs(folderB));
        LookFiles.Home homeB = new LookFiles.Home(jfB.fs, jfB, looksDir);
        check(!probe.same(homeB), "a changed folder is a different home");
        check(probe.same(new LookFiles.Home(jf.fs, jf, looksDir)), "the same folder is the same home");
        check(!probe.same(fallback) && !fallback.same(probe), "the folder and the app's own folder differ");
        check(LookFiles.fileHolding(homeB, mine) == null, "an empty new folder holds nothing");
        String wrote = LookFiles.write(homeB, null, "Calm Ocean", mine);
        check(new File(folderB, wrote).isFile() && read(new File(folderB, wrote)).equals(mine),
                "a look written after the change lands in the NEW folder");
        check(LookFiles.fileHolding(homeB, mine) != null && LookFiles.fileHolding(homeB, mine).equals(wrote),
                "a look the new folder already holds is found, to be adopted");
        check(LookFiles.fileHolding(homeB, older) == null, "a different look is not mistaken for it");
        String[] oldNow = looks.list();
        check(oldNow != null && !java.util.Arrays.asList(oldNow).contains("Calm Ocean 3.vis.json"),
                "and nothing more reached the old folder");

        // SAFE-1: deleting a look while the folder is out of reach sets it aside; it is not destroyed.
        File gone = new File(away, "Calm Ocean.vis.json");
        write(gone, mine);
        check(LookFiles.trash(fallback, LookFiles.FALLBACK_DIR + "/Calm Ocean.vis.json"),
                "deleting a look in the fallback reports success");
        check(!gone.exists(), "the look no longer sits where looks are listed");
        String[] setAside = away.list((d, n) -> n.startsWith("Calm Ocean.vis.json" + LookFiles.REMOVED_MARK));
        check(setAside != null && setAside.length == 1 && read(new File(away, setAside[0])).equals(mine),
                "its text is still on disk, set aside");
        boolean listed = false;
        for (LookFiles.Found f : LookFiles.readAll(fallback)) if (f.text.equals(mine)) listed = true;
        check(!listed, "and it is not listed as a look");

        // SAFE-1 (11-28): when the folder is back, a look set aside that way goes into the folder's Trash, stamped with
        // when it was deleted, so it can be put back like any other delete. Before, it stayed in the app's own folder
        // where nothing could bring it back (and an uninstall would take it).
        long deletedAt = Long.parseLong(setAside[0].substring(setAside[0].indexOf(LookFiles.REMOVED_MARK) + LookFiles.REMOVED_MARK.length()));
        LookFiles.bringHome(fallback, probe, f -> false);
        check(!new File(away, setAside[0]).exists(), "the set-aside look leaves the app's own folder once the folder is back");
        JoyFolder.TrashItem inTrash = null;
        for (JoyFolder.TrashItem t : jf.trashItems()) if (t.originalName().equals("Calm Ocean.vis.json")) inTrash = t;
        check(inTrash != null, "it is in the folder's Trash, under its own name");
        check(inTrash != null && inTrash.at == deletedAt, "stamped with when it was deleted, so Trash keeps it the usual time");
        boolean listedNow = false;
        for (LookFiles.Found f : LookFiles.readAll(probe)) if (f.text.equals(mine) && f.rel.contains("Calm Ocean 3")) listedNow = true;
        check(!listedNow, "and it is not back among the looks until the person puts it back");
        if (inTrash != null) {
            String back = jf.restore(inTrash.name);
            check(read(new File(folderDir, back)).equals(mine), "Put back from Trash brings the look back, word for word");
        }

        // 12-23: what is nobody's own work is remembered, so the Library does not count it as the person's.
        com.fadcam.vislab.model.VisScene blank = new com.fadcam.vislab.model.VisScene(BlankLook.make("my-look", "My look"));
        check(BlankLook.is(blank.json()) && BlankLook.is(blank.toJson()), "a new empty look is empty, in memory and as saved");
        com.google.gson.JsonObject named = BlankLook.make("my-look", "Rain on tin");
        check(!BlankLook.is(named), "naming it makes it the person's");
        com.google.gson.JsonObject coloured = BlankLook.make("my-look", "My look");
        coloured.addProperty("background", "#102030");
        check(!BlankLook.is(coloured), "so does a colour");
        Set<String> known = new HashSet<>();
        BuiltInFiles.note(known, "Supplies/Looks/Outrun.vis.json", builtIn, builtIn);
        check(BuiltInFiles.has(known, "Supplies/Looks/Outrun.vis.json", builtIn.length()), "an untouched copy is known");
        check(!BuiltInFiles.has(known, "Supplies/Looks/Outrun.vis.json", builtIn.length() + 3), "not once its file has changed");
        BuiltInFiles.note(known, "Supplies/Looks/Outrun.vis.json", builtIn + " ", builtIn);
        check(known.isEmpty(), "and a changed look is the person's");
        // After a reinstall the folder still holds the app's looks and nothing is remembered.
        java.util.Map<String, String> own = new java.util.HashMap<>();
        own.put("Outrun", builtIn);
        Set<String> found = BuiltInFiles.byName(java.util.Arrays.asList("Supplies/Looks/Outrun.vis.json", "Supplies/Looks/Rain on tin.vis.json"), own);
        check(BuiltInFiles.has(found, "Supplies/Looks/Outrun.vis.json", builtIn.length()), "the app's look is known by name and length");
        check(!BuiltInFiles.has(found, "Supplies/Looks/Outrun.vis.json", builtIn.length() + 1) && found.size() == 1, "a changed one, or the person's own, is not");

        System.out.println("LookFilesHomeTest: " + passes + " passed, " + fails + " failed");
        System.exit(fails > 0 ? 1 : 0);
    }
}
