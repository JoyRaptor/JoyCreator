package com.fadcam.joyfolder;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.text.ParseException;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.TimeZone;

/**
 * P084 EARLIER VERSIONS of the person's work. When the folder writes over a project, drawing, character, scene,
 * look, brush or other supply, the copy it is replacing is kept instead of thrown away, in
 * {@code .joycreator/Versions/<the file's own path>/<stamp> <name>} (hidden from the Library, readable in any file
 * manager, and it travels with the folder: an uninstall loses nothing).
 *
 * <p>Saving happens every few seconds while someone works, so a version is kept at most once every
 * {@link #SPACING_MS}; in between the replaced copy goes as before. The newest {@link #KEEP} are kept; older ones
 * go to Trash (never deleted outright), where they stay the usual 30 days.</p>
 *
 * <p>They belong to their item: they follow it when it is renamed or moved, go to Trash with it, come back with it,
 * and are removed for good only when Trash lets the item go (2026-12-23). A move that fails leaves them where they
 * were and never stops what the person asked for.</p>
 *
 * <p>Pure (works on {@link JoyFs}), so the plain-JVM suites test it with a real folder on disk.</p>
 */
public final class Versions {

    private Versions() {}

    public static final String DIR = JoyFolder.HIDDEN + "/Versions";
    /** At most one kept version of a file this often. */
    public static final long SPACING_MS = 10 * 60_000L;
    /** Versions kept per file; older ones go to Trash. */
    public static final int KEEP = 20;

    /** The clock (tests set it). */
    public interface Clock { long now(); }
    static Clock clock = System::currentTimeMillis;
    static TimeZone zone = TimeZone.getDefault();

    /** One kept version. */
    public static final class Version {
        /** Where it is in the folder. */
        public final String rel;
        /** When it was replaced (the moment it stopped being the current file), ms. */
        public final long at;
        /** "2026-12-09 21.40" */
        public final String stamp;

        Version(String rel, long at, String stamp) {
            this.rel = rel;
            this.at = at;
            this.stamp = stamp;
        }
    }

    /**
     * Whether replaced copies of {@code rel} are kept: the person's work and supplies, and documents Joy Creator edits
     * (.md, .txt: DOC-1c), never the app's bookkeeping.
     */
    public static boolean keeps(String rel) {
        if (rel == null || rel.isEmpty() || rel.startsWith(JoyFolder.HIDDEN)) return false;
        String name = Placement.nameOf(rel);
        if (name.startsWith(".")) return false;
        FileKind.Group g = FileKind.of(name).group;
        return g == FileKind.Group.WORK || g == FileKind.Group.SUPPLY || DocText.isDoc(name);
    }

    /** The folder holding {@code rel}'s versions. */
    public static String dirFor(String rel) {
        return Placement.join(DIR, rel);
    }

    /** {@code rel}'s kept versions, newest first. */
    public static List<Version> list(JoyFs fs, String rel) throws IOException {
        List<Version> out = new ArrayList<>();
        String dir = dirFor(rel);
        for (JoyFs.Entry e : fs.list(dir)) {
            if (e.dir) continue;
            long at = stampOf(e.name);
            if (at < 0) continue;
            out.add(new Version(Placement.join(dir, e.name), at, e.name.substring(0, STAMP_LEN)));
        }
        Collections.sort(out, (a, b) -> a.at != b.at ? Long.compare(b.at, a.at) : b.rel.compareTo(a.rel));
        return out;
    }

    private static final int STAMP_LEN = "2026-12-09 21.40".length();

    /** When a kept version was replaced, from its name's stamp; -1 when the name has none. */
    static long stampOf(String name) {
        if (name.length() <= STAMP_LEN + 1 || name.charAt(STAMP_LEN) != ' ') return -1;
        SimpleDateFormat f = new SimpleDateFormat("yyyy-MM-dd HH.mm", Locale.US);
        f.setTimeZone(zone);
        f.setLenient(false);
        try {
            return f.parse(name.substring(0, STAMP_LEN)).getTime();
        } catch (ParseException e) {
            return -1;
        }
    }

    /**
     * Called by {@link JoyFolder}'s atomic write with the replaced copy set aside at {@code old} (beside {@code rel}).
     * Keeps it as a version and returns true, or returns false (the caller then deletes it as before): not a kind
     * that is kept, a version was kept too recently, or it could not be moved.
     */
    static boolean keepReplaced(JoyFolder jf, String rel, String old) {
        if (!keeps(rel)) return false;
        try {
            long now = clock.now();
            List<Version> had = list(jf.fs, rel);
            if (!had.isEmpty() && now - had.get(0).at < SPACING_MS) return false;
            String dir = dirFor(rel);
            jf.fs.mkdirs(dir);
            String name = ReadableNames.stamp(now, zone) + " " + Placement.nameOf(rel);
            if (jf.fs.stat(Placement.join(dir, name)) != null) return false;
            // rename beside the file first, so the move can never collide with the file being written
            String parent = Placement.parentOf(rel);
            if (!jf.fs.rename(old, name)) return false;
            boolean moved;
            try {
                moved = jf.fs.move(Placement.join(parent, name), dir);
            } catch (IOException | RuntimeException e) {
                moved = false;
            }
            if (!moved) {
                jf.fs.rename(Placement.join(parent, name), Placement.nameOf(old));
                return false;
            }
            prune(jf, rel, now);
            return true;
        } catch (IOException | RuntimeException e) {
            return false;   // keeping a version must never stop a save
        }
    }

