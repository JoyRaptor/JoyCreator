import com.fadcam.joyfolder.FileJoyFs;
import com.fadcam.joyfolder.InsideTakes;
import com.fadcam.joyfolder.JoyFolder;
import com.fadcam.joyfolder.JoyFs;
import com.fadcam.joyfolder.LegacyFolderMove;
import com.fadcam.joyfolder.RecordingsMove;

import java.io.File;
import java.io.FilterInputStream;
import java.io.FilterOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

/**
 * FR2-d: the recordings move, on a pretend phone. The heart of it is {@link #killedAtEveryStep}: the move is killed at every
 * single thing it does (each read, write, rename, link and log line), started again, and after every one of those deaths each
 * take's bytes must exist and every project must point at a file that has them.
 */
public final class RecordingsMoveTests {
    static final long T0 = 1_700_000_000_000L, HOUR = 3_600_000L, DAY = 24 * HOUR;
    static int ok, bad;
    static String part = "";

    static void is(String what, Object got, Object want) {
        if (String.valueOf(got).equals(String.valueOf(want))) ok++;
        else {
            bad++;
            if (bad < 40) System.out.println("FAIL " + part + ": " + what + ": " + got + ", not " + want);
        }
    }

    /** The phone dies here. An Error, so nothing in the move can catch it and carry on. */
    static final class Died extends Error { }

    // ── a pretend phone ──

    static final class World implements RecordingsMove.Phone {
        final File base, now, old, folder, trash, log;
        final Map<String, String> takes = new TreeMap<>();      // original path -> its bytes' fingerprint
        final Map<String, String> links = new HashMap<>();      // project -> the file it plays (inside path, or joy:rel)
        final Map<String, File> inTrash = new HashMap<>();
        int steps, dieAt = -1, breakLinks = -1;                 // breakLinks: this many links from now, one cannot be written
        long room = Long.MAX_VALUE / 4, fullAfter = -1;         // fullAfter: bytes the folder still takes, -1 for no limit
        boolean shortCopy, stop, unreadable, cannotTell, noDates;   // noDates: the folder will not have a date set on a file
        String damage;                                          // the copy reads back wrong

        World() throws Exception {
            base = Files.createTempDirectory("rmv").toFile();
            now = new File(base, "files/Joy Creator");
            old = new File(base, "files/FadCam");
            folder = new File(base, "Folder");
            trash = new File(base, "Trash");
            log = new File(base, "log.txt");
            folder.mkdirs();
            trash.mkdirs();
        }

        void step() {
            if (++steps == dieAt) throw new Died();
        }

        File take(File in, String rel, String bytes, long at) throws Exception {
            File f = new File(in, rel);
            f.getParentFile().mkdirs();
            Files.write(f.toPath(), bytes.getBytes("UTF-8"));
            f.setLastModified(at);
            takes.put(f.getPath(), sha(f));
            return f;
        }

        List<File> list() {
            return InsideTakes.list(Arrays.asList(now, old));
        }

        RecordingsMove open() throws IOException {
            LegacyFolderMove.LogStore plain = LegacyFolderMove.fileStore(log);
            return new RecordingsMove(JoyFolder.open(new Fs()), new LegacyFolderMove.LogStore() {
                @Override public List<String> read() throws IOException { return plain.read(); }
                @Override public void write(List<String> lines) throws IOException { step(); plain.write(lines); step(); }
            }, this);
        }

        RecordingsMove.Result run(long at) throws IOException {
            return open().run(list(), at, false);
        }

        /** Runs until nothing is left to do, dying at most once per start. */
        void finish(long at) throws IOException {
            for (int i = 0; i < 4; i++) run(at + i * 2 * DAY);
        }

        File at(String link) {
            return link.startsWith("joy:") ? new File(folder, link.substring(4)) : new File(link);
        }

        List<File> filesIn(File dir) {
            List<File> out = new ArrayList<>();
            File[] kids = dir.listFiles();
            if (kids != null) for (File k : kids) {
                if (k.isDirectory()) out.addAll(filesIn(k));
                else out.add(k);
            }
            return out;
        }

