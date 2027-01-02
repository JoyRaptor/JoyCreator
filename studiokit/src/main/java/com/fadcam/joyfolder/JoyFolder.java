package com.fadcam.joyfolder;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.TimeZone;

/**
 * The user's Joy Creator folder: their work at the top, folders only when earned, and a hidden
 * {@code .joycreator} folder for the few things the app keeps there (Trash, folder roles, the index).
 *
 * <p>Everything a user would miss lives in this folder, so uninstalling the app loses nothing.
 * Caches the app can rebuild never come here: they would bloat the user's backups and sync.</p>
 */
public final class JoyFolder {

    public static final String HIDDEN = ".joycreator";
    public static final String TRASH = HIDDEN + "/Trash";
    /** The earlier versions of what is in Trash, a folder for each by its name there: they come back with it. */
    static final String TRASH_VERSIONS = HIDDEN + "/Trash versions";
    static final String ROLES_FILE = HIDDEN + "/folders.json";
    static final String INDEX_FILE = HIDDEN + "/index.json";
    static final String TRASH_FILE = HIDDEN + "/trash.json";
    /** A little room set aside while there is some, so a full phone can still note where a trashed file came from. */
    static final String ROOM_FILE = HIDDEN + "/room";
    private static final int ROOM_BYTES = 128 * 1024;
    static final String TMP_SUFFIX = ".joytmp";
    static final String OLD_SUFFIX = ".joyold";
    /**
     * A film another of the app's processes is copying in: ".guest-1a2b3c4d.joytmp" beside where it goes. The app's own repairs
     * ({@link #recoverInterruptedWrites}, {@link #clearHalfCopies}) leave that name alone until it is {@link #WRITING_STALE_MS} old.
     */
    static final String GUEST_MARK = ".guest-";
    /** Trash keeps things this long. */
    public static final long TRASH_DAYS = 30;

    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();

    public final JoyFs fs;
    public final FolderRoles roles;
    public final FolderIndex index;

    /** What this device calls this very folder ({@link FolderNames}); "" when it can't be told which one it is. */
    public volatile String name = "";
    /** The folder that notes from before there were names are about: the one in use then. "": not to be told. */
    public volatile String nameless = "";

    /** What the folder's own list said when it was opened, before anything was looked at: each file by its path. */
    private final java.util.Map<String, FolderIndex.Item> atOpening = new java.util.HashMap<>();

    /**
     * LIB-indexrace (12-31): opened by a process that is not the app's own (an export runs in ":export"). Only the app itself
     * writes what the folder keeps for the app ({@link #HIDDEN}: the list, the folders' jobs, the Trash). Each process holds the
     * whole list in memory and its own locks, so two of them wrote over each other and took each other's temp. A guest reads,
     * and brings its film in ({@link #beginWrite}, {@link #addFile}); the app lists it ({@link FolderArrivals}).
     */
    private final boolean guest;

    /** True while the list was missing, unreadable or cut off and the folder has not been read whole since: see {@link #saveIndex}. */
    private volatile boolean listLost;

    private JoyFolder(JoyFs fs, boolean guest, FolderRoles roles, FolderIndex index) {
        this.fs = fs;
        this.guest = guest;
        this.roles = roles;
        this.index = index;
        String place = fs.place();
        if (place != null) name = nameless = place;
        for (FolderIndex.Item it : index.items()) atOpening.put(it.path, it);
    }

    /** The file at {@code path} as the list in the folder had it when the folder was opened; null when it was not on it. */
    public FolderIndex.Item listedAtOpening(String path) {
        return atOpening.get(path);
    }

    /**
     * Open a folder, finishing any write a crash interrupted and adopting role folders by name. A list that is not there is not an
     * empty folder: it is made again from what the folder holds.
     */
    public static JoyFolder open(JoyFs fs) throws IOException {
        fs.mkdirs(HIDDEN);
        boolean cutOff = recoverInterruptedWrites(fs, HIDDEN);   // a list put back is one from before: the folder may hold more
        recoverInterruptedWrites(fs, "");
        JsonObject jobs = readJsonQuietly(fs, ROLES_FILE);
        FolderIndex list = listIn(readJsonQuietly(fs, INDEX_FILE));
        JoyFolder jf = new JoyFolder(fs, false, FolderRoles.fromJson(jobs), list == null ? new FolderIndex() : list);
        jf.listLost = cutOff || list == null;
        if (jf.roles.reconcile(fs)) jf.saveRoles();
        boolean again = jf.listLost;
        if (again) jf.tryListAgain();
        if (jf.recoverInSubfolders(again) && again) jf.tryListAgain();   // a file came back into its place since
        if (jobs == null && !jf.index.items().isEmpty()) {
            say("folders.json is not there or not readable: folders with a job were looked for by name, " + jf.roles.toJson());
        }
        return jf;
    }

    /**
     * Open a folder from a process that is not the app's own ({@link #isGuest}). Nothing in it is changed: no write of the app's
     * is finished or cleared away for it, and a folder with a job found by name is known to this process only.
     */
    public static JoyFolder openGuest(JoyFs fs) throws IOException {
        FolderIndex list = listIn(readWhileWritten(fs, INDEX_FILE));
        JoyFolder jf = new JoyFolder(fs, true, FolderRoles.fromJson(readWhileWritten(fs, ROLES_FILE)), list == null ? new FolderIndex() : list);
        jf.roles.reconcile(fs);
        return jf;
    }

    /** True when this process only visits the folder: what the folder keeps for the app is written by the app itself. */
    public boolean isGuest() {
        return guest;
    }

    /** What is the app's alone to do in the folder. */
    private void appOnly(String what) throws IOException {
        if (guest) throw new IOException("Only the app itself does this in the folder: " + what);
    }

    /** The app may be putting a new one in place this moment: then it is set aside beside, and in place again right after. */
    private static JsonObject readWhileWritten(JoyFs fs, String rel) {
        JsonObject o = readJsonQuietly(fs, rel);
        if (o == null) o = readJsonQuietly(fs, rel + OLD_SUFFIX);
        return o != null ? o : readJsonQuietly(fs, rel);
    }

    /** The list as read, or null when it is no list. */
    private static FolderIndex listIn(JsonObject o) {
        if (o == null || !o.has("items") || !o.get("items").isJsonArray()) return null;
        try {
            return FolderIndex.fromJson(o);
        } catch (RuntimeException damaged) {
            return null;
        }
    }

    /** The list again from the folder. Throws when the folder can't be read whole: half a list is none. */
    private void listAgain() throws IOException {
        listLost = true;
        index.scan(fs);
        listLost = false;
        int n = index.items().size();
        if (n > 0) say("index.json was missing, not readable or cut off while it was written: the list was made again from the folder, " + n + " files");
    }

