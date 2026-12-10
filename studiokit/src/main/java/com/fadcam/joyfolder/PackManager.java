package com.fadcam.joyfolder;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

/**
 * The pack manager's brain (job PACK-1, "pack screen: list, remove, update"): which Joy packs are installed, what each
 * holds, how to remove one and how to say what an incoming {@code .joypack} would do (new, update, same, older).
 *
 * <p>Removing a pack is the folder contract's own rule ({@link PackFolders}): its folder goes to the usual Trash, with
 * Undo; the person's own copies (saved in {@code Supplies/Looks/} and the like) are never touched, and the Trash keeps
 * it the usual 30 days. Only a pack folder directly inside {@code Supplies/Packs/} can be removed here: never a
 * hidden staging folder, a loose file, or a path that climbs out.</p>
 *
 * <p>Pure Java over {@link JoyFs}: tested on a plain JVM by {@code tools/joyfolder-tests}.</p>
 */
public final class PackManager {
    private PackManager() {}

    /** The order a pack's contents are listed in, everywhere: matches {@link JoyPack#SOCKETS}. */
    static final String[] SOCKET_ORDER = {"text-look", "vis-look", "vis-part", "brush", "paper", "palette", "font",
            "grade", "caption-style", "template", "theme"};

    /** What state an installed pack is in. */
    public enum State {
        /** Read fine and this app can use it. */
        READY,
        /** Needs a newer Joy Creator than this one. */
        NEEDS_NEWER,
        /** Its list of contents is missing or broken: listed so it can still be removed. */
        UNREADABLE
    }

    /** What installing an incoming pack does to what is already there. */
    public enum Change { NEW, UPDATE, SAME, OLDER }

    /** One installed pack. */
    public static final class Row {
        /** The pack's folder, relative to the Joy Creator folder ("Supplies/Packs/Film titles"). */
        public final String dir;
        /** The manifest, or null when {@link #state} is UNREADABLE. */
        public final JoyPack pack;
        public final State state;
        /** Things this app can use / things waiting for a newer Joy Creator. */
        public final int usableItems, waitingItems;
        /** Everything in the folder. */
        public final long bytes;
        public final int files;

        Row(String dir, JoyPack pack, State state, int usableItems, int waitingItems, long bytes, int files) {
            this.dir = dir;
            this.pack = pack;
            this.state = state;
            this.usableItems = usableItems;
            this.waitingItems = waitingItems;
            this.bytes = bytes;
            this.files = files;
        }

        /**
         * What the pack holds, one count per kind this app can use, in the same order everywhere (title looks first, then
         * vis looks, parts, brushes, papers, palettes, fonts, grades, caption styles). Empty when unreadable or nothing
         * in it is usable yet. Kinds with nothing in the pack are left out.
         */
        public java.util.Map<String, Integer> holds() {
            java.util.Map<String, Integer> out = new java.util.LinkedHashMap<>();
            if (pack == null) return out;
            for (String socket : SOCKET_ORDER) {
                int n = 0;
                for (JoyPack.Entry e : pack.contents) if (e.socket.equals(socket)) n++;
                if (n > 0) out.put(socket, n);
            }
            return out;
        }

        /** The pack's cover picture, as a path relative to the Joy Creator folder; null when it has none. */
        public String coverPath() {
            if (pack == null || pack.cover == null || pack.cover.trim().isEmpty()) return null;
            String c = pack.cover.trim().replace('\\', '/');
            if (c.startsWith("/") || c.contains(":")) return null;
            for (String part : c.split("/")) if (part.equals("..")) return null;
            return Placement.join(dir, c);
        }

        /** The pack's name, or its folder's name when its list of contents cannot be read. */
        public String name() {
            return pack != null ? pack.name : Placement.nameOf(dir);
        }
    }

    /** Every installed pack, folder order (ignoring case), unreadable ones included. Never throws. */
    public static List<Row> list(JoyFs fs) {
        List<Row> out = new ArrayList<>();
        try {
            if (fs.stat(PackShelf.DIR) == null) return out;
            List<JoyFs.Entry> dirs = new ArrayList<>(fs.list(PackShelf.DIR));
            dirs.sort((a, b) -> a.name.compareToIgnoreCase(b.name));
            for (JoyFs.Entry d : dirs) {
                if (!d.dir || !PackFolders.isPackFolderName(d.name)) continue;
                String top = Placement.join(PackShelf.DIR, d.name);
                JoyPack p = PackShelf.manifest(fs, top);
                long[] size = new long[2];
                measure(fs, top, size, 0);
                int usable = 0, waiting = 0;
                State st = State.UNREADABLE;
                if (p != null) {
                    st = p.usable() ? State.READY : State.NEEDS_NEWER;
                    for (JoyPack.Entry e : p.contents) if (e.known()) usable++; else waiting++;
                }
                out.add(new Row(top, p, st, usable, waiting, size[0], (int) size[1]));
            }
        } catch (IOException | RuntimeException e) {
            // the packs folder could not be listed: show what was read
        }
        return out;
    }

    private static void measure(JoyFs fs, String dir, long[] acc, int depth) throws IOException {
        if (depth > 8) return;
        for (JoyFs.Entry e : fs.list(dir)) {
            if (e.dir) measure(fs, Placement.join(dir, e.name), acc, depth + 1);
            else {
                acc[0] += e.size;
                acc[1]++;
            }
        }
    }

