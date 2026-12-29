package com.fadcam.joyfolder;

import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Where Story Boards live (FLD-d): one small file per board in the Joy Creator folder's hidden
 * {@code .joycreator/boards/} folder, so boards survive an uninstall with the rest of the person's
 * work but never clutter the Library. Written atomically; a deleted board goes to Recently Deleted.
 *
 * <p>Plain Java. The Library's "Pin to Story Board" and the board screen both go through here.</p>
 */
public final class StoryBoards {

    public static final String DIR = JoyFolder.HIDDEN + "/boards";
    public static final String SUFFIX = ".board.json";
    private static final Pattern ID = Pattern.compile("[a-z0-9-]{1,40}");

    private StoryBoards() { }

    static boolean validId(String id) {
        return id != null && ID.matcher(id).matches();
    }

    public static String relOf(StoryBoard b) {
        return DIR + "/" + b.id + SUFFIX;
    }

    /** The Library and the board screen read and write boards from different threads: one at a time. */
    private static final Object LOCK = new Object();

    /**
     * Boards whose last save failed (a full phone), as they should be. {@link #load} gives these instead of the older
     * file, and tries the save again, so a change is not lost when the screen reads its boards afresh.
     */
    private static final Map<String, StoryBoard> UNSAVED = new HashMap<>();

    /** Every board, its files found again: what the Library and the board screen show. */
    public static List<StoryBoard> read(JoyFolder jf) throws IOException {
        synchronized (LOCK) {
            List<StoryBoard> boards = load(jf);
            Folders seen = new Folders(jf);
            for (StoryBoard b : boards) relink(jf, b, seen);
            return boards;
        }
    }

    /** Every readable board, oldest first. Never creates a folder; empty when there are none. */
    public static List<StoryBoard> load(JoyFolder jf) throws IOException {
        synchronized (LOCK) {
            List<StoryBoard> boards = loadLocked(jf);
            for (int i = 0; i < boards.size(); i++) {
                StoryBoard newer = UNSAVED.get(boards.get(i).id);
                if (newer == null) continue;
                boards.set(i, newer.copy());
                try {
                    save(jf, newer);
                } catch (IOException stillNoRoom) {
                    // kept, and tried again next time
                }
            }
            return boards;
        }
    }

    private static List<StoryBoard> loadLocked(JoyFolder jf) throws IOException {
        List<StoryBoard> out = new ArrayList<>();
        List<JoyFs.Entry> files = jf.fs.list(DIR);
        for (JoyFs.Entry e : files) {   // a save the app was killed in: opening the folder repairs its other places, not this one
            if (!e.name.endsWith(JoyFolder.OLD_SUFFIX) && !e.name.endsWith(JoyFolder.TMP_SUFFIX)) continue;
            JoyFolder.recoverInterruptedWrites(jf.fs, DIR);
            files = jf.fs.list(DIR);
            break;
        }
        for (JoyFs.Entry e : files) {
            if (e.dir || !e.name.endsWith(SUFFIX)) continue;
            StoryBoard b;
            try {
                b = StoryBoard.parse(jf.readAll(DIR + "/" + e.name));
            } catch (IOException x) {
                continue;
            }
            if (b != null && (b.id + SUFFIX).equals(e.name)) out.add(b);
        }
        out.sort(Comparator.comparingLong((StoryBoard b) -> b.created).thenComparing(b -> b.name.toLowerCase(Locale.ROOT)));
        return out;
    }

    public static StoryBoard find(List<StoryBoard> boards, String id) {
        for (StoryBoard b : boards) if (b.id.equals(id)) return b;
        return null;
    }

    /** Detect's own board, or null when there is none yet (the oldest, if a copy made two). */
    public static StoryBoard detectBoard(List<StoryBoard> boards) {
        StoryBoard best = null;
        for (StoryBoard b : boards) if (b.detect && (best == null || b.created < best.created)) best = b;
        return best;
    }

    /** Detect's board, made and saved under {@code name} when there is none yet. */
    public static StoryBoard detectBoard(JoyFolder jf, List<StoryBoard> boards, String name, long now) throws IOException {
        StoryBoard b = detectBoard(boards);
        if (b != null) return b;
        b = create(jf, name, now, true);
        boards.add(b);
        return b;
    }

    /** A new, empty, saved board. A blank name becomes "Story Board". */
    public static StoryBoard create(JoyFolder jf, String name, long now) throws IOException {
        return create(jf, name, now, false);
    }

    /** One save, with Detect's mark already in it: killed between two, it left a "Detect" board that was not Detect's. */
    private static StoryBoard create(JoyFolder jf, String name, long now, boolean detect) throws IOException {
        String base = Long.toString(now, 36);
        String id = base;
        for (int n = 2; jf.fs.stat(DIR + "/" + id + SUFFIX) != null; n++) id = base + "-" + n;
        String nm = StoryBoard.cleanName(name);
        StoryBoard b = new StoryBoard(id, nm.isEmpty() ? "Story Board" : nm, now);
        b.detect = detect;
        try {
            save(jf, b);
        } catch (IOException e) {
            synchronized (LOCK) { UNSAVED.remove(id); }   // never made
            throw e;
        }
        return b;
    }