    private void tryListAgain() {
        try {
            listAgain();
        } catch (IOException | RuntimeException away) {
            say("index.json has to be made again, and the folder can't be read whole now (" + away.getMessage() + "): no list is written until it can");
        }
    }

    private static volatile java.util.function.Consumer<String> log;

    /** Where what happened to the folder's own files is told (the phone's log). One per process. */
    public static void setLog(java.util.function.Consumer<String> to) {
        log = to;
    }

    private static void say(String what) {
        java.util.function.Consumer<String> to = log;
        if (to != null) to.accept(what);
    }

    /** No more subfolders than this are checked when the folder opens (each costs two listings). */
    private static final int MAX_RECOVER_DIRS = 48;

    /**
     * The same repair as at the top, for every subfolder the index knows work in. A project kept in
     * "Client A/" whose save was cut off between the two renames was left as "Promo.joyproject.joyold"
     * plus ".joytmp" for good: the top and the hidden folder were the only places ever checked, so the
     * project was missing from the folder until its next save (work-loss audit 2026-11-10).
     * A folder that can't be listed is skipped: this must never stop the folder from opening.
     * The folders with a job of their own (Clips, Exports...) are looked in as well: files shared into a new one are not in the
     * index until the last is in, and the half copy of an app closed before that stayed there for good (LIB-KILL, 12-24).
     * In folders found only now ({@code listMade}) a file set aside comes back, and half copies stay for {@link #clearHalfCopies},
     * which knows an old one from one being made. True when a file came back into its place.
     */
    private boolean recoverInSubfolders(boolean listMade) {
        Set<String> dirs = new java.util.LinkedHashSet<>();
        for (FolderRoles.Role r : FolderRoles.Role.values()) {
            String dir = roles.get(r);
            if (dir != null && !dir.isEmpty()) dirs.add(dir);
        }
        Set<String> known = new HashSet<>(dirs);
        for (FolderIndex.Item it : index.items()) {
            String dir = Placement.parentOf(it.path);
            if (dir.isEmpty() || dir.startsWith(HIDDEN)) continue;
            dirs.add(dir);
            if (dirs.size() >= MAX_RECOVER_DIRS) break;
        }
        boolean mended = false;
        for (String dir : dirs) {
            try {
                if (fs.stat(dir) != null) mended |= recoverInterruptedWrites(fs, dir, !listMade || known.contains(dir));
            } catch (IOException | RuntimeException ignored) {
            }
        }
        return mended;
    }

    /**
     * The half copies an app that was closed left in one folder (LIB-KILL, 12-24). Only what was last written before this
     * run of the app began: a copy being made right now is not touched. Whole files never are.
     */
    public int clearHalfCopies(String dir, long runBegan) throws IOException {
        appOnly("half copies in " + dir);
        if (!dir.isEmpty() && fs.stat(dir) == null) return 0;
        int n = 0;
        for (JoyFs.Entry e : fs.list(dir)) {
            if (e.dir || !e.name.endsWith(TMP_SUFFIX) || e.modified >= runBegan || e.name.startsWith(GUEST_MARK)) continue;
            if (fs.stat(Placement.join(dir, e.name.substring(0, e.name.length() - TMP_SUFFIX.length()) + OLD_SUFFIX)) != null) continue;   // a save's own pair: open() mends it
            if (fs.delete(Placement.join(dir, e.name))) n++;
        }
        return n;
    }

    // ── Atomic writes ────────────────────────────────────────────────────

    /**
     * Write a whole file so that a crash or power cut leaves either the old file or the new one,
     * never a half-written one. Sequence: write {@code name.joytmp}; rename the old file to
     * {@code name.joyold}; rename the temp into place; delete the old. {@link #open} finishes any
     * sequence a crash interrupted.
     */
    public void writeAtomic(String rel, byte[] data) throws IOException {
        writeAtomic(rel, out -> out.write(data));
    }

    /**
     * {@link #writeAtomic(String, byte[])} from a stream, a piece at a time. A drawing can be tens of
     * megabytes; holding all of it in memory just to copy it ran the phone out of memory while it
     * was already holding the picture (work-loss audit 2026-11-10). The stream is not closed here.
     */
    public void writeAtomicFrom(String rel, InputStream in) throws IOException {
        writeAtomic(rel, out -> {
            byte[] buf = new byte[256 * 1024];
            int n;
            while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
        });
    }

    /** BR-slow: a file that is not there yet (checked by the caller against one listing), written without listing its folder. */
    public JoyFs.Entry writeNew(String rel, byte[] data) throws IOException {
        appOnly(rel);
        synchronized (writeLock(rel)) {
            return fs.writeNew(rel, data);
        }
    }

    private interface Body {
        void writeTo(OutputStream out) throws IOException;
    }

    /**
     * One lock per file, shared by every handle in the process. The folder is opened once per screen and service, and a lock
     * per handle let two of them write the same file (the index) at once, each taking the other's temp or old copy: "Could
     * not move index.json.joytmp into place" (STU-7, 11-23). Per file, not one for all (12-22): copying a big recording in
     * held it, and this object's own lock, until the last byte, and anything on the screen that asked the folder a small
     * question waited with it. While a file's bytes are copied nothing but that file is held.
     * It holds within one process; that no other process writes here is what {@link #isGuest} is for.
     */
    private static final java.util.concurrent.ConcurrentHashMap<String, Object> WRITE_LOCKS =
            new java.util.concurrent.ConcurrentHashMap<>();

    private static Object writeLock(String rel) {
        return WRITE_LOCKS.computeIfAbsent(rel.toLowerCase(Locale.ROOT), k -> new Object());
    }

    private void writeAtomic(String rel, Body body) throws IOException {
        appOnly(rel);
        synchronized (writeLock(rel)) {
            writeAtomicLocked(rel, body);
        }
    }

    private void writeAtomicLocked(String rel, Body body) throws IOException {
        String dir = Placement.parentOf(rel);
        String name = Placement.nameOf(rel);
        String tmp = Placement.join(dir, name + TMP_SUFFIX);
        String old = Placement.join(dir, name + OLD_SUFFIX);
        if (fs.stat(tmp) != null) fs.delete(tmp);
        try (OutputStream out = fs.create(tmp)) {
            body.writeTo(out);
        } catch (IOException | RuntimeException e) {   // a full phone: the half-written copy is not left in the folder
            try {
                if (fs.stat(tmp) != null) fs.delete(tmp);
            } catch (IOException | RuntimeException ignored) {
            }
            throw e;
        }
        boolean hadOld = fs.stat(rel) != null;
        if (hadOld) {
            if (fs.stat(old) != null) fs.delete(old);
            if (!fs.rename(rel, name + OLD_SUFFIX)) throw new IOException("Could not set aside " + rel);
        }
        if (!fs.rename(tmp, name)) {
            if (hadOld) fs.rename(old, name);
            throw new IOException("Could not move " + tmp + " into place");
        }
        // P084: the replaced copy of the person's work is kept as an earlier version (at most one every ten minutes)
        if (hadOld && !Versions.keepReplaced(this, rel, old)) fs.delete(old);
    }

