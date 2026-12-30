package cc.joycreator.foldergone;

import static cc.joycreator.foldergone.Rig.check;

import com.fadcam.joyfolder.FolderBackup;
import com.fadcam.joyfolder.FolderIndex;
import com.fadcam.joyfolder.JoyFolder;
import com.fadcam.joyfolder.JoyFs;
import com.fadcam.joyfolder.PresetFiles;
import com.fadcam.joyfolder.SharedCopy;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

/** FOLDER-delete with the real shelves for projects and presets, and the sync tool's folder in the backup. */
public class ShelvesTest {

    /** Studio, as far as the shelf asks it: a project's folder form is its save with a block that names its files. */
    static final class Studio implements ProjectShelf.Studio {
        final File root;
        final Map<String, String> places = new HashMap<>();
        final Map<String, String[]> files = new HashMap<>();
        final Set<String> busy = new HashSet<>();

        Studio(File root) { this.root = root; }

        @Override public String placeOf(String id) { return places.get(id); }

        @Override public String inStep(String id, FolderIndex.Item item) { return says(form(id)); }

        @Override public String says(JsonObject o) {
            JsonObject c = o.deepCopy();
            c.remove("joyFolder");
            return c.toString();
        }

        final Map<String, SharedCopy.Seen> last = new HashMap<>();

        @Override public SharedCopy.Seen lastCopy(String id) { return last.get(id); }

        @Override public String sidecars(File dir) { return null; }

        JsonObject form(String id) {
            JsonObject o = JsonParser.parseString(Rig.read(new File(root, id + "/project.json"))).getAsJsonObject();
            JsonObject block = new JsonObject(), named = new JsonObject();
            for (String f : files.getOrDefault(id, new String[0])) named.addProperty(f, "");
            block.add("files", named);
            o.add("joyFolder", block);
            return o;
        }

        @Override public byte[] folderForm(JoyFolder jf, String id) { return form(id).toString().getBytes(StandardCharsets.UTF_8); }

        @Override public boolean busy(String id) { return busy.contains(id); }

        @Override public void moved(JoyFolder jf, String id, String path) { places.put(id, path); }

        @Override public void gone(JoyFolder jf, String id) { places.remove(id); }

        @Override public void write(JoyFolder jf, String id) throws IOException { jf.writeAtomic(places.get(id), folderForm(jf, id)); }
    }

    static final class Presets implements PresetShelf.Store {
        final Map<PresetFiles.Kind, String> blobs = new HashMap<>();
        final Set<String> once = new HashSet<>();

        @Override public Set<String> mirroredOnce(PresetFiles.Kind k) { return k == PresetFiles.Kind.GRADE ? once : new HashSet<>(); }

        @Override public String read(PresetFiles.Kind k) { return blobs.get(k); }

        @Override public void write(PresetFiles.Kind k, String blob) { blobs.put(k, blob); }
    }

    static Studio studio;
    static File projects, putAway;
    static Presets presets;

    static Rig rig() throws IOException {
        Rig r = new Rig();
        projects = new File(r.base, "files/faditor/projects");
        putAway = new File(r.base, "files/faditor/put_away");
        projects.mkdirs();
        studio = new Studio(projects);
        presets = new Presets();
        r.more = new Shelf[]{new ProjectShelf(projects, putAway, studio), new PresetShelf(presets)};
        r.start();
        r.make("Stays", "x");
        return r;
    }

    /** A project with {@code n} files of its own in the folder. */
    static void project(Rig r, String id, String name, int n) throws IOException {
        File dir = new File(projects, id);
        new File(dir, "media").mkdirs();
        Files.write(new File(dir, "project.json").toPath(), ("{\"id\":\"" + id + "\",\"name\":\"" + name + "\"}").getBytes(StandardCharsets.UTF_8));
        Files.write(new File(dir, "media/only here.png").toPath(), "only here".getBytes(StandardCharsets.UTF_8));
        String[] files = new String[n];
        for (int i = 0; i < n; i++) {
            files[i] = name + "/clip " + i + ".mp4";
            r.arrive(files[i], "clip " + i);
        }
        studio.files.put(id, files);
        studio.places.put(id, name + "/" + name + ".joyproject");
        studio.write(r.jf, id);
        JoyFs.Entry e = r.jf.fs.stat(studio.places.get(id));
        studio.last.put(id, new SharedCopy.Seen(studio.places.get(id), e.size, e.modified, studio.says(studio.form(id)),
                new HashMap<>(), new java.util.ArrayList<>()));
    }

