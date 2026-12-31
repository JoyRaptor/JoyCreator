package cc.joycreator.foldergone;

import static cc.joycreator.foldergone.GonePassTest.run;
import static cc.joycreator.foldergone.Rig.check;

import com.fadcam.joyfolder.JoyFs;
import com.fadcam.joyfolder.PresetFiles;
import com.fadcam.joyfolder.StorageIds;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;

import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;

/** FOLDER-delete: the sync tool's own record of what it removed and renamed ({@link SyncRecord}). The records are made up here. */
public class SyncRecordTest {

    static final long DAY = 24 * 60 * 60_000L;

    /** A record as the sync tool writes it: whole, then put in place by a rename. */
    static final class Book {
        final Rig r;
        final JsonObject o = new JsonObject();
        final JsonArray removed = new JsonArray(), renamed = new JsonArray();
        String name = "synced-k3f9.json";

        Book(Rig r) {
            this.r = r;
            o.addProperty("v", 1);
            o.addProperty("root", r.folder.getAbsolutePath());
            o.add("removed", removed);
            o.add("renamed", renamed);
        }

        Book removed(String path, long at, long size, long mtime) {
            JsonObject e = new JsonObject();
            e.addProperty("path", path);
            e.addProperty("at", at);
            e.addProperty("size", size);
            e.addProperty("mtime", mtime);
            removed.add(e);
            return this;
        }

        Book removed(String path) { return removed(path, r.date(), 5, 5); }

        Book renamed(String was, String path) { return renamed(was, path, r.date()); }

        Book renamed(String was, String path, long at) {
            JsonObject e = new JsonObject();
            e.addProperty("was", was);
            e.addProperty("path", path);
            e.addProperty("at", at);
            renamed.add(e);
            return this;
        }

        Book to(long complete) throws IOException {
            o.addProperty("complete_to", complete);
            return text(o.toString());
        }

        /** Everything until this moment is in it. */
        Book now() throws IOException { return to(r.date()); }

        Book text(String s) throws IOException {
            r.records.mkdirs();
            File tmp = new File(r.records, name + ".new");
            Files.write(tmp.toPath(), s.getBytes(StandardCharsets.UTF_8));
            Files.move(tmp.toPath(), new File(r.records, name).toPath(), StandardCopyOption.REPLACE_EXISTING);
            return this;
        }
    }

    /** Two works in the folder, both noted. */
    static Rig noted() throws IOException {
        Rig r = new Rig();
        r.make("Dino", "one");
        r.make("Whale", "two");
        r.look();
        return r;
    }

    /** An app without notes, whose copy of Dino went while it was closed; nothing in the folder proves that it was there. */
    static Rig unproved() throws IOException {
        Rig r = new Rig();
        r.make("Dino", "one");
        r.make("Whale", "two");
        r.away("Dino.joybrush");
        r.jf.index.scan(r.jf.fs);
        r.jf.saveIndex();
        r.works.old.clear();
        r.clock += DAY;   // the copies were made before all this
        r.works.copied.replaceAll((k, v) -> r.date() - DAY / 2);
        r.start();
        return r;
    }

    static boolean waits(Rig r) { return r.has("Dino") && r.trash().isEmpty() && !r.there("Dino.joybrush"); }

    static String state(Rig r) { return "in the app " + r.has("Dino") + ", Trash " + r.trash() + ", folder " + r.visible() + ", at " + r.works.places; }

    static void asToday(String what, Rig r) throws IOException {
        r.away("Dino.joybrush");
        r.look();
        r.later();
        check(what + ": noted work goes to the Trash as today", !r.has("Dino") && r.trash().size() == 1, state(r));
    }

    static void writtenAsToday(String what, Rig r) throws IOException {
        r.look();
        check(what + ": unproved work is written as today", r.there("Dino.joybrush") && r.has("Dino"), state(r));
    }