    /**
     * The app's own only: another process's half copy is left alone until it is a day old. True when a file that was not there
     * is in its place again.
     */
    static boolean recoverInterruptedWrites(JoyFs fs, String dir) throws IOException {
        return recoverInterruptedWrites(fs, dir, true);
    }

    private static boolean recoverInterruptedWrites(JoyFs fs, String dir, boolean clearHalf) throws IOException {
        boolean mended = false;
        Set<String> names = new HashSet<>();
        for (JoyFs.Entry e : fs.list(dir)) names.add(e.name);
        for (String n : names) {
            if (n.endsWith(OLD_SUFFIX)) {
                String target = n.substring(0, n.length() - OLD_SUFFIX.length());
                String rel = Placement.join(dir, n);
                if (names.contains(target)) {
                    fs.delete(rel);                                      // the new file landed
                } else if (names.contains(target + TMP_SUFFIX)) {
                    mended |= fs.rename(Placement.join(dir, target + TMP_SUFFIX), target);   // the temp was complete
                    fs.delete(rel);
                } else {
                    mended |= fs.rename(rel, target);                              // put the old one back
                }
            }
        }
        if (!clearHalf) return mended;
        List<JoyFs.Entry> now = fs.list(dir);
        names.clear();
        for (JoyFs.Entry e : now) names.add(e.name);
        for (JoyFs.Entry e : now) {
            if (!e.name.endsWith(TMP_SUFFIX)) continue;
            String rel = Placement.join(dir, e.name), target = e.name.substring(0, e.name.length() - TMP_SUFFIX.length());
            if (e.name.startsWith(GUEST_MARK) && !(e.modified > 0 && System.currentTimeMillis() - e.modified > WRITING_STALE_MS)) continue;
            // LIB-indexrace: two processes could leave the list as its temp alone, whole. Deleted, all it knew was gone.
            String whole = Placement.join(dir, target);
            if ((whole.equals(INDEX_FILE) || whole.equals(ROLES_FILE)) && !names.contains(target)
                    && readJsonQuietly(fs, rel) != null && fs.rename(rel, target)) {
                say(target + " was left as " + e.name + " only: put back in its place");
                mended = true;
                continue;
            }
            fs.delete(rel);   // unfinished or unneeded
        }
        return mended;
    }

    public byte[] readAll(String rel) throws IOException {
        try (InputStream in = fs.open(rel)) {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buf = new byte[64 * 1024];
            int n;
            while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
            return out.toByteArray();
        }
    }

    private static JsonObject readJsonQuietly(JoyFs fs, String rel) {
        try {
            if (fs.stat(rel) == null) return null;
            try (InputStream in = fs.open(rel)) {
                ByteArrayOutputStream out = new ByteArrayOutputStream();
                byte[] buf = new byte[16 * 1024];
                int n;
                while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
                JsonElement el = JsonParser.parseString(new String(out.toByteArray(), StandardCharsets.UTF_8));
                return el.isJsonObject() ? el.getAsJsonObject() : null;
            }
        } catch (Exception e) {
            return null;   // the app's own bookkeeping; a damaged file is rebuilt, never fatal
        }
    }

    private void writeJson(String rel, JsonObject o) throws IOException {
        writeAtomic(rel, GSON.toJson(o).getBytes(StandardCharsets.UTF_8));
    }

    public void saveRoles() throws IOException {
        if (guest) {
            say("a guest does not write folders.json; the app does");
            return;
        }
        synchronized (writeLock(ROLES_FILE)) {   // read and written as one: a slower writer must not put an older list back
            writeJson(ROLES_FILE, roles.toJson());
        }
    }

    /**
     * Writes the folder's list. When there was none to read, the folder is read first: a list never goes down shorter than what
     * the folder holds because a file was missing. Throws, and writes nothing, while the folder can't be read whole.
     */
    public void saveIndex() throws IOException {
        if (guest) {
            say("a guest does not write index.json; the app does");
            return;
        }
        synchronized (writeLock(INDEX_FILE)) {
            if (listLost) listAgain();
            writeJson(INDEX_FILE, index.toJson());
        }
        keepRoom();
    }

    /** True once this handle has seen {@link #ROOM_FILE} in its place. */
    private volatile boolean roomKept;

    /**
     * Sets the room aside and has the Trash folder ready, while the phone has space for them; nothing to do after the first
     * time. Called once the Library has read the folder. Folder thread.
     */
    public void keepRoom() {
        if (roomKept || guest) return;
        synchronized (writeLock(ROOM_FILE)) {
            try {
                JoyFs.Entry e = fs.stat(ROOM_FILE);
                if (e == null || e.size < ROOM_BYTES) writeAtomic(ROOM_FILE, new byte[ROOM_BYTES]);
                fs.mkdirs(TRASH);   // a full phone can't make it when the first thing is trashed
                roomKept = true;
            } catch (IOException | RuntimeException noRoom) {
                // there is none to set aside now
            }
        }
    }

    // ── Placing new files ────────────────────────────────────────────────

    /**
     * A free name for {@code desired} inside {@code dir}: "photo.jpg", else "photo 2.jpg"…
     */
    public String freeName(String dir, String desired) throws IOException {
        return ReadableNames.unique(taken(dir), desired);
    }

    /**
     * For a file that already has its name (put back, moved, undone): that very name, however long or odd, unless it is taken.
     * Tidied like a new one, "Dino  walk.mp4" came back from Trash as "Dino walk.mp4" and long names came back cut (12-24).
     */
    private static String freeSame(Set<String> taken, String name) {
        return taken.contains(name.toLowerCase(Locale.ROOT)) ? ReadableNames.unique(taken, name) : name;
    }

    /** Every name in {@code dir}, in lower case, with those on their way in. */
    private Set<String> taken(String dir) throws IOException {
        Set<String> taken = new HashSet<>();
        synchronized (this) {   // before the listing: a copy that lands in between is in one or the other
            for (String rel : arriving) {
                if (Placement.parentOf(rel).equals(dir.toLowerCase(Locale.ROOT))) taken.add(Placement.nameOf(rel));
            }
        }
        for (JoyFs.Entry e : fs.list(dir)) taken.add(e.name.toLowerCase(Locale.ROOT));
        return taken;
    }