    public static void save(JoyFolder jf, StoryBoard b) throws IOException {
        synchronized (LOCK) {
            try {
                jf.fs.mkdirs(DIR);
                jf.writeAtomic(relOf(b), b.toBytes());
                UNSAVED.remove(b.id);
            } catch (IOException | RuntimeException e) {
                UNSAVED.put(b.id, b.copy());
                throw e;
            }
        }
    }

    /** Move a board's file to Recently Deleted. The files its cards point at are never touched. */
    public static String delete(JoyFolder jf, StoryBoard b, long now) throws IOException {
        synchronized (LOCK) {
            String in = jf.fs.stat(relOf(b)) == null ? null : jf.trash(relOf(b), now);
            UNSAVED.remove(b.id);
            return in;
        }
    }

    /** Pin a Library file to {@code b} (fingerprinted so a later rename is found again) and save. */
    public static StoryBoard.Card pin(JoyFolder jf, StoryBoard b, String rel) throws IOException {
        if (b.isPinned(rel)) return b.cardFor(rel);
        JoyFs.Entry e = jf.fs.stat(rel);
        if (e == null || e.dir) return null;
        String fp;
        try {
            fp = jf.index.fingerprintOf(jf.fs, rel);
        } catch (IOException x) {
            fp = null;
        }
        StoryBoard.Card c = b.pin(rel, fp);
        if (c != null) save(jf, b);
        return c;
    }

    /**
     * What one reading of the boards has seen of the folder, each subfolder listed once. Asking about the files one by
     * one listed the whole subfolder for each on a phone, and trusting the index showed files deleted since it was read.
     */
    private static final class Folders {
        private final JoyFolder jf;
        private final Map<String, Map<String, JoyFs.Entry>> dirs = new LinkedHashMap<>();
        private final Map<String, String> prints = new HashMap<>();

        Folders(JoyFolder jf) { this.jf = jf; }

        /** The file at {@code rel} as it is now, or null. */
        JoyFs.Entry file(String rel) throws IOException {
            String dir = Placement.parentOf(rel);
            Map<String, JoyFs.Entry> kids = dirs.get(dir);
            if (kids == null) {
                kids = new LinkedHashMap<>();
                if (dir.isEmpty() || jf.fs.stat(dir) != null) {
                    for (JoyFs.Entry e : jf.fs.list(dir)) if (!e.dir) kids.put(e.name, e);
                }
                dirs.put(dir, kids);
            }
            return kids.get(Placement.nameOf(rel));
        }

        /** The print the index remembers, if the file has not changed since; else null. */
        private String known(String rel, JoyFs.Entry e) {
            FolderIndex.Item it = jf.index.get(rel);
            return it != null && it.size == e.size && it.modified == e.modified ? it.fingerprint : null;
        }

        /** The file's print, or null when it can't be read. */
        String print(String rel, JoyFs.Entry e) {
            String fp = known(rel, e);
            if (fp != null) return fp;
            if (prints.containsKey(rel)) return prints.get(rel);
            try (InputStream in = jf.fs.open(rel)) {
                fp = Fingerprint.of(in, e.size);
            } catch (IOException | RuntimeException x) {
                fp = null;
            }
            prints.put(rel, fp);
            FolderIndex.Item it = jf.index.get(rel);
            if (fp != null && it != null && it.size == e.size && it.modified == e.modified) it.fingerprint = fp;
            return fp;
        }

        /** Whether the file at {@code rel} is still the one pinned. The same place and size is, unless its print says not. */
        boolean same(String rel, JoyFs.Entry e, String fingerprint) {
            long size = Fingerprint.sizeOf(fingerprint);
            if (size < 0 || e.size == 0) return true;      // 0: some storage apps don't say
            if (e.size != size) return false;
            String now = jf.index.get(rel) == null ? null : print(rel, e);
            return now == null || now.equals(fingerprint);
        }

        /** Where the file with this print is now: anywhere the index knows, then beside the other cards' files. */
        String elsewhere(String fingerprint, String notAt) throws IOException {
            long size = Fingerprint.sizeOf(fingerprint);
            if (size < 0) return null;
            for (FolderIndex.Item it : jf.index.items()) {
                if (it.plugin || it.size != size || it.path.equals(notAt)) continue;
                JoyFs.Entry e = file(it.path);
                if (e != null && fingerprint.equals(print(it.path, e))) return it.path;
            }
            for (String dir : new ArrayList<>(dirs.keySet())) {
                for (JoyFs.Entry e : dirs.get(dir).values()) {
                    String rel = Placement.join(dir, e.name);
                    if (e.size == size && !rel.equals(notAt) && fingerprint.equals(print(rel, e))) return rel;
                }
            }
            return null;
        }
    }

    /**
     * Find every FILE card's file again after renames and moves (by path, then fingerprint), and keep a file that was
     * changed where it is. Cards whose file is gone are marked missing, never dropped. Saves when anything changed; no
     * room for that is no reason not to show the board, and what was found is found again next time.
     */
    public static boolean relink(JoyFolder jf, StoryBoard b) throws IOException {
        synchronized (LOCK) {
            return relink(jf, b, new Folders(jf));
        }
    }

