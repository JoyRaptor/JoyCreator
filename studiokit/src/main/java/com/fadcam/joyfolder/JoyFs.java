package com.fadcam.joyfolder;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.List;

/**
 * The few file operations the Joy Creator folder needs, over a root the user chose.
 *
 * <p>Paths are relative to that root, separated by {@code /}, with {@code ""} meaning the root
 * itself. Two implementations exist: {@link FileJoyFs} over plain files (tests, and any root the
 * app can reach by path) and {@code SafJoyFs} over a folder picked with Android's system picker.
 * Everything above this interface is plain Java, so the rules can be tested off the phone.</p>
 */
public interface JoyFs {

    /** One file or folder, as listed. */
    final class Entry {
        public final String name;
        public final boolean dir;
        public final long size;
        public final long modified;

        public Entry(String name, boolean dir, long size, long modified) {
            this.name = name;
            this.dir = dir;
            this.size = size;
            this.modified = modified;
        }
    }

    /** Children of a folder. Empty, never null, when the folder does not exist. */
    List<Entry> list(String relDir) throws IOException;

    /** The file or folder at {@code rel}, or null when nothing is there. */
    Entry stat(String rel) throws IOException;

    InputStream open(String rel) throws IOException;

    /** Create or truncate a file, making any missing parent folders. */
    OutputStream create(String rel) throws IOException;

    /** Rename in place (same folder). False when the name is taken or the rename failed. */
    boolean rename(String rel, String newName) throws IOException;

    /**
     * BR-slow: writes a file the caller knows is not there yet (its name checked against one listing of the folder), by a
     * temp name renamed into place, and returns it as written. A folder that answers each look-up by listing its whole
     * parent (Android's picked folder) overrides this, so adding hundreds of files does not list the folder hundreds of times.
     */
    default Entry writeNew(String rel, byte[] data) throws IOException {
        String tmp = rel + JoyFolder.TMP_SUFFIX;
        boolean done = false;
        try {
            try (java.io.OutputStream out = create(tmp)) {
                out.write(data);
            }
            if (!rename(tmp, Placement.nameOf(rel))) throw new IOException("Could not move " + tmp + " into place");
            done = true;
        } finally {
            if (!done) {   // a full phone: the half-written piece does not stay in the folder
                try {
                    if (stat(tmp) != null) delete(tmp);
                } catch (IOException | RuntimeException ignored) {
                    // the first failure is the one to report
                }
            }
        }
        Entry e = stat(rel);
        if (e == null) throw new IOException("Not written: " + rel);
        return e;
    }

    /** Move into another folder, keeping the name. False when the name is taken there. */
    boolean move(String rel, String newParentRel) throws IOException;

    /**
     * Into another folder under another name, in one step to the caller: true when it is there, else (false, or thrown) it is
     * still where it was under its own name. The caller has checked against a listing that the name is free there; a folder
     * that answers each look-up by listing its whole parent overrides this, so tidying 2,000 files does not list it for each.
     */
    default boolean moveAs(String rel, String newParentRel, String newName) throws IOException {
        String dir = Placement.parentOf(rel), name = Placement.nameOf(rel);
        if (newName.equals(name)) return move(rel, newParentRel);
        boolean first = rename(rel, newName);        // named first, so the move can't meet another file of the old name
        String at = Placement.join(first ? dir : newParentRel, first ? newName : name);
        boolean done = false, moved = first;
        try {
            if (first) done = move(at, newParentRel);
            else if (moved = move(rel, newParentRel)) done = rename(at, newName);   // the new name is taken where it is now
            return done;
        } finally {
            if (!done && moved) {
                try {
                    if (first) rename(at, name);
                    else move(at, dir);
                } catch (IOException | RuntimeException ignored) {
                    // the first failure is the one to report
                }
            }
        }
    }

    void mkdirs(String relDir) throws IOException;

    /** Which folder this is, on this device; null when that can't be told. Two folders never have the same. */
    default String place() {
        return null;
    }

    /** Where this folder lies on this device, as a path; null when that can't be told. For comparing only ({@link StorageIds#sameFolder}). */
    default String diskPath() {
        return null;
    }

    /** When the person picked this folder on this device (the last time); 0 when that can't be told. */
    default long pickedAt() {
        return 0;
    }

    /** Delete a file, or a folder and everything in it. */
    boolean delete(String rel) throws IOException;
}