    /**
     * Decide where a new file goes and make sure that folder exists, recording any role folder
     * this creates. Returns the folder; pair it with {@link #freeName}.
     */
    public synchronized String prepareDir(Placement.What what, String workRel, String browsingDir,
                                          FileKind supplyKind) throws IOException {
        Placement.Result r = Placement.dirFor(what, workRel, browsingDir, supplyKind, roles);
        if (!r.dir.isEmpty()) fs.mkdirs(r.dir);
        if (r.createsRole != null && roles.get(r.createsRole) == null) {
            String top = r.dir.contains("/") ? r.dir.substring(0, r.dir.indexOf('/')) : r.dir;
            roles.set(r.createsRole, top);
            saveRoles();
        }
        return r.dir;
    }

    /** Told how many bytes of a copy have been written so far (called on the copying thread, at most every ~1 MB, and at the end). */
    public interface Progress {
        void copied(long bytes);
    }

    /** Files being copied in now (lower case): their names are taken although no file has them yet. Guarded by this. */
    private final Set<String> arriving = new HashSet<>();

    /** Copy a stream into the folder as a new file, atomically, and index it. */
    public String addFile(String dir, String desiredName, InputStream in, String origin)
            throws IOException {
        return addFile(dir, desiredName, in, origin, null);
    }

    /**
     * The same, reporting progress for a big file (FILE-1, large share-ins). The copy streams in 256 KB pieces, so memory
     * stays flat whatever the size; a failure part way (a stopped source, no room left) deletes the half-written file.
     * This object's lock is held only to take the name and to put the finished file in place, never while the bytes move.
     */
    public String addFile(String dir, String desiredName, InputStream in, String origin, Progress progress)
            throws IOException {
        return addFile(dir, desiredName, in, origin, progress, null);
    }

    /** Asked once a new file has arrived, before the folder's list or the Library hear of it. */
    interface Arrived {
        /** Null to keep it, or the file that is it already (the new one goes). Throwing drops the new one too. */
        String keepOr(String rel, long size) throws IOException;
    }

    String addFile(String dir, String desiredName, InputStream in, String origin, Progress progress, Arrived arrived)
            throws IOException {
        String name, rel;
        synchronized (this) {
            name = freeName(dir, desiredName);
            rel = Placement.join(dir, name);
            arriving.add(rel.toLowerCase(Locale.ROOT));
        }
        final String held = rel.toLowerCase(Locale.ROOT);
        try {
            rel = copyIn(rel, name, dir, desiredName, in, progress);
        } finally {
            synchronized (this) {
                arriving.remove(held);
            }
        }
        JoyFs.Entry e = fs.stat(rel);
        if (e == null) throw new IOException("Could not save " + rel);
        if (arrived != null) {
            String there;
            try {
                there = arrived.keepOr(rel, e.size);
            } catch (IOException | RuntimeException no) {
                fs.delete(rel);
                throw no;
            }
            if (there != null) {
                fs.delete(rel);
                return there;
            }
        }
        index.put(rel, e.size, e.modified, Fingerprint.of(fs, rel), origin);
        placed(rel, e.size, e.modified, origin);
        return rel;
    }

    private String copyIn(String rel, String name, String dir, String desiredName, InputStream in, Progress progress)
            throws IOException {
        String tmp = guest ? Placement.join(dir, GUEST_MARK + java.util.UUID.randomUUID().toString().substring(0, 8) + TMP_SUFFIX) : rel + TMP_SUFFIX;
        try (OutputStream out = fs.create(tmp)) {
            byte[] buf = new byte[256 * 1024];
            int n;
            long total = 0, lastReported = 0;
            while ((n = in.read(buf)) > 0) {
                out.write(buf, 0, n);
                total += n;
                if (progress != null && total - lastReported >= 1024 * 1024) {
                    progress.copied(total);
                    lastReported = total;
                }
            }
            if (progress != null && total != lastReported) progress.copied(total);
        } catch (IOException | RuntimeException e) {
            // the source failed or was stopped part way: no half-written file is left behind
            try {
                fs.delete(tmp);
            } catch (IOException | RuntimeException ignored) {
                // the first failure is the one to report
            }
            throw e;
        }
        synchronized (this) {
            if (fs.rename(tmp, name)) return rel;
            // something else took the name while the bytes were copied: the next free one, not a lost copy
            String next = freeName(dir, desiredName);
            if (fs.rename(tmp, next)) return Placement.join(dir, next);
        }
        fs.delete(tmp);
        throw new IOException("Could not save " + rel);
    }

    /**
     * LIB-v2: write a whole file where it belongs (crash-safe, as {@link #writeAtomicFrom}), index it and tell the
     * Library it is there. For a file that keeps its own name and place, such as a voice recording's one sound file,
     * which is written again each time the recording changes.
     */
    public String writeAndAnnounce(String rel, InputStream in, String origin) throws IOException {
        writeAtomicFrom(rel, in);
        JoyFs.Entry e = fs.stat(rel);
        if (e == null) throw new IOException("Could not save " + rel);
        FolderIndex.Item had = index.get(rel);
        String o = origin != null ? origin : had != null ? had.origin : null;
        index.put(rel, e.size, e.modified, Fingerprint.of(fs, rel), o);
        placed(rel, e.size, e.modified, o);
        return rel;
    }

    /**
     * LIB-v5: rename a file in place; the extension is kept and a taken name gets " 2", " 3". Its index entry (and
     * where it came from) follows it. Returns the new path, or null when the rename failed.
     */
    public synchronized String renameFile(String rel, String newBase) throws IOException {
        appOnly("rename " + rel);
        String name = Placement.nameOf(rel);
        // The whole of a two-part ending (".palette.json"): kept to its last part, a renamed colour set, brush, paper or
        // look stopped being one.
        String ext = FileKind.endingOf(name);
        String base = newBase.trim();
        String first = ext.lastIndexOf('.') > 0 ? ext.substring(0, ext.lastIndexOf('.')) : "";
        // The new name may come with the ending, or with its first part (the avatar files send "Fox.character").
        for (String tail : new String[] {ext, first}) {
            if (!tail.isEmpty() && base.toLowerCase(Locale.ROOT).endsWith(tail.toLowerCase(Locale.ROOT))) {
                base = base.substring(0, base.length() - tail.length()).trim();
                break;
            }
        }
        if (base.isEmpty() || base.contains("/") || base.contains("\\")) return null;
        if ((base + ext).equals(name)) return rel;
        String want = ReadableNames.sanitize(base + ext);   // before it is compared: "Dino?" for Dino made "Dino 2"
        if (want.equals(name)) return rel;
        String dir = Placement.parentOf(rel);
        boolean capitalsOnly = want.equalsIgnoreCase(name);
        String free = capitalsOnly ? want : freeName(dir, want);
        if (capitalsOnly) {
            // Phone storage takes "Lecture" and "lecture" for one name: asked straight, Android gave "Lecture (1)" and the
            // app said it failed (edge hunt 12-22). By way of a name of its own it is a plain rename.
            String via = freeName(dir, base + HalfRename.VIA + ext);
            if (!fs.rename(rel, via)) return null;
            if (!fs.rename(Placement.join(dir, via), want)) {
                fs.rename(Placement.join(dir, via), name);   // back to how it was
                return null;
            }
        } else if (!fs.rename(rel, free)) return null;
        String to = Placement.join(dir, free);
        follow(rel, to);
        return to;
    }