    public static void main(String[] a) {
        run("1: the record does not reach far enough yet", () -> {
            Rig r = noted();
            Book b = new Book(r).now();
            r.clock += 1_000;
            r.away("Dino.joybrush");
            r.look();
            r.later();
            r.later();
            check("noted: neither trashed nor written, however long it is still", waits(r), state(r));
            check("and it is looked at again", r.last.again > 0, r.last.again);
            r.start();
            r.look();
            r.later();
            check("also after a new start", waits(r), state(r));
            b.now();
            r.look();
            check("in neither list and far enough: today's proof decides", !r.has("Dino") && r.trash().size() == 1, state(r));

            r = unproved();
            new Book(r).removed("Dino.joybrush").to(r.date() - 1);
            r.look();
            r.later();
            r.later();
            check("unproved: neither trashed nor written", waits(r), state(r));
            check("and it is looked at again", r.last.again > 0, r.last.again);
        });

        run("1: the moment it was first noticed is kept over a start", () -> {
            Rig r = unproved();
            Book b = new Book(r).to(r.date() - 1);
            r.look();
            long noticed = r.date();
            r.clock += DAY;
            r.start();
            b.removed("Dino.joybrush", noticed, 5, 5).to(noticed + 1);
            r.look();
            r.later();
            check("a record that reaches past it is enough", !r.has("Dino") && r.trash().size() == 1, state(r));
        });

        run("1: exactly at that moment is not later", () -> {
            Rig r = noted();
            r.away("Dino.joybrush");
            new Book(r).removed("Dino.joybrush").now();
            r.look();
            r.later();
            check("it waits", waits(r), state(r));
        });

        run("1: the clock was wrong and is put back", () -> {
            Rig r = noted();
            Book b = new Book(r).now();
            r.away("Dino.joybrush");
            r.notes.wall = () -> r.date() + 400 * DAY;
            r.look();
            r.notes.wall = r::date;
            r.look();
            r.clock += 1_000;
            b.now();
            r.later();
            check("it does not wait for the wrong date", !r.has("Dino") && r.trash().size() == 1, state(r));
        });

        run("1: more than a handful, not far enough", () -> {
            Rig r = new Rig();
            r.make("Stays", "x");
            for (int i = 0; i <= GonePass.HANDFUL; i++) r.make("W" + i, "w" + i);
            r.look();
            Book b = new Book(r).now();
            r.clock += 1_000;
            for (int i = 0; i <= GonePass.HANDFUL; i++) r.away("W" + i + ".joybrush");
            r.look();
            r.later();
            check("nobody is asked yet", r.last.askItems == 0 && r.trash().isEmpty() && r.has("W0"), r.last.askItems + " " + r.trash());
            for (int i = 0; i <= GonePass.HANDFUL; i++) b.removed("W" + i + ".joybrush");
            b.now();
            r.look();
            check("then the person is", r.last.askItems == GonePass.HANDFUL + 1 && r.trash().isEmpty(), r.last.askItems + " " + r.trash());
            r.last = r.pass.answer(r.jf, false, r.date());
            check("and may put them back", r.last.written == GonePass.HANDFUL + 1 && r.there("W0.joybrush"), r.last.written);
            r.look();
            r.later();
            check("which stays so", r.there("W0.joybrush") && r.has("W0") && r.trash().isEmpty(), r.trash());
        });

        run("2: removed by the sync", () -> {
            Rig r = unproved();
            Book b = new Book(r).removed("Dino.joybrush").to(r.date() - 1);
            r.look();
            check("what can't be proved today is not written back", waits(r), state(r));
            r.clock += 1_000;
            b.now();
            r.later();
            check("it goes to the Trash", !r.has("Dino") && r.trash().toString().equals("[Dino.joybrush]"), state(r));
            r.start();
            r.look();
            r.later();
            check("and stays there", !r.there("Dino.joybrush") && !r.has("Dino") && r.has("Whale") && r.there("Whale.joybrush"), state(r));

            r = unproved();
            b = new Book(r).removed("DINO.JoyBrush").to(r.date() + 1);
            r.look();
            check("capitals do not matter: not written back", waits(r), state(r));
            r.later();
            check("and to the Trash", !r.has("Dino") && r.trash().size() == 1, state(r));

            r = noted();
            r.away("Dino.joybrush");
            new Book(r).removed("Dino.joybrush").to(r.date() + 1);
            r.look();
            check("noted work waits for the stillness all the same", waits(r), state(r));
            r.later();
            check("and goes to the Trash", !r.has("Dino") && r.trash().size() == 1, state(r));

            r = noted();
            r.away("Dino.joybrush");
            new Book(r).removed("Dino.joybrush").to(r.date() + 1);
            Files.write(r.works.file("Dino").toPath(), "id-Dino\nmore".getBytes(StandardCharsets.UTF_8));
            r.look();
            r.later();
            check("worked on since: the newer work is kept and written", r.has("Dino") && r.trash().isEmpty()
                    && r.there("Dino.joybrush") && Rig.read(new File(r.folder, "Dino.joybrush")).endsWith("more"), state(r));
        });

        run("2: a new one under an old name", () -> {
            Rig r = unproved();
            r.works.copied.put("Dino", r.date() - 1_000);
            new Book(r).removed("Dino.joybrush", r.date() - 90 * DAY, 5, 5).to(r.date() + 1);
            writtenAsToday("its copy was made after that removal", r);
        });

        run("3: renamed by the sync", () -> {
            Rig r = unproved();
            r.arrive("Trip/Rex.joybrush", "id-Dino\none");
            Book b = new Book(r).renamed("dino.JOYBRUSH", "trip/rex.joybrush").to(r.date() - 1);
            r.look();
            check("not written back under the old name", !r.there("Dino.joybrush") && r.has("Dino"), state(r));
            r.clock += 1_000;
            b.now();
            r.look();
            r.later();
            check("it lives there now", "Trip/Rex.joybrush".equals(r.works.places.get("Dino")) && r.has("Dino") && r.trash().isEmpty()
                    && !r.there("Dino.joybrush"), state(r));

            r = noted();
            r.works.noIds = true;
            r.rename("Dino.joybrush", "Rex.joybrush");
            r.arrive("Rex.joybrush", "id-Dino\nand changed since");
            new Book(r).renamed("Dino.joybrush", "Rex.joybrush").to(r.date() + 1);
            r.look();
            check("one without an id, changed after the rename, is known by the record",
                    "Rex.joybrush".equals(r.works.places.get("Dino")) && r.has("Dino") && !r.there("Dino.joybrush"), state(r));

            r = noted();
            r.works.noIds = true;
            r.rename("Dino.joybrush", "a.joybrush");
            r.rename("a.joybrush", "b.joybrush");
            r.arrive("b.joybrush", "id-Dino\nand changed since");
            new Book(r).renamed("Dino.joybrush", "a.joybrush").renamed("a.joybrush", "b.joybrush").to(r.date() + 1);
            r.look();
            check("renamed twice", "b.joybrush".equals(r.works.places.get("Dino")), state(r));

            r = noted();
            r.away("Dino.joybrush");
            new Book(r).renamed("Dino.joybrush", "Rex.joybrush").to(r.date() + 1);
            r.look();
            r.later();
            check("its new place is empty: neither trashed nor written", waits(r), state(r));

            r = unproved();
            new Book(r).renamed("Dino.joybrush", "Rex.joybrush").to(r.date() + 1);
            r.look();
            r.later();
            check("the same without a note", waits(r), state(r));

            r = noted();
            r.away("Dino.joybrush");
            r.arrive("Rex.joybrush", "id-Rex\nanother one");
            new Book(r).renamed("Dino.joybrush", "Rex.joybrush").to(r.date() + 1);
            r.look();
            r.later();
            check("another drawing lies there: it is not taken for it, and nothing is trashed", waits(r)
                    && "Dino.joybrush".equals(r.works.places.get("Dino")), state(r));

            r = unproved();
            new Book(r).renamed("Dino.joybrush", "Rex.joybrush").removed("Rex.joybrush").to(r.date() + 1);
            r.look();
            r.later();
            check("renamed, then removed: the Trash", !r.has("Dino") && r.trash().size() == 1, state(r));

            r = noted();
            r.works.noIds = true;
            Files.delete(new File(r.folder, "Dino.joybrush").toPath());
            r.arrive("DINO.joybrush", "id-Dino\nand changed since");
            new Book(r).renamed("Dino.joybrush", "DINO.joybrush").to(r.date() + 1);
            r.look();
            check("only its capitals changed", "DINO.joybrush".equals(r.works.places.get("Dino")) && r.has("Dino"), state(r));
        });

        run("3b: it is on its way back to its own place", () -> {
            for (Rig r : new Rig[]{noted(), unproved()}) {
                String text = "id-Dino\none";
                if (r.there("Dino.joybrush")) r.away("Dino.joybrush");
                Book b = new Book(r).renamed("Dino.joybrush", "Dino.joybrush").to(r.date() + 1);
                r.look();
                r.later();
                r.later();
                check("neither trashed nor written, although the record reaches far enough", waits(r), state(r));
                r.arrive("Dino.joybrush", text);
                r.look();
                r.later();
                check("it is there again: as if nothing had been", r.has("Dino") && r.trash().isEmpty() && r.there("Dino.joybrush"), state(r));
                b.renamed.remove(0);
                r.away("Dino.joybrush");
                b.removed("Dino.joybrush").to(r.date() + DAY);
                r.look();
                r.later();
                check("and removed later: the Trash", !r.has("Dino") && r.trash().size() == 1, state(r));
            }
        });

        run("4: a file lies there again", () -> {
            Rig r = noted();
            String text = Rig.read(new File(r.folder, "Dino.joybrush"));
            r.away("Dino.joybrush");
            new Book(r).removed("Dino.joybrush").to(r.date() + DAY);
            r.look();
            r.arrive("Dino.joybrush", text);
            r.look();
            r.later();
            check("nothing is trashed", r.has("Dino") && r.trash().isEmpty() && r.there("Dino.joybrush"), state(r));

            // It was seen there after that removal, and not in step, so there is no note of it; then it goes without the sync's doing.
            r = unproved();
            r.works.copied.clear();
            r.arrive("Dino.joybrush", "id-Dino\nnot in step");
            Book b = new Book(r).removed("Dino.joybrush").to(r.date() + 1);
            r.look();
            r.later();
            r.later();
            r.away("Dino.joybrush");
            r.start();
            b.to(r.date() + 1);
            writtenAsToday("the old line says nothing of a later loss", r);
            r.later();
            check("and it is not trashed", r.has("Dino") && r.trash().isEmpty(), state(r));
        });

        run("5: a rename that came as made and deleted", () -> {
            Rig r = noted();
            r.works.noIds = true;
            JoyFs.Entry was = r.jf.fs.stat("Dino.joybrush");
            r.away("Dino.joybrush");
            r.arrive("Trip/Rex.joybrush", "id-Rex\nxyz");   // as long as it was, said otherwise
            File rex = new File(r.folder, "Trip/Rex.joybrush");
            rex.setLastModified(was.modified);
            Files.write(rex.toPath(), java.util.Arrays.copyOf("id-Rex\nxyz".getBytes(StandardCharsets.UTF_8), (int) was.size));
            rex.setLastModified(was.modified);
            new Book(r).removed("Dino.joybrush", r.date(), was.size, rex.lastModified()).to(r.date() + 1);
            r.look();
            r.later();
            check("the new file of the same size and date is that one", "Trip/Rex.joybrush".equals(r.works.places.get("Dino"))
                    && r.has("Dino") && r.trash().isEmpty(), state(r));

            r = noted();
            r.works.noIds = true;
            was = r.jf.fs.stat("Dino.joybrush");
            r.away("Dino.joybrush");
            r.arrive("Rex.joybrush", "id-Rex\nof another size altogether");
            new File(r.folder, "Rex.joybrush").setLastModified(was.modified);
            new Book(r).removed("Dino.joybrush", r.date(), was.size, was.modified).to(r.date() + 1);
            r.look();
            r.later();
            check("another size: it is not, and the Trash has it", !r.has("Dino") && r.trash().size() == 1, state(r));

            r = noted();
            was = r.jf.fs.stat("Dino.joybrush");
            r.away("Dino.joybrush");
            r.arrive("Rex.joybrush", "id-Rexy\non".substring(0, (int) was.size - 0 > 10 ? 10 : (int) was.size));
            File other = new File(r.folder, "Rex.joybrush");
            other.setLastModified(was.modified);
            new Book(r).removed("Dino.joybrush", r.date(), other.length(), other.lastModified()).to(r.date() + 1);
            r.look();
            r.later();
            check("the same size and date but another id: it is not", !r.has("Dino") && r.trash().size() == 1, state(r));
        });

        run("6: in neither list", () -> {
            Rig r = noted();
            new Book(r).removed("Another.joybrush").to(r.date() + DAY);
            asToday("the sync did not do it", r);
            r = unproved();
            new Book(r).to(r.date() + 1);
            writtenAsToday("the sync did not do it", r);
        });

        run("7: a record that says nothing", () -> {
            String[][] bad = {{"not there", null}, {"empty", ""}, {"cut off", "{\"v\":1,\"root\":\"/sd"}, {"not an object", "[1,2]"},
                    {"another v", "v2"}, {"no v", "nov"}, {"no complete_to", "noc"}, {"a line without a path", "nop"}, {"a list missing", "nol"}};
            for (String[] c : bad) for (boolean proved : new boolean[]{true, false}) {
                Rig r = proved ? noted() : unproved();
                if (c[1] != null) {
                    Book b = new Book(r).removed("Dino.joybrush");
                    b.o.addProperty("complete_to", 1);   // read, it would keep everything waiting
                    if (c[1].equals("v2")) b.o.addProperty("v", 2);
                    if (c[1].equals("nov")) b.o.remove("v");
                    if (c[1].equals("noc")) b.o.remove("complete_to");
                    if (c[1].equals("nop")) b.removed.get(0).getAsJsonObject().remove("path");
                    if (c[1].equals("nol")) b.o.remove("renamed");
                    b.text(c[1].length() == 2 || c[1].startsWith("no") ? b.o.toString() : c[1]);
                }
                if (proved) asToday(c[0], r); else writtenAsToday(c[0], r);
            }
        });

        run("a root that is not this folder", () -> {
            Rig r = unproved();
            Book b = new Book(r).removed("Dino.joybrush");
            b.o.addProperty("root", "/sdcard/Another folder");
            b.to(r.date() + 1);
            writtenAsToday("another folder's record", r);

            r = unproved();
            b = new Book(r).removed("Dino.joybrush");
            b.o.addProperty("root", "/sdcard/Another folder");
            b.name = "synced-aaaa.json";
            b.to(r.date() + 5);
            b = new Book(r).removed("Dino.joybrush");
            b.name = "synced-bbbb.json";
            b.to(r.date() + 1);
            r.look();
            r.later();
            check("two records: the one of this folder is read", !r.has("Dino") && r.trash().size() == 1, state(r));

            r = unproved();
            r.disk.disk = null;
            new Book(r).removed("Dino.joybrush").to(r.date() + 1);
            writtenAsToday("where the folder lies can't be told", r);

            check("the same folder, spelled two ways", StorageIds.sameFolder("/sdcard/Joy Creator", StorageIds.diskPath("primary:Joy Creator"))
                    && StorageIds.sameFolder("/storage/emulated/0/Joy Creator/", "/sdcard/Joy Creator")
                    && StorageIds.sameFolder("/storage/1A2B-3C4D/Art", StorageIds.diskPath("1A2B-3C4D:Art"))
                    && StorageIds.sameFolder("/sdcard/Documents/Joy", StorageIds.diskPath("home:Joy")), "");
            check("another folder is another", !StorageIds.sameFolder("/sdcard/Joy Creator", "/sdcard/Joy Creator 2")
                    && !StorageIds.sameFolder("/sdcard/Joy Creator", "/storage/1A2B-3C4D/Joy Creator")
                    && !StorageIds.sameFolder("/sdcard", "/sdcard/Joy Creator") && !StorageIds.sameFolder(null, null)
                    && StorageIds.diskPath("msf:1234/x") == null && StorageIds.diskPath("no colon") == null, "");
        });

        run("the record is replaced while it is read", () -> {
            Rig r = unproved();
            Book b = new Book(r).removed("Dino.joybrush").to(r.date() + 1);
            StringBuilder long_ = new StringBuilder();
            for (int i = 0; i < 20_000; i++) b.removed("Old/" + i + ".joybrush");
            b.to(r.date() + 1);
            File f = new File(r.records, b.name);
            SyncRecord.opens = file -> new InputStream() {
                final InputStream in = new FileInputStream(file);
                int n;

                @Override public int read() throws IOException {
                    if (++n == 5_000) replaced(f);
                    return in.read();
                }

                @Override public void close() throws IOException { in.close(); }
            };
            try {
                writtenAsToday("half of one and half of another is no record", r);
            } finally {
                SyncRecord.opens = FileInputStream::new;
            }

            Rig s = noted();
            Book two = new Book(s).now();
            s.clock += 1_000;
            s.away("Dino.joybrush");
            s.look();
            two.removed("Dino.joybrush").now();
            s.later();
            check("the next look reads the new one", waits(s) || !s.has("Dino"), state(s));
            two.now();
            s.later();
            check("and judges by it", !s.has("Dino") && s.trash().size() == 1, state(s));
            check("it is never written by this app", !new File(s.records, two.name + ".new").exists() && s.records.list().length == 1,
                    java.util.Arrays.toString(s.records.list()));
        });

        run("projects and presets", () -> {
            Rig r = ShelvesTest.rig();
            ShelvesTest.project(r, "p1", "Promo", 0);
            ShelvesTest.studio.last.clear();   // nothing is known of its last copy
            Files.delete(new File(r.folder, "Promo/Promo.joyproject").toPath());
            Book b = new Book(r).removed("Promo/Promo.joyproject").to(r.date() + 1);
            r.notes.first(r.jf, r.more[0]);
            check("a project that can't be proved is held back", r.notes.here(r.jf, ProjectShelf.KIND).contains("p1"),
                    r.notes.here(r.jf, ProjectShelf.KIND));
            r.look();
            r.later();
            check("and goes to the Trash", !ShelvesTest.inApp("p1") && r.trash().toString().equals("[Promo.joyproject]"), r.trash());

            r = ShelvesTest.rig();
            JsonObject look = new JsonObject();
            look.addProperty("warm", 3);
            JsonObject all = new JsonObject();
            all.add("Sunset", look);
            ShelvesTest.presets.write(PresetFiles.Kind.GRADE, all.toString());
            ShelvesTest.sync(r);
            r.look();
            String place = PresetFiles.usualPlace(PresetFiles.Kind.GRADE, "Sunset");
            r.away(place);
            new Book(r).to(r.date() - 1);
            ShelvesTest.sync(r);
            r.look();
            r.later();
            check("a preset waits for the record", ShelvesTest.preset("Sunset") && r.trash().isEmpty() && !r.there(place), r.trash());
            new Book(r).removed(place).now();
            ShelvesTest.sync(r);
            r.clock += 1;
            r.look();
            r.later();
            check("then it goes to the Trash", !ShelvesTest.preset("Sunset") && r.trash().size() == 1, r.trash());
        });

        System.out.println("SyncRecord: " + Rig.passed + " passed, " + Rig.failed + " failed");
        if (Rig.failed > 0) System.exit(1);
    }

    /** On a phone the reader keeps the old file; where it can't be replaced under a reader, it is cut and written over. */
    static void replaced(File f) throws IOException {
        Files.write(f.toPath(), "{\"v\":1,\"removed\":[{\"pa".getBytes(StandardCharsets.UTF_8));
    }
}