    /** Deleted in the folder, waited for, gone to the Trash. */
    static Rig trashed(String... ids) throws IOException {
        Rig r = rig();
        for (String id : ids) project(r, id, "Promo " + id, 0);
        r.look();
        for (String id : ids) r.away("Promo " + id + "/Promo " + id + ".joyproject");
        r.look();
        r.later();
        return r;
    }

    static java.util.List<JoyFolder.TrashItem> of(Rig r, String id) {
        java.util.List<JoyFolder.TrashItem> out = new java.util.ArrayList<>();
        for (JoyFolder.TrashItem t : r.jf.trashItems()) if (t.from.contains("Promo " + id + ".")) out.add(t);
        return out;
    }

    static boolean kept(String id) { return new File(putAway, id + "/project.json").isFile(); }

    static String held() { return Arrays.toString(putAway.list()); }

    static boolean nothingHeld() {
        String[] n = putAway.list();
        return n == null || n.length == 0;
    }

    static boolean inApp(String id) { return new File(projects, id + "/project.json").isFile(); }

    static PresetFiles.Sync sync(Rig r) throws IOException {
        r.notes.first(r.jf, r.more[1]);
        Set<String> here = new HashSet<>();
        for (String k : r.notes.here(r.jf, PresetShelf.KIND)) if (k.startsWith("grade/")) here.add(k.substring(6));
        PresetFiles.Sync s = PresetFiles.sync(r.jf, PresetFiles.Kind.GRADE, presets.read(PresetFiles.Kind.GRADE), here);
        presets.write(PresetFiles.Kind.GRADE, s.blob);
        return s;
    }

    static boolean preset(String name) { return PresetFiles.parse(presets.read(PresetFiles.Kind.GRADE)).has(name); }