        /** Every take's bytes are somewhere, and every project plays the film it was made with. */
        void whole(String when) throws Exception {
            Set<String> have = new HashSet<>();
            for (File f : list()) have.add(sha(f));
            for (File f : filesIn(folder)) if (!f.getPath().contains(".joycreator")) have.add(sha(f));
            for (Map.Entry<String, String> t : takes.entrySet()) is(when + ": the film is there " + t.getKey(), have.contains(t.getValue()), true);
            for (Map.Entry<String, String> l : links.entrySet()) {
                String want = films.get(l.getKey());
                File f = at(l.getValue());
                is(when + ": project " + l.getKey() + " plays", f.isFile() ? sha(f) : "nothing", want);
            }
        }

        final Map<String, String> films = new HashMap<>();

        void project(String name, File film) throws Exception {
            links.put(name, film.getPath());
            films.put(name, sha(film));
        }

        List<String> names() {
            List<String> out = new ArrayList<>();
            for (File f : filesIn(folder)) if (!f.getPath().contains(".joycreator")) out.add(f.getName());
            java.util.Collections.sort(out);
            return out;
        }

        // ── Phone ──

        @Override public long free() { return room; }
        @Override public boolean stop() { return stop; }

        private void relink(Set<String> from, String to) throws IOException {
            for (String p : new java.util.TreeSet<>(links.keySet())) {
                if (!from.contains(links.get(p))) continue;
                step();
                if (breakLinks > 0 && --breakLinks == 0) throw new IOException("this project cannot be written");
                links.put(p, to);
            }
            step();
        }

        @Override public void point(File from, String rel, String before) throws IOException {
            Set<String> any = new HashSet<>(Arrays.asList(from.getPath()));
            if (before != null) any.add("joy:" + before);
            relink(any, "joy:" + rel);
        }

        @Override public void pointBack(File from, String rel, Set<String> leave) throws IOException {
            Map<String, String> stay = new HashMap<>();
            for (String p : leave) if (links.containsKey(p)) stay.put(p, links.remove(p));
            try {
                relink(new HashSet<>(Arrays.asList("joy:" + rel)), from.getPath());
            } finally {
                links.putAll(stay);
            }
        }

        @Override public List<String> usersOf(String rel) throws IOException {
            if (cannotTell) throw new IOException("a project cannot be read");
            List<String> out = new ArrayList<>();
            for (String p : new java.util.TreeSet<>(links.keySet())) if (links.get(p).equals("joy:" + rel)) out.add(p);
            return out;
        }

        @Override public boolean named(File f) throws IOException {
            if (cannotTell) throw new IOException("a project cannot be read");
            return links.containsValue(f.getPath());
        }

        @Override public boolean toTrash(File f) {
            step();
            File to = new File(trash, f.getName() + "." + inTrash.size());
            boolean done = f.renameTo(to);
            inTrash.put(f.getPath(), to);
            step();
            return done;
        }

        @Override public boolean fromTrash(File f) {
            step();
            File t = inTrash.get(f.getPath());
            f.getParentFile().mkdirs();
            boolean done = t != null && t.renameTo(f);
            step();
            return done;
        }

        @Override public void keepDate(String rel, long modified) { if (!noDates) new File(folder, rel).setLastModified(modified); }

        /** The day the Library shows for a file of the folder, after the folder was read again from the start. */
        long shownDay(String rel) throws IOException {
            JoyFolder jf = JoyFolder.open(new Fs());
            jf.index.scan(jf.fs);
            return jf.index.get(rel).when();
        }
        @Override public void progress(int done, int of, String name, long bytes, long ofBytes) { }

        /** The folder: plain files, where every change counts as a step, and which can be full, short or unreadable. */
        final class Fs implements JoyFs {
            final FileJoyFs in = new FileJoyFs(folder);

            @Override public List<Entry> list(String d) throws IOException { return in.list(d); }
            @Override public Entry stat(String r) throws IOException { return in.stat(r); }

            @Override public InputStream open(String r) throws IOException {
                if (unreadable && !r.startsWith(".joycreator")) throw new IOException("not fetched yet");
                InputStream s = in.open(r);
                if (damage == null || !r.contains(damage)) return s;
                return new FilterInputStream(s) {
                    @Override public int read(byte[] b, int off, int len) throws IOException {
                        int n = super.read(b, off, len);
                        if (n > 0) b[off] ^= 1;
                        return n;
                    }
                };
            }

            @Override public OutputStream create(String r) throws IOException {
                step();
                return new FilterOutputStream(in.create(r)) {
                    @Override public void write(byte[] b, int off, int len) throws IOException {
                        if (shortCopy && r.contains("move-")) len /= 2;
                        if (fullAfter >= 0 && r.contains("move-")) {
                            if (len > fullAfter) {
                                room = 0;
                                throw new IOException("no space left");
                            }
                            fullAfter -= len;
                        }
                        out.write(b, off, len / 2);
                        step();
                        out.write(b, off + len / 2, len - len / 2);
                    }
                };
            }

