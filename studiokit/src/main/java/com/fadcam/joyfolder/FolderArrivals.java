package com.fadcam.joyfolder;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * LIB-indexrace (12-31): what a guest ({@link JoyFolder#isGuest}) brought into the folder, noted for the app to put on the folder's
 * list. The app is told at once as well, but only while it runs; the note waits until the list on the disk holds the film.
 *
 * <p>The notes are in the app's private storage, one small file for each film, so no two processes ever write the same one.
 * Without its note a film is still found by the next look through the folder; it only no longer says that it is an export.</p>
 */
public final class FolderArrivals {

    private static final String END = ".json";
    /** A note for a folder that is not the chosen one waits this long for that folder to come back. */
    static final long KEEP_MS = 30L * 24 * 60 * 60 * 1000;

    private FolderArrivals() {}

    /** The guest, once the file at {@code rel} is in its place. {@code folder} says which folder it is ({@link JoyFs#place}). */
    public static void note(File notes, String folder, JoyFolder jf, String rel) throws IOException {
        FolderIndex.Item it = jf.index.get(rel);
        if (it == null) throw new IOException("Not brought in here: " + rel);
        JsonObject o = new JsonObject();
        o.addProperty("folder", folder);
        o.addProperty("path", rel);
        o.addProperty("size", it.size);
        o.addProperty("modified", it.modified);
        if (it.fingerprint != null) o.addProperty("fp", it.fingerprint);
        if (it.origin != null) o.addProperty("origin", it.origin);
        WholeFile.write(new File(notes, UUID.randomUUID() + END), o.toString().getBytes(StandardCharsets.UTF_8));
    }

    /** True when there may be something to take in: asked before the folder is opened for it. */
    public static boolean any(File notes) {
        String[] names = notes.list();
        return names != null && names.length > 0;
    }

    /**
     * The app, on the folder thread: puts what was noted on the folder's list, writes the list, and only then drops the notes.
     * Throws with the notes kept when the folder can't be read or the list can't be written. Returns what the list holds now.
     */
    public static synchronized List<String> takeIn(File notes, String folder, JoyFolder jf) throws IOException {
        List<String> in = new ArrayList<>();
        File[] all = notes.listFiles();
        if (all == null || all.length == 0 || jf.isGuest()) return in;
        List<File> done = new ArrayList<>();
        boolean looked = false;
        for (File f : all) {
            if (!f.getName().endsWith(END)) {   // on its way, or left by a guest that was closed while it wrote
                if (old(f, JoyFolder.WRITING_STALE_MS)) done.add(f);
                continue;
            }
            String path, fp, origin;
            long size;
            try {
                JsonObject o = JsonParser.parseString(read(f)).getAsJsonObject();
                if (!folder.equals(o.get("folder").getAsString())) {
                    if (old(f, KEEP_MS)) done.add(f);
                    continue;
                }
                path = o.get("path").getAsString();
                size = o.get("size").getAsLong();
                fp = o.has("fp") ? o.get("fp").getAsString() : null;
                origin = o.has("origin") ? o.get("origin").getAsString() : null;
            } catch (RuntimeException damaged) {
                done.add(f);
                continue;
            }
            JoyFs.Entry there = jf.fs.stat(path);
            if (there == null || there.dir || there.size != size) {
                // moved, renamed or deleted by the person before the app heard of it
                if (!looked) jf.index.scan(jf.fs);
                looked = true;
                path = movedTo(jf, size, fp);
                there = path == null ? null : jf.fs.stat(path);
            }
            if (there != null) {
                jf.index.put(path, there.size, there.modified, fp, origin);
                in.add(path);
            }
            done.add(f);
        }
        if (!in.isEmpty() || looked) jf.saveIndex();
        for (File f : done) f.delete();
        return in;
    }

    /** The file with this fingerprint that nobody knows the origin of yet, or null. */
    private static String movedTo(JoyFolder jf, long size, String fp) throws IOException {
        if (fp == null) return null;
        for (FolderIndex.Item it : jf.index.items()) {
            if (!it.plugin && it.size == size && it.origin == null && fp.equals(jf.index.fingerprintOf(jf.fs, it.path))) return it.path;
        }
        return null;
    }

    private static String read(File f) throws IOException {   // (java.nio.file is not there before Android 8)
        try (InputStream in = new FileInputStream(f)) {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buf = new byte[4096];
            for (int n; (n = in.read(buf)) > 0; ) out.write(buf, 0, n);
            return new String(out.toByteArray(), StandardCharsets.UTF_8);
        }
    }

    private static boolean old(File f, long ms) {
        long at = f.lastModified();
        return at > 0 && System.currentTimeMillis() - at > ms;
    }
}