    /**
     * Remove a pack: its folder to Trash. Returns its name in Trash (for Undo, {@link #putBack}). Throws with a plain
     * reason when {@code packDir} is not an installed pack folder directly inside {@code Supplies/Packs/}.
     */
    public static String remove(JoyFolder jf, String packDir, long now) throws IOException {
        if (!isPackDir(jf.fs, packDir)) throw new IOException("that is not an installed pack");
        return jf.trash(packDir, now);
    }

    /** Undo a removal: the pack is back in its own folder (or beside it, if that name is taken now). Returns its folder. */
    public static String putBack(JoyFolder jf, String trashName) throws IOException {
        return jf.restore(trashName);
    }

    /** An update just made: the pack's folder, and the name its old version has in Recently Deleted (for {@link #undoUpdate}). */
    public static final class Updated {
        public final String dir, trashName;

        Updated(String dir, String trashName) {
            this.dir = dir;
            this.trashName = trashName;
        }
    }

    /**
     * Replace an installed pack's contents with a newer (or any) version of the same pack id. {@code files} are the paths
     * inside the pack as in its zip, {@code joypack.json} included. The old folder goes to Recently Deleted first, the new
     * one is published whole ({@link PackPublish}); if that fails the old folder is put back and nothing has changed. The
     * person's own saved copies live elsewhere and are never touched. Throws with a plain reason when no installed pack
     * has this id, there is no manifest, or a path climbs out of the pack.
     */
    public static Updated update(JoyFolder jf, java.util.Map<String, byte[]> files, long now) throws IOException {
        byte[] m = files == null ? null : files.get(JoyPack.MANIFEST);
        if (m == null) throw new IOException("it has no " + JoyPack.MANIFEST);
        JoyPack incoming;
        try {
            incoming = JoyPack.parse(new String(m, java.nio.charset.StandardCharsets.UTF_8));
        } catch (IllegalArgumentException e) {
            throw new IOException(e.getMessage());
        }
        for (String name : files.keySet()) {
            if (PackFolders.entryPath("p", name) == null) throw new IOException("one of its files points outside the pack");
        }
        String dir = null;
        for (Row r : list(jf.fs)) if (r.pack != null && r.pack.id.equals(incoming.id)) { dir = r.dir; break; }
        if (dir == null) throw new IOException("that pack is not installed");
        PackPublish.recover(jf.fs, PackShelf.DIR);
        String trashName = jf.trash(dir, now);
        try {
            PackPublish.publish(jf.fs, dir, files);
        } catch (IOException | RuntimeException e) {
            try {
                jf.restore(trashName);
            } catch (IOException | RuntimeException ignored) {
                // the first failure is the one to report; the old folder is still in Recently Deleted
            }
            throw e;
        }
        jf.saveIndex();
        return new Updated(dir, trashName);
    }

    /** Undo an update in one step: the new version goes to Recently Deleted, the old one comes back. Returns the folder. */
    public static String undoUpdate(JoyFolder jf, Updated u) throws IOException {
        if (!isPackDir(jf.fs, u.dir)) throw new IOException("that is not an installed pack");
        jf.trash(u.dir, System.currentTimeMillis());
        return jf.restore(u.trashName);
    }

    static boolean isPackDir(JoyFs fs, String dir) throws IOException {
        if (dir == null || dir.contains("\\")) return false;
        String prefix = PackShelf.DIR + "/";
        if (!dir.startsWith(prefix)) return false;
        String name = dir.substring(prefix.length());
        if (name.isEmpty() || name.contains("/") || name.equals("..") || name.equals(".")) return false;
        if (!PackFolders.isPackFolderName(name)) return false;
        JoyFs.Entry e = fs.stat(dir);
        return e != null && e.dir;
    }

    /** The version of the installed pack with this pack's id, or null when it is not installed. */
    public static String installedVersion(JoyFs fs, JoyPack incoming) {
        JoyPack have = installedWithId(fs, incoming.id);
        return have == null ? null : have.version;
    }

    /** What installing {@code incoming} does: a new pack, an update, the same version again, or an older one. */
    public static Change change(JoyFs fs, JoyPack incoming) {
        JoyPack have = installedWithId(fs, incoming.id);
        if (have == null) return Change.NEW;
        int c = compareVersions(incoming.version, have.version);
        return c > 0 ? Change.UPDATE : c < 0 ? Change.OLDER : Change.SAME;
    }

    private static JoyPack installedWithId(JoyFs fs, String id) {
        for (Row r : list(fs)) if (r.pack != null && r.pack.id.equals(id)) return r.pack;
        return null;
    }

    /**
     * Version order by numbers part by part ("1.10" is after "1.2"; "1.0" equals "1"); a part with letters falls back to
     * text order; an empty version is before any other.
     */
    public static int compareVersions(String a, String b) {
        String[] x = parts(a), y = parts(b);
        if (x.length == 0 || y.length == 0) return Integer.compare(x.length, y.length);
        for (int i = 0; i < Math.max(x.length, y.length); i++) {
            String p = i < x.length ? x[i] : "0", q = i < y.length ? y[i] : "0";
            int c;
            if (p.matches("\\d{1,9}") && q.matches("\\d{1,9}")) c = Integer.compare(Integer.parseInt(p), Integer.parseInt(q));
            else c = p.compareToIgnoreCase(q);
            if (c != 0) return c;
        }
        return 0;
    }

    private static String[] parts(String v) {
        if (v == null) return new String[0];
        String s = v.trim();
        if (s.startsWith("v") || s.startsWith("V")) s = s.substring(1);
        return s.isEmpty() ? new String[0] : s.split("[.\\-]");
    }
}