            @Override public boolean rename(String r, String n) throws IOException { step(); boolean b = in.rename(r, n); step(); return b; }
            @Override public boolean move(String r, String d) throws IOException { step(); boolean b = in.move(r, d); step(); return b; }
            @Override public void mkdirs(String d) throws IOException { in.mkdirs(d); }
            @Override public boolean delete(String r) throws IOException { step(); boolean b = in.delete(r); step(); return b; }
        }
    }

    static String sha(File f) throws Exception {
        StringBuilder sb = new StringBuilder();
        for (byte b : MessageDigest.getInstance("SHA-256").digest(Files.readAllBytes(f.toPath()))) sb.append(String.format("%02x", b));
        return sb.toString();
    }

    /** Three takes in both folders, two with the same name; three projects, two of them on one film. */
    static World filled() throws Exception {
        World w = new World();
        File a = w.take(w.old, "Camera/Back/FadCam_1.mp4", "first film", T0);
        File b = w.take(w.now, "Camera/Back/FadCam_1.mp4", "second film, same name", T0 + HOUR);
        w.take(w.old, "FadShot/Selfie/me.jpg", "a photo", T0 + 2 * HOUR);
        w.project("p1", a);
        w.project("p2", a);
        w.project("p3", b);
        return w;
    }

    static String state(World w, String end) throws IOException {
        for (RecordingsMove.Line l : w.open().lines()) if (l.from.replace('\\', '/').endsWith(end)) return l.state;
        return "none";
    }

    // ── the tests ──

    static void allGoesWell() throws Exception {
        part = "all goes well";
        World w = filled();
        long t = T0 + DAY;
        RecordingsMove.Plan p = w.open().plan(w.list());
        is("plan: takes, goes, too big", p.takes.size() + " " + p.goes + " " + p.tooBig.size(), "3 1 0");
        is("planning writes nothing", w.log.exists() || !w.names().isEmpty(), false);
        RecordingsMove.Result r = w.run(t);
        is("copied", r.copied, 3);
        is("a clash gets a 2, nothing is written over", w.names(), "[FadCam_1 2.mp4, FadCam_1.mp4, me.jpg]");
        is("originals are all still there", w.list().size(), 3);
        is("and hidden from the Library", w.open().hidden().size(), 3);
        is("projects play the copies", w.links.get("p1").startsWith("joy:") && w.links.get("p3").startsWith("joy:"), true);
        is("the date is kept", new File(w.folder, w.links.get("p1").substring(4)).lastModified(), T0);
        w.whole("after copying");
        r = w.run(t);
        is("again at once: nothing", r.copied + r.trashed + r.kept, 0);
        r = w.run(t + DAY - 1);
        is("a moment before the day: nothing goes", r.trashed, 0);
        r = w.run(t - DAY);
        is("a clock put back: nothing goes", r.trashed, 0);
        r = w.run(t + DAY);
        is("after the day the originals go to the Trash", r.trashed + " " + w.inTrash.size() + " " + w.list().size(), "3 3 0");
        is("nothing is left to do", w.open().unfinished(), false);
        w.whole("at the end");
    }

    static void nothingMovesThatShouldNot() throws Exception {
        part = "what stays";
        World w = filled();
        long t = T0 + DAY;
        File fresh = w.take(w.now, "Camera/Back/new.mp4", "still being filmed", t - 60_000);
        RecordingsMove.Result r = w.run(t);
        is("just made: left for later", r.copied + " " + r.busy, "3 1");
        r = w.run(t + HOUR);
        is("later it goes too", r.copied, 1);
        w.stop = true;
        r = w.run(t + 3 * DAY);
        is("stopped: nothing goes", r.stopped + " " + r.trashed, "true 0");
        is("nor does anything come back", w.open().putBack(t + 3 * DAY).back, 0);
        is("the fresh one is whole", fresh.isFile(), true);
        w.whole("end");
    }

