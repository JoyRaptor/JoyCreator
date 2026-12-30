package com.fadcam.joyfolder;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Everything in the Joy Creator folder, by path, with a fingerprint for anything we have needed
 * to find again. Rebuildable at any time from a scan; it only exists so the scan is cheap.
 *
 * <p>The hidden {@code .joycreator} folder and anything whose name starts with a dot are not
 * indexed. A folder holding {@code plugin.json} or {@code mod.json} is indexed as one PLUGIN item
 * and its insides are left alone.</p>
 */
public final class FolderIndex {

    public static final class Item {
        public final String path;
        public final long size;
        public final long modified;
        /** Null until something needed it. */
        public String fingerprint;
        /** Where we made it: "recording", "export", "share-in", "mirror"… or null. */
        public String origin;
        public final boolean plugin;

        /**
         * The day it was made, where the file's own date is not that day: a take brought into the folder on a phone that
         * will not have a file's date set (FR2-d). 0 when the file's date is the day.
         */
        public long made;

        /** The day to show for it. */
        public long when() {
            return made > 0 ? made : modified;
        }

        Item(String path, long size, long modified, boolean plugin) {
            this.path = path;
            this.size = size;
            this.modified = modified;
            this.plugin = plugin;
        }
    }

    private final Map<String, Item> byPath = new LinkedHashMap<>();

    public synchronized List<Item> items() {
        return new ArrayList<>(byPath.values());
    }

    public synchronized Item get(String path) {
        return byPath.get(path);
    }

    /** Record a file we just wrote, so its origin and fingerprint survive the next scan. */
    public synchronized void put(String path, long size, long modified, String fingerprint, String origin) {
        Item it = new Item(path, size, modified, false);
        it.fingerprint = fingerprint;
        it.origin = origin;
        byPath.put(path, it);
        synchronized (OURS) {
            OURS.add(oursKey(it));
            if (OURS.size() > 4000) OURS.remove(OURS.iterator().next());
        }
    }

    /** The files this run of the app wrote into a folder, as they were then: a change by us is not a change by a sync app. */
    private static final java.util.LinkedHashSet<String> OURS = new java.util.LinkedHashSet<>();

    private static String oursKey(Item it) {
        return it.path + "|" + it.size + "|" + it.modified;
    }

    /** Is this file, as it is listed now, one that this run of the app wrote? */
    public static boolean isOurs(Item it) {
        synchronized (OURS) {
            return OURS.contains(oursKey(it));
        }
    }

    /** The day a file was made is not its own date: see {@link Item#made}. 0 takes that back. Nothing for a file not indexed. */
    public synchronized void made(String path, long at) {
        Item it = byPath.get(path);
        if (it != null) it.made = at;
    }

    public synchronized void remove(String path) {
        byPath.remove(path);
    }

    /**
     * Walk the folder. Items whose size and date are unchanged keep their fingerprint and origin.
     * A file that moved keeps its origin when its old fingerprint finds it again later.
     */
    /** When the last whole-folder {@link #scan} finished (System.currentTimeMillis), 0 before the first. */
    private volatile long scannedAt;

    /** True when a whole-folder scan finished less than {@code ms} ago: a caller right behind it need not walk again. */
    public boolean scannedWithin(long ms) {
        long at = scannedAt;
        return at > 0 && System.currentTimeMillis() - at < ms;
    }

    public void scan(JoyFs fs) throws IOException {
        Map<String, Item> fresh = new LinkedHashMap<>();
        walk(fs, "", fresh);
        synchronized (this) {
            for (Item it : fresh.values()) {
                Item old = byPath.get(it.path);
                if (old != null && old.size == it.size && old.modified == it.modified) {
                    it.fingerprint = old.fingerprint;
                    it.origin = old.origin;
                } else if (old != null) {
                    it.origin = old.origin;
                }
                // The same file as long as it is as big: its date may be set at last, and the day it was made stays.
                if (old != null && old.size == it.size && old.made != it.modified) it.made = old.made;
            }
            // Origins of vanished items carry over to an unclaimed new item with the same fingerprint later.
            for (Item old : byPath.values()) {
                if (!fresh.containsKey(old.path) && old.fingerprint != null) {
                    orphans.put(old.fingerprint, old.origin);
                }
            }
            byPath.clear();
            byPath.putAll(fresh);
        }
        scannedAt = System.currentTimeMillis();
    }

    /** Fingerprint → origin of items that disappeared from where they were. */
    private final Map<String, String> orphans = new HashMap<>();

    private static void walk(JoyFs fs, String dir, Map<String, Item> out) throws IOException {
        walk(fs, dir, fs.list(dir), out);
    }

    private static void walk(JoyFs fs, String dir, List<JoyFs.Entry> kids, Map<String, Item> out) throws IOException {
        Collections.sort(kids, (a, b) -> a.name.compareToIgnoreCase(b.name));
        for (JoyFs.Entry e : kids) {
            if (e.name.startsWith(".")) continue;
            String rel = Placement.join(dir, e.name);
            if (e.dir) {
                Map<String, Item> in = new LinkedHashMap<>();
                try {
                    List<JoyFs.Entry> inside = fs.list(rel);
                    if (holdsPlugin(inside)) in.put(rel, new Item(rel, 0, e.modified, true));
                    else walk(fs, rel, inside, in);
                } catch (IOException x) {
                    // LIB-MESS (12-23): another app deleted or renamed this folder while it was being read. It is gone, and
                    // the rest is still there; before, one such folder made the whole Library "can't be reached".
                    if (fs.stat(rel) != null) throw x;
                    continue;
                }
                out.putAll(in);
            } else if (!e.name.endsWith(JoyFolder.TMP_SUFFIX) && !e.name.endsWith(JoyFolder.OLD_SUFFIX)) {
                out.put(rel, new Item(rel, e.size, e.modified, false));
            }
        }
    }