    /**
     * Keep {@code data} as an earlier version of {@code rel} whatever the clock says: this phone's copy is about to give way
     * to one another device made (BAK-2). Throws when it could not be kept, so that nothing is replaced.
     */
    public static void keep(JoyFolder jf, String rel, InputStream data) throws IOException {
        long now = clock.now();
        String dir = dirFor(rel);
        jf.fs.mkdirs(dir);
        jf.writeAtomicFrom(Placement.join(dir, jf.freeName(dir, ReadableNames.stamp(now, zone) + " " + Placement.nameOf(rel))), data);
        prune(jf, rel, now);
    }

    /** Versions beyond {@link #KEEP} go to Trash. */
    public static void prune(JoyFolder jf, String rel, long now) throws IOException {
        List<Version> all = list(jf.fs, rel);
        for (int i = KEEP; i < all.size(); i++) jf.trash(all.get(i).rel, now);
    }

    /** The item at {@code from} is at {@code to} now (same folder or another): its versions go along. */
    public static void follow(JoyFolder jf, String from, String to) {
        if (keeps(from)) moveAll(jf.fs, dirFor(from), dirFor(to));
    }

    /** {@code rel} went to Trash as {@code trashName}: its versions wait there for it. Returns their size in bytes. */
    static long toTrash(JoyFolder jf, String rel, String trashName) {
        if (!keeps(rel)) return 0;
        long size = 0;
        try {
            for (JoyFs.Entry e : jf.fs.list(dirFor(rel))) size += e.size;
        } catch (IOException | RuntimeException e) {
            return 0;
        }
        return moveAll(jf.fs, dirFor(rel), Placement.join(JoyFolder.TRASH_VERSIONS, trashName)) ? size : 0;
    }

    /** {@code trashName} was put back at {@code rel}, and so are its versions. */
    static void fromTrash(JoyFolder jf, String trashName, String rel) {
        moveAll(jf.fs, Placement.join(JoyFolder.TRASH_VERSIONS, trashName), dirFor(rel));
    }

    /**
     * Keep a copy the app held elsewhere (JoyBrush's own versions of a drawing) as a version of {@code rel}, by the
     * time of the work in it. Never over one that is there. Returns its path.
     */
    public static String add(JoyFolder jf, String rel, long at, InputStream in) throws IOException {
        String dir = dirFor(rel);
        jf.fs.mkdirs(dir);
        String kept = Placement.join(dir, jf.freeName(dir, ReadableNames.stamp(at, zone) + " " + Placement.nameOf(rel)));
        jf.writeAtomicFrom(kept, in);
        return kept;
    }

    /** The versions folder {@code from} becomes {@code to}, joining any versions already there. False if some stayed. */
    private static boolean moveAll(JoyFs fs, String from, String to) {
        try {
            if (from.equals(to) || fs.stat(from) == null) return true;
            if (fs.stat(to) == null && moveFolder(fs, from, to)) return true;
            fs.mkdirs(to);
            Set<String> there = new HashSet<>();
            for (JoyFs.Entry e : fs.list(to)) there.add(e.name);
            boolean all = true;
            for (JoyFs.Entry e : fs.list(from)) {
                if (e.dir) { all = false; continue; }
                String name = e.name;
                for (int n = 2; there.contains(name); n++) {
                    name = FileKind.baseOf(e.name) + " " + n + FileKind.endingOf(e.name);
                }
                if (!name.equals(e.name) && !fs.rename(Placement.join(from, e.name), name)) { all = false; continue; }
                if (fs.move(Placement.join(from, name), to)) there.add(name);
                else all = false;
            }
            if (all) fs.delete(from);
            return all;
        } catch (IOException | RuntimeException e) {
            return false;
        }
    }

    /** The whole folder in one go (two steps however many versions it holds), or back as it was. */
    private static boolean moveFolder(JoyFs fs, String from, String to) throws IOException {
        String had = Placement.nameOf(from), name = Placement.nameOf(to), dir = Placement.parentOf(from);
        if (!had.equals(name) && !fs.rename(from, name)) return false;
        String renamed = Placement.join(dir, name);
        if (renamed.equals(to)) return true;
        boolean moved = false;
        try {
            fs.mkdirs(Placement.parentOf(to));
            moved = fs.move(renamed, Placement.parentOf(to));
        } finally {
            if (!moved && !had.equals(name)) fs.rename(renamed, had);
        }
        return moved;
    }

    /**
     * Bring a version back as a NEW item beside the current one ("Promo (2026-12-09 21.40).joyproject"), so
     * nothing current is overwritten and both can be compared. Returns the new item's path.
     */
    public static String restoreAsCopy(JoyFolder jf, Version v, String rel) throws IOException {
        String name = Placement.nameOf(rel);
        String want = FileKind.baseOf(name) + " (" + v.stamp + ")" + FileKind.endingOf(name);
        String parent = Placement.parentOf(rel);
        String free = jf.freeName(parent, want);
        String to = Placement.join(parent, free);
        try (InputStream in = jf.fs.open(v.rel)) {
            NewWork.write(jf, to, in);   // work of its own, so it is on the lists beside the current one
        }
        return to;
    }

    /** All of a small file (a version's bytes, for tests and previews). */
    static byte[] read(JoyFs fs, String rel) throws IOException {
        try (InputStream in = fs.open(rel)) {
            ByteArrayOutputStream b = new ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) > 0) b.write(buf, 0, n);
            return b.toByteArray();
        }
    }
}