    static void littleRoom() throws Exception {
        part = "little room";
        World w = filled();
        long t = T0 + DAY;
        w.room = RecordingsMove.SPARE + 22;       // the three are 10, 22 and 7 long
        RecordingsMove.Plan p = w.open().plan(w.list());
        is("said first: bytes and goes", p.bytes + " " + p.goes, "39 2");
        w.room = RecordingsMove.SPARE + 21;
        p = w.open().plan(w.list());
        is("one that can never fit is named", p.tooBig.size() + " " + p.goes, "1 1");
        w.room = RecordingsMove.SPARE + 10;
        RecordingsMove.Result r = w.run(t);
        is("the big one waits, 500 MB stay free", r.left + " " + r.copied, "1 2");
        r = w.run(t + HOUR);
        is("the day is not made shorter for want of room", r.trashed, 0);
        w.room = RecordingsMove.SPARE + 100;
        r = w.run(t + DAY);
        is("the next batch goes on by itself", r.trashed + " " + r.copied, "2 1");
        w.whole("end");

        part = "the phone fills up while copying";
        w = filled();
        w.fullAfter = 12;
        r = w.run(t);
        is("what fitted is done, the rest waits", r.copied + " " + r.left + " " + r.kept, "1 2 0");
        w.whole("full");
        is("no half copy is left", new File(w.folder, ".joycreator/Writing").list().length, 0);
        w.fullAfter = -1;
        w.room = Long.MAX_VALUE / 4;
        r = w.run(t + HOUR);
        is("room again: it goes on", r.copied, 2);
        w.whole("end");
    }

    static void badCopies() throws Exception {
        part = "a short copy";
        World w = filled();
        w.shortCopy = true;
        RecordingsMove.Result r = w.run(T0 + DAY);
        is("kept, not used", r.kept + " " + r.copied + " " + w.names(), "3 0 []");
        w.whole("short");
        w.shortCopy = false;
        is("not tried again by itself", w.run(T0 + 2 * DAY).copied, 0);
        is("tried again when the person asks", w.open().run(w.list(), T0 + 2 * DAY, true).copied, 3);

        part = "a copy that reads back wrong";
        w = filled();
        w.damage = "move-";
        is("kept", w.run(T0 + DAY).kept, 3);
        w.whole("damaged");
    }

    static void aProjectThatCannotBeWritten() throws Exception {
        part = "a project that cannot be written";
        World w = filled();
        w.breakLinks = 2;                          // p1 is told, p2 is not
        RecordingsMove.Result r = w.run(T0 + DAY);
        is("its film is kept, the others go", r.kept + " " + r.copied, "1 2");
        is("both projects name the original again", w.links.get("p1").equals(w.links.get("p2")) && !w.links.get("p1").startsWith("joy:"), true);
        w.whole("then");
        w.finish(T0 + 2 * DAY);
        w.whole("end");
        is("the original stays for good", w.list().size(), 1);

        part = "a project that names the original again";
        w = filled();
        w.run(T0 + DAY);
        File a = new File(w.old, "Camera/Back/FadCam_1.mp4");
        w.links.put("p1", a.getPath());            // an older build, or an old backup, wrote the old place
        r = w.run(T0 + 3 * DAY);
        is("that original waits", r.trashed + " " + r.waiting + " " + a.isFile(), "2 1 true");
        w.cannotTell = true;
        w.links.put("p1", w.links.get("p2"));
        is("cannot tell: it waits", w.run(T0 + 4 * DAY).trashed, 0);
        w.cannotTell = false;
        is("then it goes", w.run(T0 + 4 * DAY).trashed, 1);
        w.whole("end");
    }