    /** The Undo of a rename: {@code rel} is called {@code name} again, letter for letter, unless that name is taken now. Null when it failed. */
    public synchronized String renameBack(String rel, String name) throws IOException {
        appOnly("rename " + rel);
        String dir = Placement.parentOf(rel);
        if (Placement.nameOf(rel).equals(name)) return rel;
        String to = Placement.nameOf(rel).equalsIgnoreCase(name) ? name : freeSame(taken(dir), name);
        if (Placement.nameOf(rel).equalsIgnoreCase(to)) return renameFile(rel, FileKind.baseOf(name));
        if (!fs.rename(rel, to)) return null;
        follow(rel, Placement.join(dir, to));
        return Placement.join(dir, to);
    }

    /**
     * LIB-v5: move a file into another folder of the Joy Creator folder ("" is the top); a taken name there gets " 2".
     * Its index entry follows it. Returns the new path, or null when the move failed.
     */
    public synchronized String moveFile(String rel, String toDir) throws IOException {
        appOnly("move " + rel);
        String dir = Placement.parentOf(rel);
        if (dir.equals(toDir)) return rel;
        if (!toDir.isEmpty()) fs.mkdirs(toDir);
        String name = Placement.nameOf(rel), free = freeSame(taken(toDir), name), from = rel;
        if (!free.equals(name)) {
            if (!fs.rename(rel, free)) return null;
            from = Placement.join(dir, free);
        }
        if (!fs.move(from, toDir)) {
            if (!from.equals(rel)) fs.rename(from, name);   // back to how it was
            return null;
        }
        String to = Placement.join(toDir, free);
        follow(rel, to);
        return to;
    }

    /** The index entry of a file that was renamed or moved goes with it, origin and all. */
    private void follow(String from, String to) throws IOException {
        FolderIndex.Item had = index.get(from);
        index.remove(from);
        Versions.follow(this, from, to);
        JoyFs.Entry e = fs.stat(to);
        if (e != null) {
            index.put(to, e.size, e.modified, had != null ? had.fingerprint : Fingerprint.of(fs, to),
                    had != null ? had.origin : null);
            if (had != null && had.size == e.size) index.made(to, had.made);
        }
    }

    // ── A file has joined the folder (LIB-x2) ─────────────────────────────

    /** Told when a finished file joins the folder (an export, a save): the Library shows it without a walk. */
    public interface PlacedListener {
        void onPlaced(JoyFolder folder, String rel, long size, long modified, String origin);
    }

    private static volatile PlacedListener placedListener;

    /** One per app (the Library's shelf). */
    public static void setPlacedListener(PlacedListener l) {
        placedListener = l;
    }

    private void placed(String rel, long size, long modified, String origin) {
        PlacedListener l = placedListener;
        if (l == null) return;
        try {
            l.onPlaced(this, rel, size, modified, origin);
        } catch (RuntimeException ignored) {
            // telling the Library must never fail a save
        }
    }

    // ── Files written in place (STU-5e) ──────────────────────────────────

    /**
     * Where a big file is written in place before it joins the folder. Not a {@code .joytmp}: every
     * {@link #open} deletes those, and the Library opens the folder while an export is still writing.
     */
    public static final String WRITING = HIDDEN + "/Writing";

    /** A leftover in {@link #WRITING} older than this is from a run that died; it is removed. */
    static final long WRITING_STALE_MS = 24L * 60 * 60 * 1000;

    /**
     * Start a file that something else writes in place (an export's muxer): an empty file in
     * {@link #WRITING}, under a free name there. Returns its path; write it through {@link #fs},
     * then {@link #finishWrite} or {@link #dropWrite}. Leftovers a day old are cleared first.
     */
    public synchronized String beginWrite(String desiredName, long now) throws IOException {
        fs.mkdirs(WRITING);
        for (JoyFs.Entry e : fs.list(WRITING)) {
            if (!e.dir && e.modified > 0 && now - e.modified > WRITING_STALE_MS) {
                fs.delete(Placement.join(WRITING, e.name));
            }
        }
        String rel = Placement.join(WRITING, freeName(WRITING, desiredName));
        fs.create(rel).close();
        return rel;
    }

    /**
     * Move a finished {@link #beginWrite} file into {@code dir} under a free name and index it.
     * A move, not a copy: the bytes are already on the disk the folder is on. Returns its path.
     */
    public synchronized String finishWrite(String writingRel, String dir, String desiredName, String origin)
            throws IOException {
        return finish(writingRel, dir, freeName(dir, desiredName), origin);
    }

    /**
     * The same for a file that already has its name (a take brought in from inside the app): that very name, however long or
     * odd, unless it is taken. Throws like {@link #finishWrite} when the folder will not have such a name.
     */
    public synchronized String finishWriteNamed(String writingRel, String dir, String name, String origin) throws IOException {
        if (name.isEmpty() || name.contains("/") || name.contains("\\") || name.equals(".") || name.equals("..")) {
            throw new IOException("Not a name: " + name);
        }
        return finish(writingRel, dir, freeSame(taken(dir), name), origin);
    }

    private String finish(String writingRel, String dir, String name, String origin) throws IOException {
        String staged = writingRel;
        if (!Placement.nameOf(writingRel).equals(name)) {
            if (!fs.rename(writingRel, name)) throw new IOException("Could not name " + writingRel);
            staged = Placement.join(WRITING, name);
        }
        boolean moved;
        try {
            moved = fs.move(staged, dir);
        } catch (IOException | RuntimeException refused) {
            moved = false;      // a folder that says no aloud leaves the file where one that says it quietly does
        }
        if (!moved) {
            if (!staged.equals(writingRel)) fs.rename(staged, Placement.nameOf(writingRel));   // still where the caller left it
            throw new IOException("Could not move " + staged + " into " + dir);
        }
        String rel = Placement.join(dir, name);
        JoyFs.Entry e = fs.stat(rel);
        if (e == null) throw new IOException("Could not save " + rel);
        index.put(rel, e.size, e.modified, Fingerprint.of(fs, rel), origin);
        placed(rel, e.size, e.modified, origin);
        return rel;
    }

    /** Remove a {@link #beginWrite} file that will not be finished (a failed or stopped export). */
    public synchronized void dropWrite(String writingRel) throws IOException {
        if (fs.stat(writingRel) != null) fs.delete(writingRel);
    }

    // ── Trash ────────────────────────────────────────────────────────────