    /** A plugin or an installed Joy pack (PACK-1) is one thing. Told from the listing already made: asking for each file listed the folder three times more. */
    private static boolean holdsPlugin(List<JoyFs.Entry> inside) {
        for (JoyFs.Entry e : inside) {
            if (e.name.equals("plugin.json") || e.name.equals("mod.json") || e.name.equals(JoyPack.MANIFEST)) return true;
        }
        return false;
    }

    /**
     * Where the file with {@code fingerprint} is now. Tries {@code lastPath} first; then, only
     * among files of exactly the same size, computes fingerprints until one matches.
     *
     * @return the current path, or null when the file is gone from the folder
     */
    public String find(JoyFs fs, String lastPath, String fingerprint) throws IOException {
        long size = Fingerprint.sizeOf(fingerprint);
        if (lastPath != null) {
            Item at = get(lastPath);
            JoyFs.Entry e = at != null ? null : fs.stat(lastPath);
            long atSize = at != null ? at.size : e != null && !e.dir ? e.size : -1;
            if (atSize >= 0 && (fingerprint == null || size < 0 || atSize == size)) {
                if (fingerprint == null || fingerprint.equals(fingerprintOf(fs, lastPath))) return lastPath;
            }
        }
        if (fingerprint == null || size < 0) return null;
        for (Item it : items()) {
            if (it.plugin || it.size != size) continue;
            if (fingerprint.equals(fingerprintOf(fs, it.path))) {
                synchronized (this) {
                    String origin = orphans.remove(fingerprint);
                    if (it.origin == null) it.origin = origin;
                }
                return it.path;
            }
        }
        return null;
    }

    /**
     * What one job (a save's folder copy, one share-in) has seen in the folder: each subfolder is listed once, and
     * the whole folder is walked at most once. Use a new one for every job.
     */
    public static final class Look {
        private final Map<String, Map<String, Long>> sizes = new HashMap<>();
        private boolean walked;

        private boolean holds(JoyFs fs, String path, long size) throws IOException {
            String dir = Placement.parentOf(path);
            Map<String, Long> kids = sizes.get(dir);
            if (kids == null) {
                kids = new HashMap<>();
                if (dir.isEmpty() || fs.stat(dir) != null) {
                    for (JoyFs.Entry e : fs.list(dir)) if (!e.dir) kids.put(e.name, e.size);
                }
                sizes.put(dir, kids);
            }
            Long there = kids.get(Placement.nameOf(path));
            return there != null && (size < 0 || there == size || there == 0);   // 0: some storage apps don't say
        }

        /** This job wrote something: what it saw before no longer counts. */
        public void changed() {
            sizes.clear();
        }
    }

    /**
     * {@link #find}, but only a file that is in the folder NOW (JF-gone, 12-23). The index remembers the folder as it
     * was last read: a clip taken out with a file manager since was still "in the folder", so it was never copied
     * again. When the remembered place is empty the folder is read afresh, once a job, so a file that only MOVED is
     * found where it went instead of being copied a second time.
     *
     * <p>A folder that can't be read throws and nothing is forgotten: when it is back, its files are known again.</p>
     */
    public String findThere(JoyFs fs, String lastPath, String fingerprint, Look look) throws IOException {
        long size = Fingerprint.sizeOf(fingerprint);
        String at = find(fs, lastPath, fingerprint);
        if (at == null || look.holds(fs, at, size)) return at;
        if (!look.walked) {
            scan(fs);
            look.walked = true;
            look.changed();
            at = find(fs, lastPath, fingerprint);
            if (at == null || look.holds(fs, at, size)) return at;
        }
        return null;
    }

    /** The fingerprint of a path, computing and remembering it if needed. */
    public String fingerprintOf(JoyFs fs, String path) throws IOException {
        Item it = get(path);
        if (it != null && it.fingerprint != null) return it.fingerprint;
        String fp = Fingerprint.of(fs, path);
        if (it != null) {
            synchronized (this) {
                it.fingerprint = fp;
            }
        }
        return fp;
    }

    public synchronized JsonObject toJson() {
        JsonObject o = new JsonObject();
        o.addProperty("version", 1);
        JsonArray arr = new JsonArray();
        for (Item it : byPath.values()) {
            JsonObject j = new JsonObject();
            j.addProperty("path", it.path);
            j.addProperty("size", it.size);
            j.addProperty("modified", it.modified);
            if (it.fingerprint != null) j.addProperty("fp", it.fingerprint);
            if (it.origin != null) j.addProperty("origin", it.origin);
            if (it.made > 0) j.addProperty("made", it.made);
            if (it.plugin) j.addProperty("plugin", true);
            arr.add(j);
        }
        o.add("items", arr);
        return o;
    }

    public static FolderIndex fromJson(JsonObject o) {
        FolderIndex idx = new FolderIndex();
        if (o == null || !o.has("items")) return idx;
        for (JsonElement el : o.getAsJsonArray("items")) {
            JsonObject j = el.getAsJsonObject();
            Item it = new Item(j.get("path").getAsString(), j.get("size").getAsLong(),
                    j.get("modified").getAsLong(), j.has("plugin") && j.get("plugin").getAsBoolean());
            if (j.has("fp")) it.fingerprint = j.get("fp").getAsString();
            if (j.has("origin")) it.origin = j.get("origin").getAsString();
            if (j.has("made")) it.made = j.get("made").getAsLong();
            idx.byPath.put(it.path, it);
        }
        return idx;
    }
}