    static void theFolderMeddles() throws Exception {
        part = "sync renames the copy";
        World w = filled();
        w.run(T0 + DAY);
        File c = w.at(w.links.get("p1"));
        new File(w.folder, "Elsewhere").mkdirs();
        c.renameTo(new File(w.folder, "Elsewhere/renamed.mp4"));
        w.run(T0 + DAY + HOUR);
        is("the projects follow it", w.links.get("p1"), "joy:Elsewhere/renamed.mp4");
        w.whole("renamed");
        is("and it still goes after its day", w.run(T0 + 2 * DAY).trashed, 3);
        w.whole("end");

        part = "sync takes the copy away";
        w = filled();
        w.run(T0 + DAY);
        w.at(w.links.get("p1")).delete();
        RecordingsMove.Result r = w.run(T0 + 3 * DAY);
        is("the original stays and is used", r.kept + " " + r.trashed, "1 2");
        w.whole("end");
        is("and is shown again", w.open().hidden().size(), 0);

        part = "a copy only half there";
        w = filled();
        w.run(T0 + DAY);
        File half = w.at(w.links.get("p3"));
        byte[] all = Files.readAllBytes(half.toPath());
        Files.write(half.toPath(), Arrays.copyOf(all, 5));
        r = w.run(T0 + 3 * DAY);
        is("its original waits", r.waiting + " " + r.kept + " " + r.trashed, "1 0 2");
        Files.write(half.toPath(), all);
        is("whole again: it goes", w.run(T0 + 4 * DAY).trashed, 1);
        w.whole("end");

        part = "a copy that cannot be read now";
        w = filled();
        w.run(T0 + DAY);
        w.unreadable = true;
        r = w.run(T0 + 3 * DAY);
        is("all wait", r.waiting + " " + r.trashed, "3 0");
        w.unreadable = false;
        is("later they go", w.run(T0 + 4 * DAY).trashed, 3);

        part = "a copy that was changed";
        w = filled();
        w.run(T0 + DAY);
        File ch = w.at(w.links.get("p3"));
        byte[] x = Files.readAllBytes(ch.toPath());
        x[0] ^= 1;
        Files.write(ch.toPath(), x);
        r = w.run(T0 + 3 * DAY);
        is("its original stays for good", r.kept + " " + r.trashed + " " + state(w, "Joy Creator/Camera/Back/FadCam_1.mp4"), "1 2 kept");
        is("and is shown", w.list().size(), 1);
    }

    static void sameFilms() throws Exception {
        part = "a film the folder has already";
        World w = filled();
        File there = new File(w.folder, "Mine/holiday.mp4");
        there.getParentFile().mkdirs();
        Files.write(there.toPath(), "first film".getBytes("UTF-8"));
        w.run(T0 + DAY);
        is("is used, not copied twice", w.links.get("p1") + " " + w.names().size(), "joy:Mine/holiday.mp4 3");
        w.open().putBack(T0 + DAY + HOUR);
        is("and putting back leaves it there", there.isFile() + " " + w.names(), "true [holiday.mp4]");
        w.whole("back");

        part = "the date of a film the folder has already";    // Note 9, 12-24: two films would have jumped three weeks on
        w = filled();
        there = new File(w.folder, "Mine/holiday.mp4");
        there.getParentFile().mkdirs();
        Files.write(there.toPath(), "first film".getBytes("UTF-8"));
        there.setLastModified(T0 + 20 * DAY);
        w.run(T0 + 30 * DAY);
        is("copied in later: the day it was made", there.lastModified(), T0);
        there.setLastModified(T0 + 20 * DAY);
        w.run(T0 + 32 * DAY);
        is("moved by a build that did not do that: put right before the original goes", there.lastModified(), T0);
        w = filled();
        there = new File(w.folder, "Mine/holiday.mp4");
        there.getParentFile().mkdirs();
        Files.write(there.toPath(), "first film".getBytes("UTF-8"));
        there.setLastModified(T0 - 9 * DAY);
        w.finish(T0 + 30 * DAY);
        is("an older date is the true one", there.lastModified(), T0 - 9 * DAY);

        part = "a folder that will not have a date set";      // emulator run 52660683228: both moved cards said "just now"
        w = filled();
        w.noDates = true;
        w.run(T0 + DAY);
        String moved = w.links.get("p1").substring(4);
        is("the file's own date is today's, there is no helping that", new File(w.folder, moved).lastModified() > T0 + DAY, true);
        is("the Library still shows the day it was filmed", w.shownDay(moved), T0);
        w.finish(T0 + 3 * DAY);
        is("and after the originals went", w.shownDay(moved), T0);
        w = filled();
        w.noDates = true;
        there = new File(w.folder, "Mine/holiday.mp4");
        there.getParentFile().mkdirs();
        Files.write(there.toPath(), "first film".getBytes("UTF-8"));
        w.run(T0 + DAY);
        is("a film the folder had already shows the day it was filmed too", w.shownDay("Mine/holiday.mp4"), T0);
        w = filled();
        w.run(T0 + DAY);
        is("where the date can be set, the file's date is the day shown", w.shownDay(w.links.get("p1").substring(4)), T0);

        part = "two takes with the same bytes";
        w = new World();
        w.take(w.old, "Camera/Back/a.mp4", "same", T0);
        w.take(w.old, "Camera/Back/b.mp4", "same", T0);
        w.finish(T0 + DAY);
        is("stay two", w.names(), "[a.mp4, b.mp4]");
    }

