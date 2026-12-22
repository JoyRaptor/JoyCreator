package cc.joycreator.avatar.file;

import java.util.HashMap;
import java.util.Map;

/**
 * Where each character of the room was last saved, and under what name, kept by the character's own uid (every edit makes a new
 * object of the same character, so the object itself cannot be the key). Saves run one after another on the folder's one thread;
 * each asks for its place at the moment its turn comes, so two saves of a never-saved character make ONE file, a save that finishes
 * late can only ever name the character it was for, and a save asked for before a rename goes to the file under its new name.
 * Safe from any thread; no lock is held while a file is written.
 */
public final class SaveLedger {
    /** Writes one character, returns its path (or null when it was not written). {@code renamed}: its name changed since it was last kept. */
    public interface Saver<D> {
        String save(D doc, String path, boolean renamed);
    }

    private static final class Place {
        final String path, name;

        Place(String path, String name) {
            this.path = path;
            this.name = name;
        }
    }

    private final Map<String, Place> placed = new HashMap<>();
    /** uid and old path, to the path that file has since. */
    private final Map<String, String> moved = new HashMap<>();

    /**
     * Call on the folder thread: saves the character where it is now ({@code startPath} is where it was when the save was asked for,
     * null: not known then), else as a new file.
     */
    public <D> String run(String uid, String name, D doc, String startPath, Saver<D> saver) {
        String at;
        boolean renamed;
        synchronized (this) {
            Place had = placed.get(uid);
            at = startPath != null ? follow(uid, startPath) : had == null ? null : had.path;
            renamed = at != null && had != null && at.equals(had.path) && had.name != null && !had.name.equals(name);
        }
        String rel = saver.save(doc, at, renamed);
        if (rel != null) synchronized (this) {
            put(uid, rel, name);
            if (at != null && !at.equals(rel)) moved.put(uid + '\n' + at, rel);
        }
        return rel;
    }

    /** A character that came on the stage with a place (opened from the folder). Without one (null), what is known of it stays. */
    public synchronized void adopt(String uid, String path, String name) {
        if (path != null) put(uid, path, name);
    }

    /** A character's file found in the folder (a scene looked for it by uid): news only when nothing is known of it yet. */
    public synchronized boolean found(String uid, String path, String name) {
        if (placed.containsKey(uid)) return false;
        put(uid, path, name);
        return true;
    }

    /** A file renamed from outside the stage (the Menu's cards). Returns the uid it belongs to, or null when nothing here has it. */
    public synchronized String renamed(String from, String to, String name) {
        for (Map.Entry<String, Place> e : placed.entrySet()) if (e.getValue().path.equals(from)) {
            String uid = e.getKey();
            put(uid, to, name);
            if (!from.equals(to)) moved.put(uid + '\n' + from, to);
            return uid;
        }
        return null;
    }

    public synchronized String pathOf(String uid) {
        Place p = placed.get(uid);
        return p == null ? null : p.path;
    }

    private void put(String uid, String path, String name) {
        placed.put(uid, new Place(path, name));
        moved.remove(uid + '\n' + path);                       // (a file that has its old name back is where it says)
    }

    private String follow(String uid, String path) {
        for (int i = 0; i < 100; i++) {
            String next = moved.get(uid + '\n' + path);
            if (next == null) return path;
            path = next;
        }
        return path;
    }
}
