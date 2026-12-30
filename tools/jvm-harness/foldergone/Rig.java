package cc.joycreator.foldergone;

import com.fadcam.joyfolder.FileJoyFs;
import com.fadcam.joyfolder.FolderIndex;
import com.fadcam.joyfolder.JoyFolder;
import com.fadcam.joyfolder.JoyFs;
import com.fadcam.joyfolder.Placement;
import com.fadcam.joyfolder.SharedCopy;

import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;

/** A device: an app with work of its own, a Joy Creator folder on a real disk, and a sync tool that works in it from outside. */
final class Rig {
    static int passed, failed;

    static void check(String what, boolean ok, Object got) {
        if (ok) passed++; else failed++;
        System.out.println((ok ? "PASS  " : "FAIL  ") + what + (ok ? "" : "   got: " + got));
    }

    /** A folder that can fail as a phone's can. */
    static final class Disk extends FileJoyFs {
        boolean broken, empty;
        String place, disk;
        long picked = 1;
        final List<String> listed = new ArrayList<>();

        Disk(File root) {
            super(root);
            place = disk = root.getAbsolutePath();
        }

        @Override public String diskPath() { return disk; }

        @Override public String place() { return place; }

        @Override public long pickedAt() { return picked; }

        @Override public List<JoyFs.Entry> list(String dir) {
            listed.add(dir);
            if (broken) throw new IllegalStateException("the folder is away");
            if (empty && !dir.startsWith(JoyFolder.HIDDEN)) {
                List<JoyFs.Entry> none = new ArrayList<>();
                for (JoyFs.Entry e : super.list(dir)) if (e.name.startsWith(".")) none.add(e);
                return none;
            }
            return super.list(dir);
        }

        @Override public JoyFs.Entry stat(String rel) {
            if (broken) throw new IllegalStateException("the folder is away");
            return super.stat(rel);
        }
    }

    /** Works of one file each: the first line is the id. */
    final class Works implements Shelf {
        final Set<String> busy = new HashSet<>();
        final java.util.Map<String, String> places = new java.util.LinkedHashMap<>();
        boolean noIds, trashFails;
        /** What an app from before there were notes wrote down of its copies: place, hash, size, date. */
        final java.util.Map<String, Object[]> old = new java.util.HashMap<>();

        final java.util.Map<String, Long> copied = new java.util.HashMap<>();

        public long copiedAt(Thing t) { return copied.getOrDefault(t.key, -1L); }

        @Override public Before before(JoyFolder jf, Thing t) {
            Object[] o = old.get(t.key);
            return o == null || !o[1].equals(says(t)) ? null
                    : new Before(t, (String) o[0], (String) o[1], (String) o[1], (Long) o[2], (Long) o[3], new ArrayList<>());
        }

        File file(String key) { return new File(app, key + ".work"); }

        @Override public String kind() { return "work"; }

        @Override public List<Thing> things(JoyFolder jf) {
            List<Thing> out = new ArrayList<>();
            for (String k : places.keySet()) if (file(k).isFile()) out.add(new Thing(k, noIds ? null : idOf(read(file(k))), places.get(k)));
            return out;
        }

        @Override public boolean holds(String path) { return path.toLowerCase(java.util.Locale.ROOT).endsWith(".joybrush"); }

        @Override public String idIn(JoyFolder jf, String path) {
            try {
                return idOf(new String(jf.readAll(path), StandardCharsets.UTF_8));
            } catch (IOException e) {
                return null;
            }
        }

        @Override public String saysIn(JoyFolder jf, String path) {
            try (InputStream in = jf.fs.open(path)) {
                return SharedCopy.hashOf(in, null);
            } catch (IOException e) {
                return null;
            }
        }

        @Override public Step inStep(JoyFolder jf, Thing t, FolderIndex.Item item) {
            String a = says(t), b = saysIn(jf, item.path);
            return a != null && a.equals(b) ? new Step(a, b) : null;
        }

        @Override public String says(Thing t) {
            try (InputStream in = new FileInputStream(file(t.key))) {
                return SharedCopy.hashOf(in, null);
            } catch (IOException e) {
                return null;
            }
        }

        @Override public boolean busy(Thing t) { return busy.contains(t.key); }

        @Override public String moved(JoyFolder jf, Thing t, String path) {
            places.put(t.key, path);
            return t.key;
        }

        @Override public String trash(JoyFolder jf, Thing t, String from, long now) throws IOException {
            if (trashFails) throw new IOException("no room");
            try (InputStream in = new FileInputStream(file(t.key))) {
                return jf.trashCopyFrom(from, in, says(t), now);
            }
        }

        @Override public void takeOut(JoyFolder jf, Thing t, String says, String trashName) {
            file(t.key).delete();
            places.remove(t.key);
        }

        @Override public void putBack(JoyFolder jf, Thing t) throws IOException {
            jf.writeAtomic(places.get(t.key), Files.readAllBytes(file(t.key).toPath()));
        }
    }