    /** {@link #relink} for a copy that is only looked at: nothing is saved. */
    public static boolean look(JoyFolder jf, StoryBoard b) throws IOException {
        return find(b, new Folders(jf));
    }

    private static boolean relink(JoyFolder jf, StoryBoard b, Folders seen) throws IOException {
        if (!find(b, seen)) return false;
        try {
            save(jf, b);
        } catch (IOException noRoom) {
            // kept by save, and tried again at the next reading
        }
        return true;
    }

    private static boolean find(StoryBoard b, Folders seen) throws IOException {
        boolean changed = false;
        for (StoryBoard.Card c : b.cards()) {
            if (c.kind != StoryBoard.Kind.FILE) continue;
            JoyFs.Entry at = seen.file(c.rel);
            String now = c.rel;
            if (at == null || !seen.same(c.rel, at, c.fingerprint)) {
                now = seen.elsewhere(c.fingerprint, c.rel);
                if (now == null && at != null) {           // painted on again, or trimmed: still the file that was pinned
                    now = c.rel;
                    String fp = seen.print(c.rel, at);
                    if (fp != null && !fp.equals(c.fingerprint)) {
                        c.fingerprint = fp;
                        changed = true;
                    }
                }
            }
            boolean gone = now == null;
            if (gone != c.missing || (now != null && !now.equals(c.rel))) {
                c.missing = gone;
                if (now != null) c.rel = now;
                changed = true;
            }
        }
        return changed;
    }

    /** The Library renamed or moved {@code oldRel} (a file, or a folder and everything in it): follow it. */
    public static int renamed(JoyFolder jf, List<StoryBoard> boards, String oldRel, String newRel) throws IOException {
        int n = 0;
        for (StoryBoard b : boards) {
            boolean changed = false;
            for (StoryBoard.Card c : b.cards()) {
                if (c.kind != StoryBoard.Kind.FILE || c.rel == null || c.missing) continue;   // a gone file stays gone
                if (c.rel.equals(oldRel)) c.rel = newRel;
                else if (c.rel.startsWith(oldRel + "/")) c.rel = newRel + c.rel.substring(oldRel.length());
                else continue;
                changed = true;
                n++;
            }
            if (changed) save(jf, b);
        }
        return n;
    }

    /** Every file pinned to any board, for the small pin mark on Library cards. */
    public static Set<String> pinnedRels(List<StoryBoard> boards) {
        Set<String> out = new HashSet<>();
        for (StoryBoard b : boards) {
            for (StoryBoard.Card c : b.cards()) {
                if (c.kind == StoryBoard.Kind.FILE && c.rel != null && !c.missing) out.add(c.rel);
            }
        }
        return out;
    }
    /**
     * The Joy-folder path of a link to a file, or null when it is not inside the folder. {@code link} may already be
     * a folder path ("Recordings/a.mp4"), a {@code file://} URI or a plain absolute path. {@code treeDocId} is the
     * folder's tree document id, e.g. "primary:Joy Creator" (phone storage) or "1A2B-3C4D:Art/Joy Creator" (an SD card).
     * Content URIs are resolved by the Android side (SafJoyFs.relOf); this handles everything else.
     */
    public static String relFromLink(String link, String treeDocId) {
        if (link == null || link.isEmpty()) return null;
        String path = link;
        if (path.startsWith("file://")) {
            path = path.substring("file://".length());
            try {
                path = java.net.URLDecoder.decode(path.replace("+", "%2B"), "UTF-8");
            } catch (java.io.UnsupportedEncodingException | IllegalArgumentException e) {
                return null;
            }
        } else if (path.contains("://")) {
            return null;                                   // content:// and anything else: not a path
        }
        if (!path.startsWith("/")) {                       // already relative: a folder path
            return unsafe(path) ? null : path;
        }
        if (treeDocId == null) return null;
        treeDocId = StorageIds.plain(treeDocId);
        int colon = treeDocId.indexOf(':');
        if (colon < 0) return null;
        String volume = treeDocId.substring(0, colon);
        String inVolume = treeDocId.substring(colon + 1);
        java.util.List<String> roots = new ArrayList<>();
        if ("primary".equalsIgnoreCase(volume)) {
            roots.add("/storage/emulated/0");
            roots.add("/sdcard");
            roots.add("/storage/self/primary");
        } else {
            roots.add("/storage/" + volume);
        }
        for (String root : roots) {
            String top = inVolume.isEmpty() ? root : root + "/" + inVolume;
            if (path.startsWith(top + "/")) {
                String rel = path.substring(top.length() + 1);
                if (unsafe(rel)) return null;
                return rel;
            }
        }
        return null;
    }

    /** Empty, the app's own hidden folder, or climbing out with "..". */
    private static boolean unsafe(String rel) {
        if (rel.isEmpty() || rel.startsWith(JoyFolder.HIDDEN)) return true;
        for (String part : rel.split("/")) if (part.equals("..") || part.equals(".")) return true;
        return false;
    }
}
