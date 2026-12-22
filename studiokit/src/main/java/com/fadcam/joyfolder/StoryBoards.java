package com.fadcam.joyfolder;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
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

    /** Every readable board, oldest first. Never creates a folder; empty when there are none. */
    public static List<StoryBoard> load(JoyFolder jf) throws IOException {
        List<StoryBoard> out = new ArrayList<>();
        for (JoyFs.Entry e : jf.fs.list(DIR)) {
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
        b = create(jf, name, now);
        b.detect = true;
        save(jf, b);
        boards.add(b);
        return b;
    }

    /** A new, empty, saved board. A blank name becomes "Story Board". */
    public static StoryBoard create(JoyFolder jf, String name, long now) throws IOException {
        String base = Long.toString(now, 36);
        String id = base;
        for (int n = 2; jf.fs.stat(DIR + "/" + id + SUFFIX) != null; n++) id = base + "-" + n;
        String nm = name == null || name.trim().isEmpty() ? "Story Board" : name.trim();
        StoryBoard b = new StoryBoard(id, nm.length() > 80 ? nm.substring(0, 80) : nm, now);
        save(jf, b);
        return b;
    }

    public static void save(JoyFolder jf, StoryBoard b) throws IOException {
        jf.fs.mkdirs(DIR);
        jf.writeAtomic(relOf(b), b.toBytes());
    }

    /** Move a board's file to Recently Deleted. The files its cards point at are never touched. */
    public static String delete(JoyFolder jf, StoryBoard b, long now) throws IOException {
        if (jf.fs.stat(relOf(b)) == null) return null;
        return jf.trash(relOf(b), now);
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
     * Find every FILE card's file again after renames and moves (by path, then fingerprint).
     * Cards whose file is gone are marked missing, never dropped. Saves when anything changed.
     */
    public static boolean relink(JoyFolder jf, StoryBoard b) throws IOException {
        boolean changed = false;
        for (StoryBoard.Card c : b.cards()) {
            if (c.kind != StoryBoard.Kind.FILE) continue;
            String now = jf.index.find(jf.fs, c.rel, c.fingerprint);
            boolean gone = now == null;
            if (gone != c.missing || (now != null && !now.equals(c.rel))) {
                c.missing = gone;
                if (now != null) c.rel = now;
                changed = true;
            }
        }
        if (changed) save(jf, b);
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