    /** Move a file or folder to Trash. Returns its name in Trash. */
    public synchronized String trash(String rel, long now) throws IOException {
        makeTrash();
        String stamped = ReadableNames.stamp(now, TimeZone.getDefault()) + " " + Placement.nameOf(rel);
        String trashName = freeName(TRASH, stamped);
        String dir = Placement.parentOf(rel);
        String name = Placement.nameOf(rel);
        // The log is read BEFORE the move: read after it, the item just moved would look like one
        // the log had lost (see trashLog) and be listed twice.
        JsonObject log = trashLog();
        // Rename in place first so the move into Trash can never collide with another item's name.
        if (!trashName.equals(name) && !fs.rename(rel, trashName)) throw new IOException("Could not trash " + rel);
        boolean moved;
        try {
            moved = fs.move(Placement.join(dir, trashName), TRASH);
        } catch (IOException | RuntimeException e) {
            // A move that THROWS (a full disk, a lost grant) must put the file back under its own name, exactly as one that
            // returns false does: before, the file stayed in place under its Trash stamp, renamed and not in Trash.
            if (!trashName.equals(name)) {
                try {
                    fs.rename(Placement.join(dir, trashName), name);
                } catch (IOException | RuntimeException ignored) {
                    // the first failure is the one to report
                }
            }
            throw e;
        }
        if (!moved) {
            if (!trashName.equals(name)) fs.rename(Placement.join(dir, trashName), name);
            throw new IOException("Could not trash " + rel);
        }
        JsonObject entry = new JsonObject();
        entry.addProperty("name", trashName);
        entry.addProperty("from", rel);
        entry.addProperty("at", now);
        long versions = Versions.toTrash(this, rel, trashName);
        if (versions > 0) entry.addProperty("versions", versions);
        log.getAsJsonArray("items").add(entry);
        writeTrashLog(log);
        index.remove(rel);
        return trashName;
    }

    /**
     * Put something deleted while this folder was out of reach into Trash as if it had been deleted from {@code from}
     * at {@code at}: Trash lists it under its own name and keeps it the usual time, and Put back brings it to
     * {@code from} (or beside it, if that name is taken). Returns its name in Trash.
     */
    public synchronized String trashCopy(String from, byte[] data, long at) throws IOException {
        appOnly("Trash");
        fs.mkdirs(TRASH);
        String trashName = freeName(TRASH, ReadableNames.stamp(at, TimeZone.getDefault()) + " " + Placement.nameOf(from));
        JsonObject log = trashLog();   // read before the write, as trash() does
        writeAtomic(Placement.join(TRASH, trashName), data);
        index.remove(Placement.join(TRASH, trashName));
        JsonObject entry = new JsonObject();
        entry.addProperty("name", trashName);
        entry.addProperty("from", from);
        entry.addProperty("at", at);
        log.getAsJsonArray("items").add(entry);
        writeTrashLog(log);
        return trashName;
    }

    /**
     * {@link #trashCopy} from a stream, a piece at a time, with the earlier versions of {@code from}. The copy is read back:
     * it is listed in the Trash only when it is whole, and says {@code expects} ({@link SharedCopy#hashOf}) unless that is null.
     * The stream is not closed here.
     */
    public synchronized String trashCopyFrom(String from, InputStream in, String expects, long at) throws IOException {
        makeTrash();
        String trashName = freeName(TRASH, ReadableNames.stamp(at, TimeZone.getDefault()) + " " + Placement.nameOf(from));
        String rel = Placement.join(TRASH, trashName);
        JsonObject log = trashLog();   // read before the write, as trash() does
        final String[] said = {null};
        writeAtomic(rel, out -> said[0] = SharedCopy.hashOf(in, out));
        String there;
        try (InputStream back = fs.open(rel)) {
            there = SharedCopy.hashOf(back, null);
        }
        if (!there.equals(said[0]) || expects != null && !expects.equals(there)) {
            fs.delete(rel);   // our own bad copy, made just now
            throw new IOException("The copy in the Trash is not whole");
        }
        JsonObject entry = new JsonObject();
        entry.addProperty("name", trashName);
        entry.addProperty("from", from);
        entry.addProperty("at", at);
        long versions = Versions.toTrash(this, from, trashName);
        if (versions > 0) entry.addProperty("versions", versions);
        log.getAsJsonArray("items").add(entry);
        writeTrashLog(log);
        return trashName;
    }

    /** Put a Trash item back where it was (or beside it, if that name is taken now). Returns its path. */
    public synchronized String restore(String trashName) throws IOException {
        appOnly("Trash");
        JsonObject log = trashLog();
        JsonArray items = log.getAsJsonArray("items");
        for (int i = 0; i < items.size(); i++) {
            JsonObject e = items.get(i).getAsJsonObject();
            if (!trashName.equals(e.get("name").getAsString())) continue;
            String from = e.get("from").getAsString();
            String dir = homeFor(Placement.parentOf(from));
            String name = freeSame(taken(dir), Placement.nameOf(from));
            if (!fs.moveAs(Placement.join(TRASH, trashName), dir, name)) throw new IOException("Could not restore " + trashName);
            items.remove(i);
            writeTrashLog(log);
            Versions.fromTrash(this, trashName, Placement.join(dir, name));
            return Placement.join(dir, name);
        }
        throw new IOException("Not in Trash: " + trashName);
    }

    /** Where something from {@code dir} goes back: that folder, made again if it has gone, or the top when it can't be made. */
    private String homeFor(String dir) throws IOException {
        if (dir.isEmpty()) return dir;
        for (String d = dir; !d.isEmpty(); d = Placement.parentOf(d)) {   // a file may have the name of one of its folders by now
            JoyFs.Entry e = fs.stat(d);
            if (e != null && !e.dir) return "";
            if (e != null) break;
        }
        fs.mkdirs(dir);
        return dir;
    }

    // ── Many at once (LIB-HUNT 12-24) ─────────────────────────────────────

    /** What {@link #trashMany} or {@link #restoreMany} did with each one. Every name asked for is in exactly one of the three. */
    public static final class Many {
        /** Path to its name in Trash; put back: its name in Trash to its path. */
        public final java.util.Map<String, String> done = new java.util.LinkedHashMap<>();
        /** Not there any more when its turn came. */
        public final List<String> gone = new ArrayList<>();
        /** Still where it was, and why. */
        public final java.util.Map<String, Exception> failed = new java.util.LinkedHashMap<>();
    }

    /** So many are done under one hold of this object, so a small question from the screen waits seconds, not minutes. */
    private static final int AT_ONCE = 200;