    public static void main(String[] a) {
        GonePassTest.run("a project deleted", () -> {
            Rig r = rig();
            project(r, "p1", "Promo", 3);
            r.look();
            for (int i = 0; i < 3; i++) r.away("Promo/clip " + i + ".mp4");
            r.away("Promo/Promo.joyproject");
            new File(r.folder, "Promo").delete();
            r.look();
            check("first it waits", inApp("p1") && r.trash().isEmpty(), r.trash());
            r.later();
            check("it goes to the Trash", !inApp("p1") && r.trash().toString().equals("[Promo.joyproject]"), r.trash());
            check("all it held inside the app is put away, not deleted", new File(putAway, "p1/media/only here.png").isFile(),
                    Arrays.toString(putAway.list()));
            if (r.trash().isEmpty()) return;
            String back = r.jf.restore(r.jf.trashItems().get(0).name);
            check("put back, its file is in its place", back.equals("Promo/Promo.joyproject") && r.there(back), back);
            check("and the app has all of it again", ProjectShelf.bringBack(projects, putAway, "p1") && inApp("p1")
                    && new File(projects, "p1/media/only here.png").isFile() && !new File(putAway, "p1").exists(), Arrays.toString(projects.list()));
            studio.places.put("p1", back);
            r.look();
            r.later();
            check("and it stays", inApp("p1") && r.trash().isEmpty(), r.trash());
        });

        GonePassTest.run("a project with files missing", () -> {
            Rig r = rig();
            project(r, "p1", "Promo", 3);
            r.look();
            for (int i = 0; i < 3; i++) r.away("Promo/clip " + i + ".mp4");
            r.look();
            r.later();
            check("is never trashed for that, nor asked about", inApp("p1") && r.trash().isEmpty() && r.last.askItems == 0, r.trash());
            r.away("Promo/Promo.joyproject");
            r.look();
            r.later();
            check("its own file gone: it goes to the Trash", !inApp("p1") && r.trash().size() == 1, r.trash());
        });

        GonePassTest.run("a project moved, its file last", () -> {
            Rig r = rig();
            project(r, "p1", "Promo", 2);
            r.look();
            r.rename("Promo/clip 0.mp4", "Client A/clip 0.mp4");
            r.look();
            r.rename("Promo/clip 1.mp4", "Client A/clip 1.mp4");
            r.rename("Promo/Promo.joyproject", "Client A/Promo final.joyproject");
            r.look();
            r.later();
            check("it is found by its id", inApp("p1") && r.trash().isEmpty() && "Client A/Promo final.joyproject".equals(studio.places.get("p1")),
                    studio.places);
        });

        GonePassTest.run("a project open or exporting", () -> {
            Rig r = rig();
            project(r, "p1", "Promo", 0);
            r.look();
            studio.busy.add("p1");
            r.away("Promo/Promo.joyproject");
            r.look();
            r.later();
            check("is left alone", inApp("p1") && r.trash().isEmpty(), r.trash());
            studio.busy.clear();
            r.look();
            check("until it is closed", !inApp("p1") && r.trash().size() == 1, r.trash());
        });

        GonePassTest.run("200 files deleted elsewhere while this device was away, then in portions", () -> {
            Rig r = rig();
            project(r, "p1", "Promo", 199);
            r.look();
            r.start();                                       // the app opens before the network is there
            r.look();
            r.later();
            check("away: nothing has changed", inApp("p1") && r.trash().isEmpty(), r.trash());
            int questions = 0;
            boolean asked = false, trashed = false;
            r.away("Promo/Promo.joyproject");                // its own file goes in the first portion, the worst order
            for (int i = 0; i < 199; i++) {
                r.away("Promo/clip " + i + ".mp4");
                if (i % 20 == 19) {
                    r.clock += 60_000;
                    r.look();
                    if (r.last.askItems > 0 && !asked) questions++;
                    asked = r.last.askItems > 0;
                    trashed |= !inApp("p1");
                }
            }
            check("nothing is asked or trashed while portions come", questions == 0 && !trashed, questions);
            r.look();
            r.later();
            check("then it is asked, once, about one project and 200 files", r.last.askItems == 1 && r.last.askFiles == 200 && inApp("p1"),
                    r.last.askItems + " items, " + r.last.askFiles + " files");
            r.later();
            check("the same question, not another", r.last.askItems == 1 && r.last.askFiles == 200, r.last.askFiles);
            r.pass.answer(r.jf, true, GonePassTest.NOW);
            check("Move them to Trash: it is there", !inApp("p1") && r.trash().size() == 1 && new File(putAway, "p1/project.json").isFile(), r.trash());
            r.later();
            check("and nothing is asked again", r.last.askItems == 0 && r.trash().size() == 1, r.last.askItems);
        });

        GonePassTest.run("a second project put away under the same id", () -> {
            Rig r = rig();
            project(r, "p1", "Promo", 0);
            new File(putAway, "p1").mkdirs();
            Files.write(new File(putAway, "p1/project.json").toPath(), "older".getBytes(StandardCharsets.UTF_8));
            r.look();
            r.away("Promo/Promo.joyproject");
            r.look();
            r.later();
            File older = new File(putAway, "p1.2/project.json");
            check("the older one is kept beside it", !inApp("p1") && older.isFile() && "older".equals(Rig.read(older)), Arrays.toString(putAway.list()));
        });

        GonePassTest.run("presets", () -> {
            Rig r = rig();
            presets.write(PresetFiles.Kind.GRADE, "{\"Warm\":{\"exposure\":0.2},\"Cold\":{\"tint\":-0.3},\"Night\":{\"exposure\":-1}}");
            sync(r);
            r.look();
            r.away("Supplies/Looks/Cold.grade.json");
            sync(r);
            r.look();
            sync(r);
            check("deleted in the folder: it waits, in the app and not written again", preset("Cold")
                    && !r.there("Supplies/Looks/Cold.grade.json") && r.trash().isEmpty(), presets.blobs);
            r.later();
            check("then it goes to the Trash", !preset("Cold") && preset("Warm") && r.trash().toString().equals("[Cold.grade.json]"),
                    presets.blobs + " " + r.trash());
            if (!r.trash().isEmpty()) r.jf.restore(r.jf.trashItems().get(0).name);
            PresetFiles.Sync s = sync(r);
            check("put back, it comes in again with its settings", JsonParser.parseString(s.blob).getAsJsonObject().has("Cold")
                    && s.blob.contains("-0.3") && r.trash().isEmpty(), s.blob);

            r.look();
            r.rename("Supplies/Looks/Warm.grade.json", "Supplies/Looks/x.grade.json");
            sync(r);
            r.look();
            r.later();
            check("its file renamed: kept", preset("Warm") && r.trash().isEmpty(), presets.blobs + " " + r.trash());

            r.away("Supplies/Looks/x.grade.json");
            r.arrive("Supplies/Looks/Warm 2.grade.json", "{\"joyPreset\":\"grade\",\"name\":\"Sunset\",\"settings\":{\"exposure\":0.2}}");
            sync(r);
            r.look();
            r.later();
            check("given another name on another device: that name, no Trash", preset("Sunset") && !preset("Warm") && r.trash().isEmpty(),
                    presets.blobs + " " + r.trash());

            Files.write(new File(r.folder, "Supplies/Looks/Night.grade.json").toPath(), "{\"joyPre".getBytes(StandardCharsets.UTF_8));
            sync(r);
            r.look();
            r.later();
            check("its file cut short: kept, and not written over", preset("Night") && r.trash().isEmpty()
                    && Rig.read(new File(r.folder, "Supplies/Looks/Night.grade.json")).equals("{\"joyPre"), presets.blobs);
        });

        GonePassTest.run("presets, and another folder chosen", () -> {
            Rig one = rig();
            presets.write(PresetFiles.Kind.GRADE, "{\"Warm\":{\"exposure\":0.2}}");
            sync(one);
            one.look();
            Rig other = new Rig(one.base, "Another folder");
            other.more = one.more;
            other.start();
            sync(other);
            other.look();
            other.later();
            check("they are written there, none vanishes", preset("Warm") && other.there("Supplies/Looks/Warm.grade.json") && other.trash().isEmpty(),
                    presets.blobs);
        });

        GonePassTest.run("the Trash emptied by the person", () -> {
            Rig r = trashed("p1", "p2");
            check("both are put away", kept("p1") && kept("p2") && r.trash().size() == 2, held());
            java.util.List<JoyFolder.TrashItem> one = of(r, "p1");
            r.jf.deleteFromTrash(one.get(0).name);
            int n = ProjectShelf.emptied(projects, putAway, one);
            check("one emptied: what was put away with it goes", n == 1 && !new File(putAway, "p1").exists(), n + held());
            check("the other one's stays", kept("p2") && new File(putAway, "p2/media/only here.png").isFile(), held());
            r.jf.restore(of(r, "p2").get(0).name);
            check("and still comes back whole", ProjectShelf.bringBack(projects, putAway, "p2") && inApp("p2"), held());
            check("nothing of either is left behind", nothingHeld(), held());

            r = trashed("p1", "p2");
            java.util.List<JoyFolder.TrashItem> all = r.jf.trashItems();
            r.jf.emptyTrash();
            check("all emptied: all of it goes", ProjectShelf.emptied(projects, putAway, all) == 2 && nothingHeld(), held());
        });

        GonePassTest.run("the Trash, and what must not be cleaned", () -> {
            Rig r = trashed("p1");
            r.look();
            r.later();
            r.start();
            r.look();
            check("nothing is cleaned by itself", kept("p1"), held());
            r.jf.trashCopy("Promo p1/Promo p1.joyproject", "{\"id\":\"p1\"}".getBytes(StandardCharsets.UTF_8), 5L);
            java.util.List<JoyFolder.TrashItem> older = of(r, "p1");
            older.removeIf(t -> t.at != 5L);
            check("an older deletion of the same project emptied: this one's stays",
                    older.size() == 1 && ProjectShelf.emptied(projects, putAway, older) == 0 && kept("p1"), older.size());
            new File(putAway, "strange").mkdirs();
            Files.write(new File(putAway, "strange/project.json").toPath(), "{}".getBytes(StandardCharsets.UTF_8));
            java.util.List<JoyFolder.TrashItem> all = r.jf.trashItems();
            r.jf.emptyTrash();
            int n = ProjectShelf.emptied(projects, putAway, all);
            check("one nobody knows the Trash entry of stays", n == 1 && kept("strange") && !kept("p1"), n + held());

            r = trashed("p1");
            File other = new File(projects, "p9");
            other.mkdirs();
            Files.write(new File(other, "project.json").toPath(),
                    "{\"id\":\"p9\",\"a\":\"file:///data/files/faditor/projects/p1/media/only here.png\"}".getBytes(StandardCharsets.UTF_8));
            all = r.jf.trashItems();
            r.jf.emptyTrash();
            check("another project has a file in it: it stays", ProjectShelf.emptied(projects, putAway, all) == 0
                    && new File(putAway, "p1/media/only here.png").isFile(), held());

            r = trashed("p1");
            all = r.jf.trashItems();
            String back = r.jf.restore(all.get(0).name);
            ProjectShelf.bringBack(projects, putAway, "p1");
            studio.places.put("p1", back);
            r.look();
            r.away(back);
            r.look();
            r.clock += 60_000;
            r.later();
            check("put back and deleted again: its first deletion says nothing of it", ProjectShelf.emptied(projects, putAway, all) == 0
                    && kept("p1"), held());
            all = r.jf.trashItems();
            r.jf.emptyTrash();
            check("its second does", ProjectShelf.emptied(projects, putAway, all) == 1 && !kept("p1"), held());
        });

        GonePassTest.run("a project already in the Trash by another device, then emptied", () -> {
            Rig r = rig();
            project(r, "p1", "Promo p1", 0);
            r.look();
            r.jf.trash("Promo p1/Promo p1.joyproject", 1_800_000_000_000L);
            r.look();
            r.later();
            java.util.List<JoyFolder.TrashItem> all = r.jf.trashItems();
            check("one entry, and it is put away", all.size() == 1 && kept("p1"), all.size());
            r.jf.emptyTrash();
            check("it goes with that entry", ProjectShelf.emptied(projects, putAway, all) == 1 && !kept("p1"), held());
        });

        GonePassTest.run("the first start after the update, projects and presets", () -> {
            Rig r = rig();
            project(r, "p1", "Promo", 3);
            project(r, "p2", "Song", 0);
            presets.write(PresetFiles.Kind.GRADE, "{\"Warm\":{\"exposure\":0.2},\"Cold\":{\"tint\":-0.3}}");
            PresetFiles.save(r.jf, PresetFiles.Kind.GRADE, "Warm", PresetFiles.parse("{\"exposure\":0.2}"));
            PresetFiles.save(r.jf, PresetFiles.Kind.GRADE, "Cold", PresetFiles.parse("{\"tint\":-0.3}"));
            presets.once.addAll(Arrays.asList("Warm", "Cold"));
            r.jf.index.scan(r.jf.fs);
            r.jf.saveIndex();
            Files.write(new File(projects, "p2/project.json").toPath(),
                    "{\"id\":\"p2\",\"name\":\"Song, worked on\"}".getBytes(StandardCharsets.UTF_8));
            r.away("Promo/Promo.joyproject");
            r.away("Song/Song.joyproject");
            r.away("Supplies/Looks/Cold.grade.json");
            r.start();
            r.notes.first(r.jf, r.more[0]);
            sync(r);
            check("the preset is not written again", preset("Cold") && !r.there("Supplies/Looks/Cold.grade.json"), r.visible());
            check("the project is known to have been there, a changed one is not",
                    r.notes.here(r.jf, "project").toString().equals("[p1]"), r.notes.here(r.jf, "project"));
            r.look();
            r.later();
            check("both go to the Trash", r.trash().toString().equals("[Cold.grade.json, Promo.joyproject]") && inApp("p2"), r.trash());
        });

        GonePassTest.run("the backup and the sync tool's folder", () -> {
            Rig r = rig();
            r.arrive("photo.jpg", "a photo");
            r.away("photo.jpg");
            r.arrive("photo 2.jpg", "another");
            Files.write(new File(r.folder, ".joy-portal/in/" + GonePassTest.hex(64) + ".arriving").toPath(), new byte[5000]);
            FolderBackup.Contents c = FolderBackup.survey(r.jf.fs, GonePassTest.NOW);
            java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
            FolderBackup.write(r.jf.fs, c, out, null);
            StringBuilder names = new StringBuilder();
            try (java.util.zip.ZipInputStream z = new java.util.zip.ZipInputStream(new java.io.ByteArrayInputStream(out.toByteArray()))) {
                for (java.util.zip.ZipEntry e; (e = z.getNextEntry()) != null; ) names.append(e.getName()).append(", ");
            }
            check("the backup holds the person's files and none of the sync tool's", names.toString().contains("photo 2.jpg")
                    && !names.toString().contains(".joy-portal"), names);
        });

        System.out.println("Shelves: " + Rig.passed + " passed, " + Rig.failed + " failed");
        if (Rig.failed > 0) System.exit(1);
    }
}
