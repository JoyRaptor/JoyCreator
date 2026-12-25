import com.fadcam.joyfolder.FileJoyFs;
import com.fadcam.model.TrashItem;
import com.fadcam.utils.TrashStore;

import java.io.File;
import java.io.FileOutputStream;
import java.io.FilterOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * REB-TRASH: the rewritten Trash store against a Trash written by the old app (FadCam's TrashManager): the same folders, the same
 * list file and the same field names. Old trash must still list and restore, a list that does not read falls back to its backup,
 * and nothing is deleted before its time. Plain JVM: bash tools/jvm-harness/run-trashstore.sh
 */
public class TrashStoreTest {
    static int pass, fail;
    static final long DAY = 86_400_000L, NOW = 1_765_000_000_000L;
    static final int NEVER = -1, THIRTY_DAYS = 30 * 24 * 60;

    static void check(String what, boolean ok) {
        if (ok) pass++;
        else fail++;
        System.out.println((ok ? "PASS  " : "FAIL  ") + what);
    }

    static File tmp;

    static File fresh(String name) throws IOException {
        File d = new File(tmp, name);
        d.mkdirs();
        return d;
    }

    static void write(File f, String s) throws IOException {
        f.getParentFile().mkdirs();
        try (FileOutputStream o = new FileOutputStream(f)) {
            o.write(s.getBytes(StandardCharsets.UTF_8));
        }
    }

    /** The file's text, or null when it is not there (a check then fails instead of the run stopping). */
    static String text(File f) throws IOException {
        if (!f.isFile()) return null;
        return new String(Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8);
    }

    /** A Trash as the old app left it: two recordings in VideoRecordings/, one old item at the root with no size, one evidence picture. */
    static TrashStore oldTrash(String name, long[] ages) throws IOException {
        File home = fresh(name), dir = new File(home, "ext/Trash"), list = new File(home, "files/trash_metadata.json");
        write(new File(dir, "VideoRecordings/a.mp4"), "AAAA");
        write(new File(dir, "VideoRecordings/a (1).mp4"), "BB");
        write(new File(dir, "old.mp4"), "CCC");
        write(new File(dir, "ForensicsEvidence/shot.jpg"), "D");
        write(list, "[{\"originalUriString\":\"file:///sdcard/Android/data/x/files/FadCam/a.mp4\",\"originalDisplayName\":\"a.mp4\",\"trashFileName\":\"VideoRecordings/a.mp4\",\"dateTrashed\":" + (NOW - ages[0]) + ",\"isFromSaf\":false,\"sizeBytes\":4},"
                + "{\"originalUriString\":\"content://tree/primary%3AMovies/a.mp4\",\"originalDisplayName\":\"a.mp4\",\"trashFileName\":\"VideoRecordings/a (1).mp4\",\"dateTrashed\":" + (NOW - ages[1]) + ",\"isFromSaf\":true,\"sizeBytes\":2},"
                + "{\"originalUriString\":\"file:///sdcard/FadCam/old.mp4\",\"originalDisplayName\":\"old.mp4\",\"trashFileName\":\"old.mp4\",\"dateTrashed\":" + (NOW - ages[2]) + ",\"isFromSaf\":false},"
                + "{\"originalUriString\":\"file:///x/shot.jpg\",\"originalDisplayName\":\"shot.jpg\",\"trashFileName\":\"ForensicsEvidence/shot.jpg\",\"dateTrashed\":" + (NOW - ages[3]) + ",\"isFromSaf\":false,\"sizeBytes\":1}]");
        return new TrashStore(dir, list);
    }

    static TrashItem named(List<TrashItem> l, String trashName) {
        for (TrashItem it : l) if (it.getTrashFileName().equals(trashName)) return it;
        return null;
    }

    public static void main(String[] a) throws Exception {
        tmp = Files.createTempDirectory("trashstore").toFile();
        long[] ages = {DAY, 2 * DAY, 40 * DAY, 3 * DAY};

        // ── an old Trash lists as it was ──
        TrashStore s = oldTrash("lists", ages);
        List<TrashItem> l = s.load();
        check("an old Trash list reads: four items", l.size() == 4);
        TrashItem old = named(l, "old.mp4");
        check("an item from before sizes existed reads, size 0", old != null && old.getSizeBytes() == 0 && old.getOriginalDisplayName().equals("old.mp4"));
        TrashItem saf = named(l, "VideoRecordings/a (1).mp4");
        check("the SAF flag and the original address read back", saf != null && saf.isFromSaf() && saf.getOriginalUriString().startsWith("content://"));
        check("each item's file is where the list says (kind folder and root)", s.fileOf(named(l, "VideoRecordings/a.mp4")).isFile() && s.fileOf(old).isFile());

        // ── restore to a folder ──
        File out = fresh("restored");
        write(new File(out, "a.mp4"), "already here");
        List<File> heard = new ArrayList<>();
        boolean ok = s.restore(Arrays.asList(named(l, "VideoRecordings/a.mp4"), old), TrashStore.intoFolder(out, heard::add));
        check("restore of two old items succeeds", ok);
        check("a taken name restores beside it as a (1).mp4, its bytes intact", "AAAA".equals(text(new File(out, "a (1).mp4"))) && "already here".equals(text(new File(out, "a.mp4"))));
        check("the old root-level item restores under its own name", "CCC".equals(text(new File(out, "old.mp4"))));
        check("restored files leave the Trash folder", !new File(s.dir, "VideoRecordings/a.mp4").exists() && !new File(s.dir, "old.mp4").exists());
        check("the folder sink tells about each restored file", heard.size() == 2);
        List<TrashItem> after = s.load();
        check("their rows are gone, the other two stay", after.size() == 2 && named(after, "VideoRecordings/a (1).mp4") != null && named(after, "ForensicsEvidence/shot.jpg") != null);

        // a row whose file has gone: said as gone, never as restored, and kept until the person clears it (12-22)
        new File(s.dir, "ForensicsEvidence/shot.jpg").delete();
        TrashItem lost = named(after, "ForensicsEvidence/shot.jpg");
        check("restoring an item whose file is gone is not a success, and its row stays", !s.restore(Arrays.asList(lost), TrashStore.intoFolder(out, null)) && s.load().size() == 2);
        write(new File(s.dir, "extra.mp4"), "EXTRA");
        TrashItem there = new TrashItem("file:///x/extra.mp4", "extra.mp4", "extra.mp4", NOW, false, 5);
        s.add(there);
        TrashStore.Restored r = s.restoreCounted(Arrays.asList(lost, there), TrashStore.intoFolder(out, null));
        check("of two, one gone: one came back, one is told as gone", r.back == 1 && r.gone.size() == 1 && r.gone.get(0).equals(lost) && r.ok && !r.all());
        TrashItem live = named(s.load(), "VideoRecordings/a (1).mp4");
        check("clearing drops only the entry whose file is gone", s.clearGone(Arrays.asList(lost, live)) == 1 && s.load().size() == 1 && s.fileOf(live).isFile());
        TrashStore away = new TrashStore(new File(s.dir, "not there"), s.list);
        check("with the Trash folder itself away nothing is called gone or cleared", !away.isGone(live) && away.clearGone(Arrays.asList(live)) == 0 && s.load().size() == 1);
        // a sink that refuses: the row stays, the call says so
        TrashItem left = s.load().get(0);
        check("a restore the sink refuses keeps the row and reports failure", !s.restore(Arrays.asList(left), (it, f) -> false) && s.load().size() == 1 && s.fileOf(left).isFile());
        check("a sink that throws keeps the row too", !s.restore(Arrays.asList(left), (it, f) -> { throw new IOException("no room"); }) && s.load().size() == 1);

        // ── Undo: back to the very place it came from (edge hunt 12-22) ──
        File undo = fresh("undo"), rec = new File(undo, "Joy Creator/Camera/my take 1.mp4"), other = new File(undo, "fallback");
        rec.getParentFile().mkdirs();
        write(rec, "TAKE");
        TrashStore us = new TrashStore(new File(undo, "Trash"), new File(undo, "files/trash_metadata.json"));
        String un = us.moveIn(rec, "my take 1.mp4", "VideoRecordings", null);
        us.add(new TrashItem(rec.toURI().toString(), "my take 1.mp4", un, NOW, false, 4));
        check("undo puts a recording back under its old path", us.restore(us.load(), TrashStore.whereItWas(other)) && "TAKE".equals(text(rec)) && us.load().isEmpty());
        write(new File(us.dir, "saf.mp4"), "SAF");
        us.add(new TrashItem("content://some.app/doc/1", "saf.mp4", "saf.mp4", NOW, true, 3));
        check("one from a link that is no plain place goes to the app's folder", us.restore(us.load(), TrashStore.whereItWas(other)) && "SAF".equals(text(new File(other, "saf.mp4"))));

        // ── a list that does not read never counts as an empty Trash ──
        s = oldTrash("backup", ages);
        check("saving keeps the list as it was as the backup", s.save(s.load().subList(0, 3)) && TrashStoreRead.count(new File(s.list.getPath() + ".bak")) == 4);
        write(s.list, "");
        check("a list cut to 0 bytes reads its backup (4 items)", s.load().size() == 4);
        write(s.list, "[{\"originalDisplayName\":");
        check("a half-written list reads its backup", s.load().size() == 4);
        s.list.delete();
        check("a missing list reads its backup", s.load().size() == 4);
        check("a save over a list that did not read keeps the good backup", s.save(new ArrayList<>(s.load())) && TrashStoreRead.count(new File(s.list.getPath() + ".bak")) == 4);
        File none = fresh("none");
        check("no list and no backup: an empty Trash", new TrashStore(new File(none, "Trash"), new File(none, "trash_metadata.json")).load().isEmpty());

        // ── the file names on disk are the old app's ──
        s = oldTrash("names", ages);
        s.save(s.load());
        String saved = text(s.list);
        boolean names = true;
        for (String f : new String[]{"\"originalUriString\"", "\"originalDisplayName\"", "\"trashFileName\"", "\"dateTrashed\"", "\"isFromSaf\"", "\"sizeBytes\""})
            names &= saved.contains(f);
        check("a list saved now keeps the six field names the old app reads", names);
        check("the save leaves no .tmp behind", !new File(s.list.getPath() + ".tmp").exists());

        // ── nothing before its time ──
        s = oldTrash("never", ages);
        check("keep forever (-1) deletes nothing, even a 40-day-old item", s.expire(NOW, NEVER, NEVER) == 0 && s.load().size() == 4 && new File(s.dir, "old.mp4").isFile());
        check("a negative rule other than forever deletes nothing either", s.expire(NOW, -5, NEVER) == 0 && s.load().size() == 4);
        check("30 days deletes only the 40-day-old item", s.expire(NOW, THIRTY_DAYS, NEVER) == 1 && s.load().size() == 3 && !new File(s.dir, "old.mp4").exists());
        check("...and the younger files are untouched", new File(s.dir, "VideoRecordings/a.mp4").isFile() && new File(s.dir, "ForensicsEvidence/shot.jpg").isFile());
        s = oldTrash("edge", new long[]{DAY, DAY, DAY, DAY});
        check("an item exactly one day old is kept by a one-day rule (strictly older goes)", s.expire(NOW, 24 * 60, NEVER) == 0 && s.load().size() == 4);
        check("one millisecond older and it goes", s.expire(NOW + 1, 24 * 60, NEVER) == 4 && s.load().isEmpty());
        s = oldTrash("atonce", ages);
        check("delete at once (0) empties every row and file", s.expire(NOW, 0, NEVER) == 4 && s.load().isEmpty() && !new File(s.dir, "VideoRecordings/a.mp4").exists());

        // ── delete and empty ──
        s = oldTrash("delete", ages);
        l = s.load();
        check("delete forever removes the file and the row", s.delete(Arrays.asList(named(l, "VideoRecordings/a.mp4"))) && s.load().size() == 3 && !new File(s.dir, "VideoRecordings/a.mp4").exists());
        check("...and leaves the others' files", new File(s.dir, "VideoRecordings/a (1).mp4").isFile());
        write(new File(s.dir, "stray/unlisted.bin"), "x");
        check("empty all clears every row", s.emptyAll() && s.load().isEmpty());
        File[] left2 = s.dir.listFiles();
        check("empty all clears the folder, unlisted files too", left2 == null || left2.length == 0);

        // ── a file put in ──
        File home = fresh("in"), src = new File(home, "rec.mp4");
        write(src, "REC");
        s = new TrashStore(new File(home, "Trash"), new File(home, "trash_metadata.json"));
        write(new File(s.dir, "VideoRecordings/rec.mp4"), "older one");
        long[] seen = {0};
        String name = s.moveIn(src, "rec.mp4", "VideoRecordings", (c, t) -> seen[0] = c);
        check("a file moved in takes a free name beside a namesake: VideoRecordings/rec (1).mp4", "VideoRecordings/rec (1).mp4".equals(name));
        check("...the original is gone and the Trash copy holds its bytes", !src.exists() && "REC".equals(text(new File(s.dir, name))));
        check("a missing source is refused, nothing listed", s.moveIn(new File(home, "nope.mp4"), "nope.mp4", "VideoRecordings", null) == null && s.load().isEmpty());
        check("a row added after the move saves and lists", s.add(new TrashItem(src.toURI().toString(), "rec.mp4", name, NOW, false, 3)) && s.load().size() == 1);
        check("a blank kind folder puts the file at the Trash's root", s.freeName("x.mp4", " ").equals("x.mp4"));
        check("names past 1000 clashes fall back to a random name with the extension", TrashStore.uniqueIn(fullDir(), "c.mp4", 3).endsWith(".mp4") && !TrashStore.uniqueIn(fullDir(), "c.mp4", 3).startsWith("c ("));

        // ── a crash part-way loses nothing ──
        home = fresh("crash");
        src = new File(home, "take.mp4");
        write(src, "TAKE-BYTES");
        s = new TrashStore(new File(home, "Trash"), new File(home, "trash_metadata.json"));
        s.moveByCopy = true;                                                // as across volumes: the copy route
        String crashed = null;
        try {
            crashed = s.moveIn(src, "take.mp4", "VideoRecordings", (c, t) -> { throw new IllegalStateException("app killed mid-copy"); });
        } catch (RuntimeException e) {
            crashed = "threw";
        }
        check("a move killed mid-copy reports nothing moved", crashed == null);
        check("...the original recording is untouched", "TAKE-BYTES".equals(text(src)));
        File[] kind = new File(s.dir, "VideoRecordings").listFiles();
        check("...and no half copy is left in the Trash", kind == null || kind.length == 0);
        check("...and nothing is listed", s.load().isEmpty());
        String whole = s.moveIn(src, "take.mp4", "VideoRecordings", null);
        check("the copy route, run whole, moves it: original gone, Trash copy complete", whole != null && !src.exists() && "TAKE-BYTES".equals(text(new File(s.dir, whole))));

        // the list cannot be saved (a full phone): the file stays in the Trash folder, unlisted but there
        home = fresh("nosave");
        File blocker = new File(home, "files");
        write(blocker, "a file where the list's folder should be");
        s = new TrashStore(new File(home, "Trash"), new File(blocker, "trash_metadata.json"));
        src = new File(home, "rec2.mp4");
        write(src, "REC2");
        name = s.moveIn(src, "rec2.mp4", "VideoRecordings", null);
        check("a row that will not save is reported", !s.add(new TrashItem(src.toURI().toString(), "rec2.mp4", name, NOW, false, 4)));
        check("...and the moved file is NOT deleted (it is the only copy)", "REC2".equals(text(new File(s.dir, name))));

        // a save killed part-way: a half-written .tmp beside the list, or the list already moved to .bak
        s = oldTrash("savecrash", ages);
        write(new File(s.list.getPath() + ".tmp"), "[{\"originalDisplayName\":\"half");
        check("a half-written .tmp left by a crash is ignored: the list reads all four", s.load().size() == 4);
        check("...and the next save replaces it", s.save(s.load()) && !new File(s.list.getPath() + ".tmp").exists() && s.load().size() == 4);
        s.list.renameTo(new File(s.list.getPath() + ".bak"));               // killed between "old list to .bak" and ".tmp into place"
        check("killed between the two renames: the backup holds the whole list", s.load().size() == 4);

        undoOutside();

        System.out.println("hundreds in one go");
        manyAtOnce();

        System.out.println(fail == 0 ? "TrashStoreTest: all " + pass + " passed" : "TrashStoreTest: " + fail + " FAILED of " + (pass + fail));
        System.exit(fail == 0 ? 0 : 1);
    }

    /** A picked folder that is full after a few bytes, that will not rename, or that has been taken back. */
    static class Picked extends FileJoyFs {
        int room = Integer.MAX_VALUE;
        boolean noRename, taken, saysNoSize, cutsShort, noReading;
        String appears, appearsAtCreate;

        Picked(File root) { super(root); }

        private void ask() { if (taken) throw new IllegalStateException("permission taken back"); }

        @Override public List<Entry> list(String d) { ask(); return super.list(d); }
        @Override public Entry stat(String r) {
            ask();
            Entry e = super.stat(r);
            return e == null || !saysNoSize ? e : new Entry(e.name, e.dir, 0, e.modified);
        }

        @Override public InputStream open(String r) throws IOException {
            if (noReading) throw new IOException("cannot be read back");
            return super.open(r);
        }

        @Override public boolean rename(String r, String n) {
            if (noRename) throw new UnsupportedOperationException("Rename not supported");
            if (appears != null) {
                try {
                    write(new File(root(), appears), "JUST FILMED");
                } catch (IOException e) {
                    throw new IllegalStateException(e);
                }
            }
            return super.rename(r, n);
        }

        @Override public OutputStream create(String rel) throws IOException {
            ask();
            if (rel.equals(appearsAtCreate)) {
                write(new File(root(), rel), "JUST FILMED");
                throw new IOException("could not be made");
            }
            OutputStream o = super.create(rel);
            return new FilterOutputStream(o) {
                @Override public void write(byte[] b, int off, int len) throws IOException {
                    int n = Math.min(len, room);
                    o.write(b, off, n);
                    room -= n;
                    if (n < len && !cutsShort) throw new IOException("ENOSPC");
                }
            };
        }
    }

    static String names(File dir) {
        String[] n = dir.list();
        if (n == null) return "-";
        Arrays.sort(n);
        return String.join(",", n);
    }

    /** Undo of a Trash for a recording outside the Joy Creator folder (12-25): in the app's own folder, or in one the person picked. */
    static void undoOutside() throws IOException {
        System.out.println("undo, recordings outside the Joy Creator folder");
        // the app's own old folder
        File home = fresh("outside own"), old = new File(home, "FadCam/Camera/Back/FadCam_1.mp4"), app = new File(home, "Joy Creator");
        long filmed = 1_600_000_000_000L;
        for (boolean copied : new boolean[]{false, true}) {
            TrashStore s = new TrashStore(new File(home, "Trash"), new File(home, "list.json"));
            s.moveByCopy = copied;
            write(old, "FILM");
            old.setLastModified(filmed);
            String in = s.moveIn(old, old.getName(), "VideoRecordings", null);
            s.add(new TrashItem(old.toURI().toString(), old.getName(), in, NOW, false, 4));
            List<String[]> else1 = new ArrayList<>();
            TrashStore.Restored r = s.restoreCounted(s.load(), TrashStore.whereItWas(app, else1));
            check("own: back in its place under its name" + (copied ? " (copied to the Trash)" : ""), r.back == 1 && "FILM".equals(text(old)) && else1.isEmpty());
            check("own: with the date it was filmed" + (copied ? " (copied to the Trash)" : ""), old.lastModified() == filmed);
            in = s.moveIn(old, old.getName(), "VideoRecordings", null);
            s.add(new TrashItem(old.toURI().toString(), old.getName(), in, NOW, false, 4));
            write(old, "NEW ONE");
            r = s.restoreCounted(s.load(), TrashStore.whereItWas(app, else1));
            check("own: a new file under its name is left as it is, both are there", r.back == 1 && "NEW ONE".equals(text(old)) && "FILM".equals(text(new File(old.getParentFile(), "FadCam_1 (1).mp4"))));
            check("own: and the new name is told", else1.size() == 1 && else1.get(0)[1].endsWith("/FadCam_1 (1).mp4") && else1.get(0)[0].endsWith("/FadCam_1.mp4"));
            new File(old.getParentFile(), "FadCam_1 (1).mp4").delete();
        }

        // a folder the person picked
        File p = fresh("outside picked");
        File card = new File(p, "card");
        TrashStore s = new TrashStore(new File(p, "Trash"), new File(p, "list.json"));
        String film = "0123456789", rel = "Camera/Back/a.mp4";
        TrashItem older = new TrashItem("content://x/older.mp4", "older.mp4", "VideoRecordings/older.mp4", NOW - DAY, true, 5);
        TrashItem it = new TrashItem("content://x/a.mp4", "a.mp4", "VideoRecordings/a.mp4", NOW, true, 10);
        write(s.fileOf(older), "OLDER");
        write(s.fileOf(it), film);
        s.save(new ArrayList<>(Arrays.asList(older, it)));
        List<TrashItem> one = Arrays.asList(it);
        java.util.function.Function<TrashItem, String> was = x -> rel;
        List<String[]> away = new ArrayList<>();
        new File(card, "Camera/Back").mkdirs();

        Picked fs = new Picked(card);
        fs.room = 4;
        TrashStore.Restored r = null;
        r = tried(s, one, TrashStore.intoPicked(fs, was, away));
        check("picked, phone full: not counted as back, told", r != null && r.back == 0 && !r.ok);
        check("picked, phone full: no half film is left behind", names(card).equals("Camera") && names(new File(card, "Camera/Back")).isEmpty());
        check("picked, phone full: the film and its row stay in the Trash", film.equals(text(s.fileOf(it))) && s.load().contains(it));

        fs = new Picked(card);
        fs.taken = true;
        r = tried(s, one, TrashStore.intoPicked(fs, was, away));
        check("picked, permission taken back: told, not a crash", r != null && r.back == 0 && !r.ok);
        check("picked, permission taken back: the film and its row stay", film.equals(text(s.fileOf(it))) && s.load().contains(it));

        for (boolean noRename : new boolean[]{false, true}) {
            String how = noRename ? " (a folder that cannot rename)" : "";
            delete(card);
            new File(card, "Camera/Back").mkdirs();
            write(new File(card, "Camera/Back/A.mp4"), "NEW ONE");
            write(s.fileOf(it), film);
            s.save(new ArrayList<>(Arrays.asList(older, it)));
            away.clear();
            fs = new Picked(card);
            fs.noRename = noRename;
            r = tried(s, one, TrashStore.intoPicked(fs, was, away));
            check("picked: a new file under its name (A.mp4 for a.mp4) is left as it is, both are there" + how, r != null && r.back == 1
                    && "NEW ONE".equals(text(new File(card, "Camera/Back/A.mp4"))) && film.equals(text(new File(card, "Camera/Back/a (1).mp4"))));
            check("picked: the new name is told" + how, away.size() == 1 && away.get(0)[1].equals("Camera/Back/a (1).mp4"));
            check("picked: only what was asked comes back, the older one stays" + how, s.load().equals(Arrays.asList(older)) && "OLDER".equals(text(s.fileOf(older))));
        }

        delete(card);
        fs = new Picked(card);
        fs.appears = rel;
        write(s.fileOf(it), film);
        s.save(new ArrayList<>(Arrays.asList(older, it)));
        r = tried(s, one, TrashStore.intoPicked(fs, was, away));
        check("picked: a file that takes the name while it is written is not written over; the film stays in the Trash", r != null && r.back == 0 && !r.ok
                && "JUST FILMED".equals(text(new File(card, rel))) && film.equals(text(s.fileOf(it))) && s.load().contains(it));

        delete(card);
        write(s.fileOf(it), film);
        s.save(new ArrayList<>(Arrays.asList(older, it)));
        away.clear();
        r = tried(s, one, TrashStore.intoPicked(new Picked(card), was, away));
        check("picked: back in its own folder, made again, and nothing else to tell", r != null && r.back == 1 && film.equals(text(new File(card, rel))) && away.isEmpty()
                && names(new File(card, "Camera/Back")).equals("a.mp4") && names(card).equals("Camera"));

        write(s.fileOf(it), film);
        s.save(new ArrayList<>(Arrays.asList(older, it)));
        r = tried(s, one, TrashStore.intoPicked(new Picked(card), x -> null, away));
        check("picked: from another folder than the one picked now: at its top, and that is told", r != null && r.back == 1 && film.equals(text(new File(card, "a.mp4")))
                && away.size() == 1 && away.get(0)[0].contains("/") && away.get(0)[1].equals("a.mp4"));

        // a folder that does not say how big a file is
        for (int how = 0; how < 3; how++) {
            delete(card);
            new File(card, "Camera/Back").mkdirs();
            write(s.fileOf(it), film);
            s.save(new ArrayList<>(Arrays.asList(older, it)));
            fs = new Picked(card);
            fs.saysNoSize = true;
            fs.cutsShort = how == 1;
            fs.room = how == 1 ? 4 : Integer.MAX_VALUE;
            fs.noReading = how == 2;
            r = tried(s, one, TrashStore.intoPicked(fs, was, away));
            if (how == 0) check("picked, no size told: read back, whole, so it is back", r != null && r.back == 1 && film.equals(text(new File(card, rel))) && !s.fileOf(it).exists());
            else check("picked, no size told and " + (how == 1 ? "cut short without a word" : "it cannot be read back") + ": the good copy stays in the Trash, no part is left",
                    r != null && r.back == 0 && !r.ok && film.equals(text(s.fileOf(it))) && s.load().contains(it) && names(new File(card, "Camera/Back")).isEmpty());
        }

        // somebody else's file, there when ours could not be made
        delete(card);
        new File(card, "Camera/Back").mkdirs();
        write(s.fileOf(it), film);
        s.save(new ArrayList<>(Arrays.asList(older, it)));
        fs = new Picked(card);
        fs.noRename = true;
        fs.appearsAtCreate = rel;
        r = tried(s, one, TrashStore.intoPicked(fs, was, away));
        check("picked: a file that was not made by this Undo is never deleted by it", r != null && r.back == 0 && "JUST FILMED".equals(text(new File(card, rel)))
                && film.equals(text(s.fileOf(it))));

        // one that cannot come back does not take the others' rows with it
        write(s.fileOf(it), film);
        s.save(new ArrayList<>(Arrays.asList(older, it)));
        r = tried(s, Arrays.asList(older, it), (x, f) -> {
            if (x.equals(it)) throw new IllegalArgumentException("a provider's own trouble");
            return f.delete();
        });
        check("of two, one fails oddly: the other is counted, and its row is gone", r != null && r.back == 1 && !r.ok && s.load().equals(Arrays.asList(it)));
    }

    /** What the restore said; null when it threw (the person then hears nothing true). */
    static TrashStore.Restored tried(TrashStore s, List<TrashItem> items, TrashStore.Sink sink) {
        try {
            return s.restoreCounted(items, sink);
        } catch (RuntimeException e) {
            return null;
        }
    }

    static void delete(File f) {
        File[] kids = f.listFiles();
        if (kids != null) for (File k : kids) delete(k);
        f.delete();
    }

    static void manyAtOnce() throws IOException {
        File root = fresh("many"), from = new File(root, "pic tures");
        from.mkdirs();
        TrashStore s = new TrashStore(new File(root, "Trash"), new File(root, "list.json"));
        List<File> all = new ArrayList<>();
        for (int i = 0; i < 700; i++) {
            File f = new File(from, "m_" + i + "_p.jpg");
            write(f, "picture " + i);
            all.add(f);
        }
        all.add(new File(from, "not there.jpg"));
        long t = System.nanoTime();
        List<File> went = s.moveInAll(all, "ForensicsEvidence", 5000L);
        System.out.println("  700 in " + (System.nanoTime() - t) / 1_000_000 + " ms");
        check("all that were there went, and are listed", went.size() == 700 && s.load().size() == 700 && !all.get(0).exists());
        check("each listed file is in the Trash", s.load().stream().noneMatch(s::isGone));
        check("a second go on nothing changes nothing", s.moveInAll(all, "ForensicsEvidence", 6000L).isEmpty() && s.load().size() == 700);
        check("put back where they were", s.restoreCounted(s.load(), TrashStore.whereItWas(root)).back == 700 && all.get(699).isFile() && s.load().isEmpty());
        check("one the Trash cannot take stays, and is not listed", refused(root, all.get(1)));
    }

    /** The list cannot be written: nothing is moved. */
    static boolean refused(File root, File one) throws IOException {
        File notAFolder = new File(root, "plain");
        write(notAFolder, "x");
        TrashStore s = new TrashStore(new File(root, "Trash"), new File(notAFolder, "list.json"));
        return s.moveInAll(java.util.Collections.singletonList(one), "ForensicsEvidence", 1L).isEmpty() && one.isFile();
    }

    /** A folder holding c.mp4 and c (1..3).mp4. */
    static File fullDir() throws IOException {
        File d = fresh("full");
        write(new File(d, "c.mp4"), "");
        for (int i = 1; i <= 3; i++) write(new File(d, "c (" + i + ").mp4"), "");
        return d;
    }
}

/** How many rows a list file holds, read the store's own way. */
class TrashStoreRead {
    static int count(File f) {
        List<TrashItem> l = new TrashStore(f.getParentFile(), f).load();
        return l.size();
    }
}