    static String idOf(String text) {
        int n = text.indexOf('\n');
        return n < 0 ? null : text.substring(0, n);
    }

    static String read(File f) {
        try {
            return new String(Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    final File base, folder, app, store, records;
    final Works works = new Works();
    Disk disk;
    JoyFolder jf;
    Mirrored notes;
    GonePass pass;
    long clock = 5_000;
    GonePass.Outcome last;
    Shelf[] more = {};

    Rig() throws IOException {
        this(Files.createTempDirectory("foldergone").toFile(), "Joy Creator");
    }

    Rig(File base, String name) throws IOException {
        this.base = base;
        folder = new File(base, name);
        app = new File(base, "app");
        store = new File(base, "no_backup/folder_gone.json");
        records = new File(base, "files/joyportal");
        folder.mkdirs();
        app.mkdirs();
        start();
    }

    /** The date on this device. */
    long date() { return 1_800_000_000_000L + clock; }

    /** The app starts (again): only what is on the disk is known. */
    void start() throws IOException {
        disk = new Disk(folder);
        jf = JoyFolder.open(disk);
        notes = new Mirrored(store, records);
        notes.wall = this::date;
        Shelf[] all = new Shelf[more.length + 1];
        all[0] = works;
        System.arraycopy(more, 0, all, 1, more.length);
        pass = new GonePass(notes, all);
        clock += 1_000;
    }

    /** The person makes a work; the app copies it into the folder. */
    void make(String key, String text) throws IOException {
        make(key, text, key + ".joybrush");
    }

    void make(String key, String text, String place) throws IOException {
        Files.write(works.file(key).toPath(), ("id-" + key + "\n" + text).getBytes(StandardCharsets.UTF_8));
        works.places.put(key, place);
        works.putBack(jf, new Shelf.Thing(key, null, place));
        JoyFs.Entry e = jf.fs.stat(place);
        works.copied.put(key, e.modified);
        jf.index.put(place, e.size, e.modified, null, "mirror");
        works.old.put(key, new Object[]{place, works.says(new Shelf.Thing(key, null, place)), e.size, e.modified});
    }

    /** What the lists do at each look before the pass: a copy that is missing is written again, unless it was in this very folder. */
    void writeMissing() throws IOException {
        notes.first(jf, works);
        Set<String> here = notes.here(jf, "work");
        for (String k : new ArrayList<>(works.places.keySet())) {
            if (!here.contains(k) && jf.fs.stat(works.places.get(k)) == null) works.putBack(jf, new Shelf.Thing(k, null, null));
        }
    }

    GonePass.Outcome look() throws IOException {
        if (!disk.broken) writeMissing();
        return last = pass.look(jf, clock, date());
    }

    /** Ten minutes and a bit go by, then the app looks. */
    GonePass.Outcome later() throws IOException {
        clock += GonePass.STILL_MS + 1_000;
        return look();
    }

    boolean has(String key) { return works.file(key).isFile(); }

    boolean there(String path) { return new File(folder, path).isFile(); }

    /** What is in the Trash, by the names it had. */
    List<String> trash() {
        List<String> out = new ArrayList<>();
        for (JoyFolder.TrashItem t : jf.trashItems()) out.add(t.originalName());
        java.util.Collections.sort(out);
        return out;
    }

    /** After a case that must keep it: a real deletion of the same work still goes to the Trash. */
    void control(String what, String key) throws IOException {
        look();
        String place = works.places.get(key);
        int before = trash().size();
        if (place != null) away(place);
        look();
        later();
        check(what + "; deleted for real afterwards, it goes to the Trash", !has(key) && trash().size() == before + 1,
                "in the app " + has(key) + ", Trash " + trash());
    }

    // ── the sync tool ────────────────────────────────────────────────────

    /** A deletion: into its own folder, by a rename. */
    void away(String path) throws IOException {
        File to = new File(folder, ".joy-portal/out/" + System.nanoTime() + "-" + Placement.nameOf(path));
        to.getParentFile().mkdirs();
        Files.move(new File(folder, path).toPath(), to.toPath());
    }

    void arrive(String path, String text) throws IOException {
        File in = new File(folder, ".joy-portal/in/0f" + System.nanoTime() + ".arriving"), to = new File(folder, path);
        in.getParentFile().mkdirs();
        to.getParentFile().mkdirs();
        Files.write(in.toPath(), text.getBytes(StandardCharsets.UTF_8));
        Files.move(in.toPath(), to.toPath(), StandardCopyOption.REPLACE_EXISTING);
    }

    void rename(String from, String to) throws IOException {
        File t = new File(folder, to);
        t.getParentFile().mkdirs();
        Files.move(new File(folder, from).toPath(), t.toPath());
    }

    Set<String> visible() {
        Set<String> out = new TreeSet<>();
        for (File f : folder.listFiles()) if (!f.getName().startsWith(".")) out.add(f.getName());
        return out;
    }
}