    /**
     * {@link #trash} for a whole choice. One by one each file listed its folder, the Trash and the app's own folder again
     * and wrote the list of the Trash again: 2,000 files took the better part of an hour. Here each is looked at once for
     * every {@link #AT_ONCE} files. The Trash list says where each came from BEFORE it moves, so a phone that dies half way
     * still knows; an entry whose file did not go is taken out again (and one that stays has no file, which nobody is shown).
     */
    public Many trashMany(List<String> rels, long now) throws IOException {
        Many m = new Many();
        for (int i = 0; i < rels.size(); i += AT_ONCE) trashSome(rels.subList(i, Math.min(rels.size(), i + AT_ONCE)), now, m);
        return m;
    }

    private synchronized void trashSome(List<String> rels, long now, Many m) throws IOException {
        makeTrash();
        JsonObject log = trashLog();
        JsonArray items = log.getAsJsonArray("items");
        Set<String> taken = taken(TRASH);
        for (JsonElement el : items) taken.add(el.getAsJsonObject().get("name").getAsString().toLowerCase(Locale.ROOT));
        java.util.Map<String, Set<String>> there = new java.util.HashMap<>();
        java.util.Map<String, Exception> unread = new java.util.HashMap<>();
        java.util.Map<String, JsonObject> going = new java.util.LinkedHashMap<>();
        String stamp = ReadableNames.stamp(now, TimeZone.getDefault()) + " ";
        for (String rel : rels) {
            String dir = Placement.parentOf(rel);
            if (!there.containsKey(dir) && !unread.containsKey(dir)) {
                try {
                    Set<String> names = new HashSet<>();
                    for (JoyFs.Entry e : fs.list(dir)) names.add(e.name);
                    there.put(dir, names);
                } catch (IOException | RuntimeException e) {
                    unread.put(dir, e);   // out of reach is not gone
                }
            }
            if (unread.containsKey(dir)) {
                m.failed.put(rel, unread.get(dir));
                continue;
            }
            if (!there.get(dir).contains(Placement.nameOf(rel))) {
                m.gone.add(rel);
                continue;
            }
            JsonObject entry = new JsonObject();
            String name = ReadableNames.unique(taken, stamp + Placement.nameOf(rel));
            taken.add(name.toLowerCase(Locale.ROOT));
            entry.addProperty("name", name);
            entry.addProperty("from", rel);
            entry.addProperty("at", now);
            items.add(entry);
            going.put(rel, entry);
        }
        if (going.isEmpty()) return;
        writeTrashLog(log);
        boolean again = unwritten != null;
        for (java.util.Map.Entry<String, JsonObject> g : going.entrySet()) {
            String rel = g.getKey(), name = g.getValue().get("name").getAsString();
            Exception why = null;
            try {
                if (!fs.moveAs(rel, TRASH, name)) why = new IOException("Could not trash " + rel);
            } catch (IOException | RuntimeException e) {
                why = e;
            }
            if (why != null) {
                m.failed.put(rel, why);
                items.remove(g.getValue());
                again = true;
                continue;
            }
            m.done.put(rel, name);
            index.remove(rel);
            long versions = Versions.toTrash(this, rel, name);
            if (versions > 0) {
                g.getValue().addProperty("versions", versions);
                again = true;
            }
        }
        if (again) writeTrashLog(log);
    }

    /** {@link #restore} for many, by their names in Trash: each back where it was, or beside, or at the top. */
    public Many restoreMany(List<String> trashNames) throws IOException {
        Many m = new Many();
        for (int i = 0; i < trashNames.size(); i += AT_ONCE) {
            restoreSome(trashNames.subList(i, Math.min(trashNames.size(), i + AT_ONCE)), m);
        }
        return m;
    }

    private synchronized void restoreSome(List<String> trashNames, Many m) throws IOException {
        appOnly("Trash");
        JsonObject log = trashLog();
        java.util.Map<String, JsonObject> byName = new java.util.HashMap<>();
        for (JsonElement el : log.getAsJsonArray("items")) byName.put(el.getAsJsonObject().get("name").getAsString(), el.getAsJsonObject());
        Set<String> inTrash = new HashSet<>();
        for (JoyFs.Entry e : fs.list(TRASH)) inTrash.add(e.name);
        java.util.Map<String, String> homes = new java.util.HashMap<>();
        java.util.Map<String, Set<String>> takenIn = new java.util.HashMap<>();
        Set<JsonElement> back = new HashSet<>();
        for (String t : trashNames) {
            JsonObject entry = byName.get(t);
            if (entry == null || !inTrash.contains(t)) {
                m.gone.add(t);
                continue;
            }
            try {
                String from = entry.get("from").getAsString(), was = Placement.parentOf(from);
                String dir = homes.get(was);
                if (dir == null) homes.put(was, dir = homeFor(was));
                Set<String> taken = takenIn.get(dir);
                if (taken == null) takenIn.put(dir, taken = taken(dir));
                String name = freeSame(taken, Placement.nameOf(from));
                if (!fs.moveAs(Placement.join(TRASH, t), dir, name)) throw new IOException("Could not restore " + t);
                taken.add(name.toLowerCase(Locale.ROOT));
                back.add(entry);
                m.done.put(t, Placement.join(dir, name));
                if (Versions.keeps(from)) Versions.fromTrash(this, t, Placement.join(dir, name));
            } catch (IOException | RuntimeException e) {
                m.failed.put(t, e);
            }
        }
        if (back.isEmpty()) return;
        JsonArray keep = new JsonArray();
        for (JsonElement el : log.getAsJsonArray("items")) if (!back.contains(el)) keep.add(el);
        log.add("items", keep);
        writeTrashLog(log);
    }

    /** Names in Trash, oldest first. */
    public synchronized List<String> trashed() {
        List<String> out = new ArrayList<>();
        for (TrashItem t : trashItems()) out.add(t.name);
        return out;
    }

    /** One thing in Trash: its name there, where it came from, and when it was trashed. */
    public static final class TrashItem {
        public final String name;
        public final String from;
        public final long at;

        TrashItem(String name, String from, long at) {
            this.name = name;
            this.from = from;
            this.at = at;
        }

        /** The name it had before it was trashed, e.g. "Lecture 3.joyproject". */
        public String originalName() {
            return Placement.nameOf(from);
        }
    }

    /** Everything in Trash, newest first, for the Trash screen. */
    public synchronized List<TrashItem> trashItems() {
        List<TrashItem> out = new ArrayList<>();
        for (JsonElement el : trashLog().getAsJsonArray("items")) {
            JsonObject e = el.getAsJsonObject();
            out.add(0, new TrashItem(e.get("name").getAsString(), e.get("from").getAsString(), e.get("at").getAsLong()));
        }
        return out;
    }

    /** Remove one Trash item for good. False when it isn't in Trash. */
    public synchronized boolean deleteFromTrash(String trashName) throws IOException {
        appOnly("Trash");
        JsonObject log = trashLog();
        JsonArray items = log.getAsJsonArray("items");
        for (int i = 0; i < items.size(); i++) {
            if (!trashName.equals(items.get(i).getAsJsonObject().get("name").getAsString())) continue;
            deleteTrashed(trashName);
            items.remove(i);
            writeTrashLog(log);
            return true;
        }
        return false;
    }