    static void puttingBack() throws Exception {
        part = "put back while both are there";
        World w = filled();
        w.run(T0 + DAY);
        RecordingsMove.Result r = w.open().putBack(T0 + DAY + HOUR);
        is("all back, copies in the folder's Trash", r.back + " " + w.names() + " " + w.list().size(), "3 [] 3");
        is("projects name the originals", w.links.get("p1").startsWith("joy:"), false);
        w.whole("back");
        w.finish(T0 + 2 * DAY);
        is("and they are not moved again by themselves", w.names(), "[]");

        part = "put back out of the Trash";
        w = filled();
        w.finish(T0 + DAY);
        is("gone first", w.list().size(), 0);
        r = w.open().putBack(T0 + 20 * DAY);
        is("all back where they were", r.back + " " + w.list().size(), "3 3");
        w.whole("back");

        part = "put back after the Trash was emptied";
        w = filled();
        w.finish(T0 + DAY);
        for (File f : w.trash.listFiles()) f.delete();
        r = w.open().putBack(T0 + 40 * DAY);
        is("they stay in the folder", r.back + " " + w.names().size(), "0 3");
        w.whole("stay");

        part = "put back when the copy was changed";
        w = filled();
        w.run(T0 + DAY);
        File ch = w.at(w.links.get("p3"));
        Files.write(ch.toPath(), "edited by hand".getBytes("UTF-8"));
        w.open().putBack(T0 + DAY + HOUR);
        is("the changed one stays too", w.names().size(), 1);
        w.whole("back");
    }

    /** Killed at step 1, 2, 3 … until it gets through without dying: moving, letting go, and putting back. */
    static void killedAtEveryStep() throws Exception {
        for (String way : new String[] { "move", "put back early", "put back late" }) {
            int k = 1;
            for (; k < 2000; k++) {
                part = "killed, " + way + ", step " + k;
                World w = filled();
                if (way.equals("put back early")) w.run(T0 + DAY);
                if (way.equals("put back late")) w.finish(T0 + DAY);
                w.steps = 0;
                w.dieAt = k;
                boolean died = false;
                long t = T0 + 20 * DAY;
                for (int start = 0; start < 5; start++) {
                    try {
                        if (way.equals("move") || died) w.run(t + start * 2 * DAY);
                        else w.open().putBack(t);
                    } catch (Died d) {
                        died = true;
                    }
                    w.whole("start " + start);
                }
                if (way.equals("move")) {
                    is("everything arrived once", w.names(), "[FadCam_1 2.mp4, FadCam_1.mp4, me.jpg]");
                    is("nothing is left inside", w.list().size(), 0);
                }
                is("nothing is left half done", w.open().unfinished(), false);
                String[] writing = new File(w.folder, ".joycreator/Writing").list();
                is("no half copy is left", writing == null ? 0 : writing.length, 0);
                if (!died) break;
            }
            is(way + ": enough places to die", k > 20 && k < 2000, true);
            System.out.println("RecordingsMove: " + way + ", killed in " + (k - 1) + " places");
        }
    }

    /** An older build runs in the middle: it knows neither the log nor the marks, lists both folders and saves projects as they are. */
    static void olderBuildBetween() throws Exception {
        part = "an older build in between";
        World w = filled();
        w.steps = 0;
        w.dieAt = 30;
        try {
            w.run(T0 + DAY);
        } catch (Died d) {
            // the older build is put on now
        }
        w.dieAt = -1;
        w.whole("on the older build");
        File extra = w.take(w.now, "Camera/Back/filmed on the older build.mp4", "in between", T0 + DAY);
        w.project("p4", extra);
        w.finish(T0 + 2 * DAY);
        w.whole("the newer build again");
        is("all four are in the folder", w.names().size() + " " + w.list().size(), "4 0");

        part = "a log line from a later build";
        w = filled();
        Files.write(w.log.toPath(), "something\tnew\n".getBytes("UTF-8"));
        w.run(T0 + DAY);
        is("is left as it is", new String(Files.readAllBytes(w.log.toPath()), "UTF-8").contains("something\tnew"), true);
    }

    public static void main(String[] a) throws Exception {
        allGoesWell();
        nothingMovesThatShouldNot();
        littleRoom();
        badCopies();
        aProjectThatCannotBeWritten();
        theFolderMeddles();
        sameFilms();
        puttingBack();
        killedAtEveryStep();
        olderBuildBetween();
        System.out.println("RecordingsMove " + ok + " ok, " + bad + " failed");
        if (bad > 0) System.exit(1);
    }
}