    /** Size in bytes of a Trash item (a folder counts as 0), or -1 when it is gone. */
    public long trashSize(String trashName) throws IOException {
        JoyFs.Entry e = fs.stat(Placement.join(TRASH, trashName));
        return e == null ? -1 : e.size;
    }

    /**
     * The size of everything in Trash by its name there (a folder counts as 0), from one listing. {@link #trashSize} lists all
     * of Trash for the one item: asked item by item, the Note 9's Trash took 8 seconds to open (12-22).
     */
    public java.util.Map<String, Long> trashSizes() throws IOException {
        java.util.Map<String, Long> out = new java.util.HashMap<>();
        for (JoyFs.Entry e : fs.list(TRASH)) out.put(e.name, e.size);
        // An item's earlier versions count with it: their size was noted when it was trashed, so nothing more is listed.
        for (JsonElement el : trashLog().getAsJsonArray("items")) {
            JsonObject e = el.getAsJsonObject();
            if (e.has("versions")) {
                out.computeIfPresent(e.get("name").getAsString(), (k, size) -> size + e.get("versions").getAsLong());
            }
        }
        return out;
    }

    /** For good: the item, and the earlier versions that went to Trash with it. */
    private void deleteTrashed(String trashName) throws IOException {
        fs.delete(Placement.join(TRASH, trashName));
        String versions = Placement.join(TRASH_VERSIONS, trashName);
        if (fs.stat(versions) != null) fs.delete(versions);
    }

    /** Remove everything in Trash for good. Returns how many items went. */
    public synchronized int emptyTrash() throws IOException {
        appOnly("Trash");
        JsonObject log = trashLog();
        int n = 0;
        for (JsonElement el : log.getAsJsonArray("items")) {
            deleteTrashed(el.getAsJsonObject().get("name").getAsString());
            n++;
        }
        log.add("items", new JsonArray());
        writeTrashLog(log);
        return n;
    }

    /** Remove for good whatever has been in Trash longer than {@link #TRASH_DAYS}. */
    public synchronized int emptyOld(long now) throws IOException {
        return emptyOlderThan(now, TRASH_DAYS * 24L * 60 * 60 * 1000);
    }

    /** Remove for good whatever has been in Trash longer than {@code maxAgeMillis} (the user's Trash setting). */
    public synchronized int emptyOlderThan(long now, long maxAgeMillis) throws IOException {
        appOnly("Trash");
        JsonObject log = trashLog();
        JsonArray items = log.getAsJsonArray("items");
        JsonArray keep = new JsonArray();
        int removed = 0;
        for (JsonElement el : items) {
            JsonObject e = el.getAsJsonObject();
            long at = e.get("at").getAsLong();
            if (now - at > maxAgeMillis) {
                deleteTrashed(e.get("name").getAsString());
                removed++;
            } else {
                keep.add(e);
            }
        }
        if (removed > 0) {
            log.add("items", keep);
            writeTrashLog(log);
        }
        return removed;
    }

    /** The Trash list as it is, while the phone had no room to write it down; the next write that works clears it. */
    private JsonObject unwritten;

    private void makeTrash() throws IOException {
        appOnly("Trash");
        try {
            fs.mkdirs(TRASH);
        } catch (IOException | RuntimeException noRoom) {
            if (!giveUpRoom()) throw noRoom;
            fs.mkdirs(TRASH);
        }
    }

    /** Deletes the room set aside, so the next small write has some. False when there was none. */
    private boolean giveUpRoom() throws IOException {
        roomKept = false;
        return fs.stat(ROOM_FILE) != null && fs.delete(ROOM_FILE);
    }

    /**
     * LIB-MESS (12-23): called when the file itself has already gone where it was going. A full phone can move a file and
     * then have no room for this list: that was told as "couldn't move it to Trash", and the file came back later without
     * its folder. The list is kept in memory instead and written with the next change.
     */
    private void writeTrashLog(JsonObject log) {
        try {
            try {
                writeJson(TRASH_FILE, log);
            } catch (IOException noRoom) {
                if (!giveUpRoom()) throw noRoom;
                writeJson(TRASH_FILE, log);   // with the room set aside for it
            }
            unwritten = null;
        } catch (IOException | RuntimeException noRoom) {
            unwritten = log;
        }
    }

    private JsonObject trashLog() {
        JsonObject o = unwritten != null ? unwritten : readJsonQuietly(fs, TRASH_FILE);
        if (o == null || !o.has("items") || !o.get("items").isJsonArray()) {
            o = new JsonObject();
            o.add("items", new JsonArray());
        }
        adoptUnlistedTrash(o);
        return o;
    }

    /** "2026-10-13 14.32 " at the start of a Trash name: the stamp {@link #trash} puts there. */
    private static final java.util.regex.Pattern TRASH_STAMP =
            java.util.regex.Pattern.compile("^\\d{4}-\\d{2}-\\d{2} \\d{2}\\.\\d{2} (.+)$");

    /**
     * Whatever is in the Trash folder is in the log. The log is one small file; when it could not be
     * read it used to count as empty, and the next thing trashed wrote that over it: everything
     * trashed before could no longer be seen or put back, though the files were still there. The same
     * happened to an item whose log line was never written (the folder went away mid-trash).
     *
     * <p>An item found this way has lost where it came from, so it goes back to the top of the folder
     * under its own name; and it counts as trashed NOW, so it gets the whole keeping time before the
     * Trash rule may remove it (its file time is when it was last edited, which can be months ago).
     * The log is only changed in memory here; the next trash, restore or delete saves it.</p>
     */
    private void adoptUnlistedTrash(JsonObject log) {
        try {
            if (fs.stat(TRASH) == null) return;
            JsonArray items = log.getAsJsonArray("items");
            Set<String> listed = new HashSet<>();
            for (JsonElement el : items) {
                JsonObject e = el.getAsJsonObject();
                if (e.has("name")) listed.add(e.get("name").getAsString());
            }
            long now = System.currentTimeMillis();
            for (JoyFs.Entry e : fs.list(TRASH)) {
                if (listed.contains(e.name) || e.name.endsWith(TMP_SUFFIX) || e.name.endsWith(OLD_SUFFIX)) continue;
                java.util.regex.Matcher m = TRASH_STAMP.matcher(e.name);
                JsonObject entry = new JsonObject();
                entry.addProperty("name", e.name);
                entry.addProperty("from", m.matches() ? m.group(1) : e.name);
                entry.addProperty("at", now);
                items.add(entry);
            }
        } catch (IOException | RuntimeException ignored) {
            // The folder can't be listed right now: the log as read is all there is to go on.
        }
    }
}
