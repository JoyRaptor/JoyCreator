package com.fadcam.joyfolder.studio;

import android.content.Context;
import android.database.Cursor;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.provider.OpenableColumns;
import android.util.Log;

import com.fadcam.FLog;
import com.fadcam.joyfolder.FileKind;
import com.fadcam.joyfolder.FolderIndex;
import com.fadcam.joyfolder.JoyFolder;
import com.fadcam.joyfolder.JoyFs;
import com.fadcam.joyfolder.Placement;
import com.fadcam.joyfolder.ReadableNames;
import com.fadcam.joyfolder.UsageMap;
import com.fadcam.joyfolder.android.JoyFolderHome;
import com.fadcam.joyfolder.android.SafJoyFs;
import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.gson.JsonPrimitive;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Keeps every Studio project in the user's Joy Creator folder, so uninstalling the app loses
 * nothing.
 *
 * <p>The app keeps editing its own fast working copy exactly as before. A few seconds after each
 * save, the project is written to the folder as {@code <Project name>.joyproject}: the same
 * readable JSON, with every file that only lives inside the app (imported pictures, extracted
 * audio, clips under {@code Android/data}) copied into the folder beside it and referred to by its
 * path in the folder ({@code joy:Lecture 3 image.jpg}). Files the user owns elsewhere (SD card,
 * Downloads) are left where they are: an uninstall can't touch them.</p>
 *
 * <p>After a reinstall, {@link #restoreMissing} reads those files back and points each project at
 * its media inside the folder. Files moved around in a file manager are found again by
 * fingerprint.</p>
 */
public final class StudioMirror {

    private static final String TAG = "StudioMirror";
    private static final String STATE = JoyFolder.HIDDEN + "/studio.json";
    static final String JOY = "joy:";
    private static final long DEBOUNCE_MS = 4000;
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();

    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static final Map<String, Runnable> PENDING = new HashMap<>();
    /**
     * Projects with a mirror waiting on the folder thread, not yet started. A mirror copies the project as it is when it
     * RUNS, so a second one waiting behind it adds nothing: while one long mirror ran, every auto-save queued another
     * (owner's Note 20, 12-21: 94 saves during a 15-minute voice clean-up, up to 60 mirrors queued, waits of 9 minutes,
     * each 5-73 s, all competing with the bake for the disk). Now at most one waits per project.
     */
    private static final java.util.Set<String> QUEUED = java.util.Collections.synchronizedSet(new java.util.HashSet<>());

    private StudioMirror() {}

    // ── Hooks ────────────────────────────────────────────────────────────

    /** Called after every successful project save. Cheap: schedules a mirror a few seconds later. */
    public static void onProjectSaved(Context context, String projectId) {
        final Context app = context.getApplicationContext();
        if (!JoyFolderHome.isChosen(app)) return;
        noteOwed(app, projectId);
        MAIN.post(() -> {
            Runnable old = PENDING.remove(projectId);
            if (old != null) MAIN.removeCallbacks(old);
            Runnable r = new Runnable() {
                @Override public void run() {
                    PENDING.remove(projectId);
                    if (!QUEUED.add(projectId)) return;   // one is already waiting; it will copy this save too
                    JoyFolderHome.io().execute(() -> {
                        QUEUED.remove(projectId);         // a save from here on queues the next one
                        try {
                            mirror(app, projectId);
                        } catch (Exception e) {
                            Log.w(TAG, "Mirror failed for " + projectId, e);
                        }
                    });
                }
            };
            PENDING.put(projectId, r);
            MAIN.postDelayed(r, DEBOUNCE_MS);
        });
    }

    // ── Folder copies still owed ─────────────────────────────────────────
    //
    // The folder copy is written a few seconds after a save, from memory of what is waiting. If the
    // app is closed inside those seconds (or the copy fails: the folder was out of reach), nothing
    // remembered that a copy was owed, and the folder stayed one save behind until that project was
    // next saved, which for a finished project is never (work-loss audit 2026-11-10). So what is
    // owed is written down, crossed off when the copy lands, and caught up when the app next opens.

    private static final String OWED_PREFS = "joy_mirror_owed";

    private static void noteOwed(Context app, String projectId) {
        android.content.SharedPreferences p = app.getSharedPreferences(OWED_PREFS, Context.MODE_PRIVATE);
        if (!p.contains(projectId)) p.edit().putBoolean(projectId, true).apply();
    }

    private static void noteDone(Context app, String projectId) {
        android.content.SharedPreferences p = app.getSharedPreferences(OWED_PREFS, Context.MODE_PRIVATE);
        if (p.contains(projectId)) p.edit().remove(projectId).apply();
    }

    private static final java.util.concurrent.atomic.AtomicBoolean CAUGHT_UP = new java.util.concurrent.atomic.AtomicBoolean();

    /**
     * Does the app hold this project? Its newest save can be missing for the moment (a save stopped between its two
     * renames) with the one before it, and the new one whole beside it, still there: that is not a deleted project,
     * and a folder copy must not be put in its place.
     */
    private static boolean hasSave(File dir) {
        return new File(dir, "project.json").isFile() || new File(dir, "project.json.bak").isFile();
    }

    /**
     * Write the folder copies that were owed when the app last closed. Once per run, a little after
     * the app opens, on the folder's thread. Costs nothing when nothing is owed (most starts).
     */
    public static void catchUpOwed(Context context) {
        final Context app = context.getApplicationContext();
        if (!CAUGHT_UP.compareAndSet(false, true)) return;   // never the class's lock here: a folder copy holds it for seconds
        if (!JoyFolderHome.isChosen(app)) return;
        final java.util.Set<String> owed = new java.util.HashSet<>(
                app.getSharedPreferences(OWED_PREFS, Context.MODE_PRIVATE).getAll().keySet());
        if (owed.isEmpty()) return;
        MAIN.postDelayed(() -> JoyFolderHome.io().execute(() -> {
            for (String id : owed) {
                try {
                    if (!hasSave(new File(projectsRoot(app), id))) {
                        noteDone(app, id);   // deleted since: nothing is owed
                        continue;
                    }
                    mirror(app, id);
                } catch (Exception e) {
                    Log.w(TAG, "Owed folder copy of " + id + " still not written", e);
                }
            }
        }), 6000);
    }

    /**
     * ProjectStorage.delete's one question: with a Joy Creator folder in use, could this project and every
     * file that lives only inside the app NOT be made safe in the folder first? Then the delete must not
     * happen. Without a folder: false (that delete is final, and the person was told so before it).
     * Folder I/O: never the main thread.
     */
    public static boolean deleteUnsafe(Context context, String projectId) {
        return JoyFolderHome.isChosen(context.getApplicationContext()) && !readyToDelete(context, projectId);
    }

    /**
     * Before a delete: bring the project's folder copy up to date NOW, not a few seconds from now, so
     * what goes to Trash is the project as it is (work-loss audit 2026-11-10: the copy in Trash was
     * whatever the last background copy had caught, and for a project deleted moments after it was
     * made there was no copy at all). Folder I/O: never the main thread.
     *
     * <p>Its pictures, clips and sounds go too, even for someone who chose "Just the projects" or who
     * picked the folder before having any (launch bug hunt 11-15, A5): the delete removes the app's
     * own copy of them, so without this the project came back from Trash with its media gone.
     *
     * @return true only when the folder holds an up-to-date copy of this project AND every file that
     *         lived only inside the app is in the folder too, so the delete can really be undone
     */
    private static boolean readyToDelete(Context context, String projectId) {
        final Context app = context.getApplicationContext();
        if (!JoyFolderHome.isChosen(app)) return false;
        MAIN.post(() -> {
            Runnable waiting = PENDING.remove(projectId);
            if (waiting != null) MAIN.removeCallbacks(waiting);
        });
        try {
            // What the folder holds NOW: a copy deleted in a file manager since was still believed to be there, and the
            // app's own, the last one, went with the project (edge hunt 12-22).
            JoyFolder folder = JoyFolderHome.open(app);
            if (folder != null) folder.index.scan(folder.fs);
            Result r = mirror(app, projectId, null, true);
            if (r.uncopied > 0) {
                Log.w(TAG, "Not deleting " + projectId + ": " + r.uncopied + " media file(s) could not be copied "
                        + "into the folder " + r.problems);
                return false;
            }
        } catch (Exception e) {
            Log.w(TAG, "Not deleting " + projectId + ": its folder copy could not be brought up to date", e);
            return false;
        }
        try {
            return folderPathOf(app, projectId) != null;
        } catch (Exception e) {
            return false;
        }
    }

    /** Called when the user deletes a project in the app: its folder copy goes to Trash. */
    public static void onProjectDeleted(Context context, String projectId) {
        final Context app = context.getApplicationContext();
        if (!JoyFolderHome.isChosen(app)) return;
        JoyFolderHome.io().execute(() -> {
            try {
                JoyFolder jf = JoyFolderHome.open(app);
                if (jf == null) return;
                State st = State.load(jf);
                String rel = st.projectPath(projectId);
                if (rel != null && jf.fs.stat(rel) != null) {
                    String trashed = jf.trash(rel, System.currentTimeMillis());
                    synchronized (RECENTLY_TRASHED) {
                        RECENTLY_TRASHED.put(projectId, trashed);
                    }
                }
                st.projects.remove(projectId);
                st.save(jf);
            } catch (Exception e) {
                Log.w(TAG, "Could not move the folder copy of " + projectId + " to Trash", e);
            }
        });
    }

    /** Where each project's own file was last kept, by project id (LIB-MESS: a second file of one is a copy). Folder I/O. */
    public static Map<String, String> projectPlaces(JoyFolder jf) {
        Map<String, String> out = new HashMap<>();
        for (Map.Entry<String, State.Project> e : State.load(jf).projects.entrySet()) out.put(e.getKey(), e.getValue().path);
        return out;
    }

    /**
     * Where the project's own file is in the Joy Creator folder ("Client A/Promo.joyproject"), or
     * null when it hasn't been saved there yet. Exports go beside it. Folder I/O: not the main thread.
     */
    public static String folderPathOf(Context context, String projectId) {
        JoyFolder jf = JoyFolderHome.open(context);
        if (jf == null) return null;
        State st = State.load(jf);
        String rel = st.projectPath(projectId);
        try {
            if (rel != null && jf.fs.stat(rel) != null) return rel;
            return findById(jf, projectId);
        } catch (IOException e) {
            return null;
        }
    }

    /** Project id → its name in the folder's Trash, for the Undo right after a delete. */
    private static final Map<String, String> RECENTLY_TRASHED = new HashMap<>();

    /**
     * Undo a delete just made: put the projects' folder copies back and bring them into the app.
     * Runs on the folder thread; {@code onDone} is called on the main thread with how many came back.
     */
    public static void undoDelete(Context context, java.util.Collection<String> projectIds,
                                  java.util.function.IntConsumer onDone) {
        final Context app = context.getApplicationContext();
        final List<String> ids = new ArrayList<>(projectIds);
        JoyFolderHome.io().execute(() -> {   // queued after the deletes, so their Trash names exist
            int back = 0;
            try {
                JoyFolder jf = JoyFolderHome.open(app);
                if (jf != null) {
                    for (String id : ids) {
                        String name;
                        synchronized (RECENTLY_TRASHED) {
                            name = RECENTLY_TRASHED.remove(id);
                        }
                        if (name == null) continue;
                        jf.restore(name);
                    }
                    back = restoreMissing(app, null);
                }
            } catch (Exception e) {
                Log.w(TAG, "Undo delete failed", e);
            }
            final int n = back;
            MAIN.post(() -> onDone.accept(n));
        });
    }

    // ── Mirror ───────────────────────────────────────────────────────────

    /** Progress for the setup screen. */
    public interface Progress {
        void onStep(String what);
    }

    public static final class Result {
        public int projects;
        public int filesCopied;
        public long bytesCopied;
        /** Media that lives only inside the app and could not be copied into the folder this time. */
        public int uncopied;
        public final List<String> problems = new ArrayList<>();
    }

    /** Mirror every project now. Runs on the calling thread: use {@link JoyFolderHome#io()}. */
    public static Result mirrorAll(Context context, Progress progress) {
        Result res = new Result();
        File root = projectsRoot(context);
        File[] dirs = root.listFiles();
        if (dirs == null) return res;
        JoyFolder folder = JoyFolderHome.open(context);
        if (folder != null) {
            try {
                folder.index.scan(folder.fs);   // so files already in the folder are reused, not copied again
            } catch (IOException e) {
                res.problems.add("Couldn't read the folder: " + e.getMessage());
            }
        }
        for (File d : dirs) {
            if (!new File(d, "project.json").isFile()) continue;
            try {
                Result one = mirror(context, d.getName(), progress);
                res.projects++;
                res.filesCopied += one.filesCopied;
                res.bytesCopied += one.bytesCopied;
                res.problems.addAll(one.problems);
            } catch (Exception e) {
                res.problems.add(d.getName() + ": " + e.getMessage());
            }
        }
        JoyFolder jf = JoyFolderHome.open(context);
        if (jf != null) {
            try {
                jf.saveIndex();
            } catch (IOException ignored) {
            }
        }
        return res;
    }

    static Result mirror(Context context, String projectId) throws IOException {
        return mirror(context, projectId, null);
    }

    static Result mirror(Context context, String projectId, Progress progress) throws IOException {
        return mirror(context, projectId, progress, false);
    }

    /**
     * @param forceMedia copy the pictures, clips and sounds that live only inside the app even when the
     *                   person chose "Just the projects": a delete is about to remove the only copy
     */
    static synchronized Result mirror(Context context, String projectId, Progress progress, boolean forceMedia)
            throws IOException {
        Result res = new Result();
        final long began = android.os.SystemClock.elapsedRealtime();
        JoyFolder jf = JoyFolderHome.open(context);
        SafJoyFs saf = JoyFolderHome.fsOf(jf);
        if (jf == null) return res;
        File projectDir = new File(projectsRoot(context), projectId);
        File json = new File(projectDir, "project.json");
        if (!json.isFile()) return res;
        JsonObject root = JsonParser.parseString(readText(json)).getAsJsonObject();
        String name = root.has("name") && root.get("name").isJsonPrimitive() ? root.get("name").getAsString() : "Untitled";
        if (progress != null) progress.onStep(name);

        State st = State.load(jf);
        String workRel = placeProject(jf, st, projectId, name);

        boolean copyMedia = forceMedia || JoyFolderHome.copyMediaAllowed(context);
        Map<String, String> files = new LinkedHashMap<>();
        final Map<String, String> locals = new LinkedHashMap<>();
        final java.util.Set<String> outside = new java.util.LinkedHashSet<>();
        final FolderIndex.Look look = new FolderIndex.Look();
        final java.util.concurrent.atomic.AtomicReference<Map<String, String>> known =
                new java.util.concurrent.atomic.AtomicReference<>();
        rewrite(root, com.fadcam.joyfolder.ProjectRefs.once(value -> {
            Uri uri = parse(value);
            // Already in the folder (a restored project): keep it as a folder path.
            if (saf != null && uri != null && "content".equals(uri.getScheme())) {
                String rel = saf.relOf(uri);
                if (rel != null) {
                    String fp;
                    if (jf.fs.stat(rel) != null) {
                        fp = jf.index.fingerprintOf(jf.fs, rel);
                    } else {
                        // Moved since the project loaded: keep what we knew, so it can still be found.
                        if (known.get() == null) known.set(knownFingerprints(jf, projectId));
                        fp = known.get().get(rel);
                    }
                    files.put(rel, fp);
                    return JOY + rel;
                }
            }
            if (value.startsWith(JOY)) return value;
            if (isOutside(context, value)) outside.add(value);
            if (!copyMedia) return value;
            Source src = atRisk(context, projectDir, value, uri);
            if (src == null) return value;
            String rel = copyIn(context, jf, st, src, workRel, name, res, look);
            if (rel == null) {
                res.uncopied++;   // still only inside the app
                return value;
            }
            files.put(rel, st.mediaFingerprint(rel));
            // A file from inside the project's own folder: remember where, so a restore puts it back
            // there instead of leaving the project pointing at the folder (ProjectLocals).
            String place = ProjectLocals.placeOf(projectDir, value, src.file != null ? src.file.getPath() : null);
            if (place != null) locals.put(rel, place);
            return JOY + rel;
        }));
        JsonObject block = new JsonObject();
        block.addProperty("version", 1);
        if (!locals.isEmpty()) {
            JsonObject places = new JsonObject();
            for (Map.Entry<String, String> e : locals.entrySet()) places.addProperty(e.getKey(), e.getValue());
            block.add("locals", places);
        }
        JsonObject fps = new JsonObject();
        for (Map.Entry<String, String> e : files.entrySet()) fps.addProperty(e.getKey(), e.getValue());
        block.add("files", fps);
        // Timeline marks and regions live beside project.json, not in it, so the folder copy had none:
        // an uninstall or a new phone brought the project back with every mark gone (work-loss audit
        // 2026-11-10). They ride along here and restoreMissing puts them back.
        JsonObject marks = ProjectSidecars.read(projectDir);
        if (marks != null) block.add("sidecars", marks);
        root.add("joyFolder", block);

        byte[] bytes = GSON.toJson(root).getBytes(StandardCharsets.UTF_8);
        String hash = sha(bytes);
        State.Project p = st.projects.get(projectId);
        if (p == null || !hash.equals(p.hash) || jf.fs.stat(workRel) == null) {
            jf.writeAtomic(workRel, bytes);
            JoyFs.Entry e = jf.fs.stat(workRel);
            if (e != null) jf.index.put(workRel, e.size, e.modified, null, "mirror");
        }
        st.projects.put(projectId, new State.Project(workRel, hash));
        st.save(jf);
        if (res.filesCopied > 0) jf.saveIndex();
        rememberOutside(context, projectId, outside);
        // The copy is in the folder. A media file that could not be copied is a problem of its own
        // (res.problems), tried again with every later save; the project itself is no longer owed.
        noteDone(context.getApplicationContext(), projectId);
        // JF-MIR: a slow one left no trace in the owner's log (12-21)
        Log.i(TAG, "folder copy of " + projectId + " took " + (android.os.SystemClock.elapsedRealtime() - began) + " ms ("
                + files.size() + " files in the folder, " + res.filesCopied + " copied, " + bytes.length / 1024 + " KB)");
        return res;
    }

    /** The project's path in the folder: where it was, found again if moved, renamed with the project. */
    private static String placeProject(JoyFolder jf, State st, String projectId, String name) throws IOException {
        String desired = ReadableNames.sanitize(name) + FileKind.PROJECT.ending();
        String rel = st.projectPath(projectId);
        if (rel != null && jf.fs.stat(rel) == null) rel = findById(jf, projectId);
        if (rel == null) {
            String dir = jf.prepareDir(Placement.What.NEW_WORK, null, null, null);
            return Placement.join(dir, jf.freeName(dir, desired));
        }
        String current = Placement.nameOf(rel);
        if (!current.equalsIgnoreCase(desired)) {
            String dir = Placement.parentOf(rel);
            String fresh = jf.freeName(dir, desired);
            if (jf.fs.rename(rel, fresh)) {
                String now = Placement.join(dir, fresh);
                com.fadcam.joyfolder.Versions.follow(jf, rel, now);
                return now;
            }
        }
        return rel;
    }

    /** A .joyproject the user moved or renamed in a file manager, found by the id inside it. */
    private static String findById(JoyFolder jf, String projectId) throws IOException {
        jf.index.scan(jf.fs);
        for (FolderIndex.Item it : jf.index.items()) {
            if (FileKind.of(Placement.nameOf(it.path)) != FileKind.PROJECT) continue;
            if (projectId.equals(readId(jf, it.path))) return it.path;
        }
        return null;
    }

    private static String readId(JoyFolder jf, String rel) {
        try (InputStream in = jf.fs.open(rel)) {
            byte[] head = new byte[8192];
            int n = in.read(head);
            if (n <= 0) return null;
            String s = new String(head, 0, n, StandardCharsets.UTF_8);
            java.util.regex.Matcher m = java.util.regex.Pattern.compile("\"id\"\\s*:\\s*\"([^\"]+)\"").matcher(s);
            return m.find() ? m.group(1) : null;
        } catch (IOException e) {
            return null;
        }
    }

    // ── What is at risk ──────────────────────────────────────────────────

    /** A file the app holds that an uninstall would delete. */
    private static final class Source {
        File file;          // a local file, or
        Uri uri;            // one of our own content URIs
        String name;
        long size;
        long modified;

        String key() {
            return (file != null ? file.getAbsolutePath() : uri.toString()) + "|" + size + "|" + modified;
        }

        InputStream open(Context c) throws IOException {
            if (file != null) return new FileInputStream(file);
            InputStream in = c.getContentResolver().openInputStream(uri);
            if (in == null) throw new IOException("Cannot read " + uri);
            return in;
        }
    }

    private static Source atRisk(Context c, File projectDir, String value, Uri uri) {
        File f = null;
        if (value.startsWith("project://")) {
            f = new File(projectDir, value.substring("project://".length()));
        } else if (value.startsWith("file://") && uri != null && uri.getPath() != null) {
            f = new File(uri.getPath());
        } else if (value.startsWith("/")) {
            f = new File(value);
        }
        if (f != null) {
            if (!f.isFile() || !insideApp(c, f)) return null;
            Source s = new Source();
            s.file = f;
            s.name = f.getName();
            s.size = f.length();
            s.modified = f.lastModified();
            return s;
        }
        if (uri != null && "content".equals(uri.getScheme()) && uri.getAuthority() != null
                && uri.getAuthority().startsWith(c.getPackageName())) {
            Source s = new Source();
            s.uri = uri;
            s.name = displayName(c, uri);
            s.size = 0;
            s.modified = 0;
            return s;
        }
        return null;
    }

    /** True for anything under this app's own storage, which Android deletes with the app. */
    static boolean insideApp(Context c, File f) {
        String path = canonical(f);
        List<File> roots = new ArrayList<>();
        roots.add(c.getFilesDir().getParentFile());
        File ext = c.getExternalFilesDir(null);
        if (ext != null && ext.getParentFile() != null) roots.add(ext.getParentFile());
        File[] all = c.getExternalFilesDirs(null);
        if (all != null) for (File d : all) if (d != null && d.getParentFile() != null) roots.add(d.getParentFile());
        for (File r : roots) {
            String rp = canonical(r);
            if (path.equals(rp) || path.startsWith(rp + File.separator)) return true;
        }
        return false;
    }

    private static String copyIn(Context c, JoyFolder jf, State st, Source src, String workRel,
                                 String projectName, Result res, FolderIndex.Look look) {
        String key = src.key();
        State.Media known = st.media.get(key);
        try {
            if (known != null) {
                String now = jf.index.findThere(jf.fs, known.path, known.fp, look);
                if (now != null) {
                    if (!now.equals(known.path)) st.media.put(key, new State.Media(now, known.fp));
                    return now;
                }
            }
            // One copy per file: the same picture or clip used by several projects (each of which
            // may hold its own copy inside the app) is stored in the folder once.
            if (src.file != null) {
                String fp;
                try (InputStream in = new FileInputStream(src.file)) {
                    fp = com.fadcam.joyfolder.Fingerprint.of(in, src.size);
                }
                String same = jf.index.findThere(jf.fs, null, fp, look);
                if (same != null) {
                    st.media.put(key, new State.Media(same, fp));
                    return same;
                }
            }
            String dir = jf.prepareDir(Placement.What.IMPORT, workRel, null, null);
            String name = readableMediaName(src.name, projectName);
            Log.i(TAG, "copying " + name + " into the folder, " + src.size / (1024 * 1024) + " MB");
            String rel;
            try (InputStream in = src.open(c)) {
                rel = jf.addFile(dir, name, in, "mirror");
            }
            look.changed();
            FolderIndex.Item it = jf.index.get(rel);
            st.media.put(key, new State.Media(rel, it != null ? it.fingerprint : null));
            res.filesCopied++;
            res.bytesCopied += it != null ? it.size : 0;
            return rel;
        } catch (IOException e) {
            res.problems.add(src.name + ": " + e.getMessage());
            return null;
        }
    }

    /** Keep a human name; replace a code-like one ("d122fdc4-….jpg") with "Lecture 3 image.jpg". */
    static String readableMediaName(String original, String projectName) {
        String name = original == null ? "" : original;
        String base = FileKind.baseOf(name);
        if (!ReadableNames.looksCodeLike(base)) return ReadableNames.sanitize(name);
        String word;
        switch (FileKind.of(name)) {
            case IMAGE: word = "image"; break;
            case VIDEO: word = "video"; break;
            case AUDIO: word = "sound"; break;
            case FONT: word = "font"; break;
            default: word = "file";
        }
        return ReadableNames.sanitize(projectName + " " + word + FileKind.endingOf(name));
    }

    // ── Gather into one folder (the folder's Consolidate) ────────────────

    /** What gathering a project would do, worked out before anything moves (for the dialog). */
    public static final class Gather {
        public com.fadcam.joyfolder.ConsolidatePlan plan;
        public String projectName;
        /** True when the user already has an Assets folder (shared files default to it). */
        public boolean hasAssets;
        /** Recordings the project uses inside the Recordings folder (the "also move recordings" box). */
        public int recordingsUsed;
        Map<String, String> idByWork = new HashMap<>();
        java.util.List<String> allFiles;
        java.util.Set<String> dirs;
        UsageMap usage;
        String workRel;
    }

    /**
     * Plan "Gather <project> into one folder". Mirrors the project first so its folder copy is
     * current. Folder I/O: call on {@link JoyFolderHome#io()}. Null when the folder isn't reachable.
     */
    public static Gather planGather(Context context, String projectId,
                                    com.fadcam.joyfolder.ConsolidatePlan.Options opts) throws IOException {
        JoyFolder jf = JoyFolderHome.open(context);
        if (jf == null) return null;
        mirror(context, projectId);
        State st = State.load(jf);
        String workRel = st.projectPath(projectId);
        if (workRel == null || jf.fs.stat(workRel) == null) workRel = findById(jf, projectId);
        if (workRel == null) return null;

        Gather g = new Gather();
        g.workRel = workRel;
        g.projectName = FileKind.baseOf(Placement.nameOf(workRel));
        g.hasAssets = jf.roles.get(com.fadcam.joyfolder.FolderRoles.Role.ASSETS) != null;
        jf.index.scan(jf.fs);
        g.allFiles = new ArrayList<>();
        for (FolderIndex.Item it : jf.index.items()) g.allFiles.add(it.path);
        g.dirs = new java.util.HashSet<>();
        for (String d : new String[]{"", Placement.parentOf(workRel)}) {
            for (JoyFs.Entry e : jf.fs.list(d)) if (e.dir) g.dirs.add(Placement.join(d, e.name));
        }
        java.util.List<String> used = readUsage(jf, st, g);
        String recordings = jf.roles.get(com.fadcam.joyfolder.FolderRoles.Role.RECORDINGS);
        if (recordings != null) for (String f : used) if (Placement.isInside(f, recordings)) g.recordingsUsed++;
        g.plan = com.fadcam.joyfolder.ConsolidatePlan.plan(workRel, used, g.allFiles, g.dirs, g.usage, jf.roles, opts);
        return g;
    }

    /**
     * Which works use which files, from every project's folder copy, into {@code g}.
     * @return the files {@code g.workRel} uses
     */
    private static java.util.List<String> readUsage(JoyFolder jf, State st, Gather g) {
        g.usage = new UsageMap();
        java.util.List<String> used = new ArrayList<>();
        for (Map.Entry<String, State.Project> p : st.projects.entrySet()) g.idByWork.put(p.getValue().path, p.getKey());
        for (FolderIndex.Item it : jf.index.items()) {
            if (FileKind.of(Placement.nameOf(it.path)) != FileKind.PROJECT) continue;
            for (String f : filesOfCopy(jf, it.path)) {
                g.usage.add(it.path, f);
                if (it.path.equals(g.workRel)) used.add(f);
            }
        }
        return used;
    }

    // ── Earned folders ───────────────────────────────────────────────────

    /**
     * A folder worth offering now ("38 recordings at the top: put them in a Recordings folder?"),
     * or null. Recordings are known by the recorder's names. Folder I/O: call on {@link JoyFolderHome#io()}.
     */
    public static com.fadcam.joyfolder.Suggestions.Suggestion suggestion(
            Context context, java.util.Set<com.fadcam.joyfolder.FolderRoles.Role> dismissed) throws IOException {
        JoyFolder jf = JoyFolderHome.open(context);
        if (jf == null) return null;
        if (jf.roles.reconcile(jf.fs)) jf.saveRoles();
        jf.index.scan(jf.fs);
        java.util.List<com.fadcam.joyfolder.Suggestions.Suggestion> all = com.fadcam.joyfolder.Suggestions.check(
                jf.index, jf.roles, dismissed,
                name -> com.fadcam.utils.RecordingStoragePaths.JoyKind.ofName(name) != null);
        return all.isEmpty() ? null : all.get(0);
    }

    /**
     * "Yes" to a suggestion: make the folder, move the pile in, give the folder its role so new
     * recordings (or exports) go there too, and keep every project pointing at its files.
     *
     * @return how many files moved
     */
    public static int fileAway(Context context, com.fadcam.joyfolder.Suggestions.Suggestion s) throws IOException {
        JoyFolder jf = JoyFolderHome.open(context);
        if (jf == null || s == null) return 0;
        jf.index.scan(jf.fs);
        Gather g = new Gather();
        g.allFiles = new ArrayList<>();
        for (FolderIndex.Item it : jf.index.items()) g.allFiles.add(it.path);
        g.plan = com.fadcam.joyfolder.Suggestions.plan(s, g.allFiles);
        readUsage(jf, State.load(jf), g);
        jf.fs.mkdirs(g.plan.boxDir);
        jf.roles.set(s.role, g.plan.boxDir);
        jf.saveRoles();
        return applyGather(context, g);
    }

    /** The folder files a project's folder copy points at (its joy: references) that are there now. */
    private static java.util.List<String> filesOfCopy(JoyFolder jf, String rel) {
        return filesOfCopy(jf, rel, true);
    }

    /**
     * @param onlyThere true to keep only files still in the folder (one stat each over the folder picker, which is slow
     *                  on a big folder); a "is this file used" question does not need it: a reference to a file that is
     *                  gone never matches one that is there (LIB-trash, 12-11: the Note 9's Move to Trash spent 150 s
     *                  stat-ing every file of every project copy)
     */
    private static java.util.List<String> filesOfCopy(JoyFolder jf, String rel, boolean onlyThere) {
        java.util.List<String> out = new ArrayList<>();
        try {
            JsonObject copy = JsonParser.parseString(new String(jf.readAll(rel), StandardCharsets.UTF_8)).getAsJsonObject();
            if (copy.has("joyFolder") && copy.getAsJsonObject("joyFolder").has("files")) {
                for (Map.Entry<String, JsonElement> e : copy.getAsJsonObject("joyFolder").getAsJsonObject("files").entrySet()) {
                    if (!onlyThere || jf.fs.stat(e.getKey()) != null) out.add(e.getKey());
                }
            }
        } catch (Exception ignored) {
        }
        return out;
    }

    /**
     * Carry out a gather plan: move the files, then bring every affected project's records up to
     * date (its folder copy, and the app's own copy for projects that point into the folder).
     *
     * @return how many files moved
     */
    public static int applyGather(Context context, Gather g) throws IOException {
        JoyFolder jf = JoyFolderHome.open(context);
        if (jf == null || g == null) return 0;
        State st = State.load(jf);
        int moved = 0;
        java.util.Set<String> touchedWorks = new java.util.HashSet<>();
        for (com.fadcam.joyfolder.ConsolidatePlan.Move m : g.plan.moves) {
            String toDir = Placement.parentOf(m.to);
            String toName = Placement.nameOf(m.to);
            String fromName = Placement.nameOf(m.from);
            jf.fs.mkdirs(toDir);
            // Rename first when the name changes, so the move can't collide in the target folder.
            String source = m.from;
            if (!fromName.equals(toName)) {
                if (!jf.fs.rename(m.from, toName)) throw new IOException("Couldn't rename " + fromName);
                source = Placement.join(Placement.parentOf(m.from), toName);
            }
            if (!Placement.parentOf(source).equals(toDir) && !jf.fs.move(source, toDir)) {
                throw new IOException("Couldn't move " + fromName + " into " + toDir);
            }
            com.fadcam.joyfolder.Versions.follow(jf, m.from, m.to);
            moved++;
            // Keep the bookkeeping pointing at where things are now.
            for (Map.Entry<String, State.Media> e : st.media.entrySet()) {
                if (e.getValue().path.equals(m.from)) e.setValue(new State.Media(m.to, e.getValue().fp));
            }
            for (Map.Entry<String, State.Project> e : st.projects.entrySet()) {
                if (e.getValue().path.equals(m.from)) e.setValue(new State.Project(m.to, null));
            }
            for (String w : g.usage.worksUsing(m.from)) touchedWorks.add(w);
            if (m.from.equals(g.workRel)) touchedWorks.add(g.workRel);
        }
        st.save(jf);
        jf.index.scan(jf.fs);
        jf.saveIndex();
        // Rewrite each affected project: the app copy (if it points into the folder) and the folder copy.
        for (String w : touchedWorks) {
            String id = g.idByWork.get(w);
            if (id == null) continue;
            healMovedFiles(context, id, new File(new File(projectsRoot(context), id), "project.json"));
            mirror(context, id);
        }
        return moved;
    }

    // ── Restore after a reinstall ────────────────────────────────────────

    /**
     * Bring back every project in the folder that the app doesn't have (after a reinstall, or on a
     * new phone). Each project's media is pointed at its file in the folder, found by fingerprint
     * if it was moved. Returns the number restored. Runs on the calling thread.
     */
    public static int restoreMissing(Context context, Progress progress) throws IOException {
        JoyFolder jf = JoyFolderHome.open(context);
        SafJoyFs saf = JoyFolderHome.fsOf(jf);
        if (jf == null || saf == null) return 0;
        jf.index.scan(jf.fs);
        State st = State.load(jf);
        int restored = 0;
        // Two files can hold one project (a copy made in a file manager, or by a restore before 12-22): the one that
        // comes back is the one the app kept, else the latest, never just the first by name.
        List<FolderIndex.Item> inOrder = new ArrayList<>(jf.index.items());
        final java.util.Set<String> kept = new java.util.HashSet<>();
        for (State.Project p : st.projects.values()) if (p != null && p.path != null) kept.add(p.path);
        inOrder.sort((a, b) -> {
            boolean ka = kept.contains(a.path), kb = kept.contains(b.path);
            return ka != kb ? (ka ? -1 : 1) : Long.compare(b.modified, a.modified);
        });
        for (FolderIndex.Item it : inOrder) {
            if (FileKind.of(Placement.nameOf(it.path)) != FileKind.PROJECT) continue;
            JsonObject root;
            try {
                root = JsonParser.parseString(new String(jf.readAll(it.path), StandardCharsets.UTF_8)).getAsJsonObject();
            } catch (Exception e) {
                Log.w(TAG, "Not a readable project: " + it.path, e);
                continue;
            }
            if (!root.has("id")) continue;
            String id = root.get("id").getAsString();
            File dir = new File(projectsRoot(context), id);
            if (hasSave(dir)) {
                if (st.projectPath(id) == null) st.projects.put(id, new State.Project(it.path, null));
                continue;
            }
            if (progress != null) progress.onStep(Placement.nameOf(it.path));
            final Map<String, String> fps = new HashMap<>();
            if (root.has("joyFolder") && root.getAsJsonObject("joyFolder").has("files")) {
                for (Map.Entry<String, JsonElement> e : root.getAsJsonObject("joyFolder").getAsJsonObject("files").entrySet()) {
                    fps.put(e.getKey(), e.getValue().isJsonNull() ? null : e.getValue().getAsString());
                }
            }
            final Map<String, String> places = new HashMap<>();
            if (root.has("joyFolder") && root.getAsJsonObject("joyFolder").has("locals")
                    && root.getAsJsonObject("joyFolder").get("locals").isJsonObject()) {
                for (Map.Entry<String, JsonElement> e : root.getAsJsonObject("joyFolder").getAsJsonObject("locals").entrySet()) {
                    if (e.getValue().isJsonPrimitive()) places.put(e.getKey(), e.getValue().getAsString());
                }
            }
            // The project's folder exists before its files are looked at: some go back inside it.
            if (!dir.isDirectory() && !dir.mkdirs()) throw new IOException("Cannot create " + dir);
            rewrite(root, com.fadcam.joyfolder.ProjectRefs.once(value -> {
                if (!value.startsWith(JOY)) return value;
                String rel = value.substring(JOY.length());
                String now = jf.index.find(jf.fs, rel, fps.get(rel));
                // A file that lived inside the project goes back inside it (ProjectLocals).
                if (now != null && places.containsKey(rel)) {
                    String back = ProjectLocals.putBack(jf, now, dir, places.get(rel));
                    if (back != null) return back;
                }
                Uri doc = now == null ? null : saf.documentUri(now);
                return doc == null ? value : doc.toString();   // a missing file shows in the relink screen
            }));
            JsonObject sidecars = root.has("joyFolder") && root.get("joyFolder").isJsonObject()
                    && root.getAsJsonObject("joyFolder").has("sidecars")
                    && root.getAsJsonObject("joyFolder").get("sidecars").isJsonObject()
                    ? root.getAsJsonObject("joyFolder").getAsJsonObject("sidecars") : null;
            root.remove("joyFolder");
            if (!dir.isDirectory() && !dir.mkdirs()) throw new IOException("Cannot create " + dir);
            // Before project.json: a project with its file in place counts as restored, marks or not.
            ProjectSidecars.restore(dir, sidecars);
            File tmp = new File(dir, "project.json.tmp");
            try (FileOutputStream out = new FileOutputStream(tmp)) {
                out.write(GSON.toJson(root).getBytes(StandardCharsets.UTF_8));
                out.getFD().sync();
            }
            if (!tmp.renameTo(new File(dir, "project.json"))) throw new IOException("Cannot save " + id);
            st.projects.put(id, new State.Project(it.path, null));
            restored++;
        }
        st.save(jf);
        // Characters and fonts the folder holds and the app does not come back too (audit F6).
        SuppliesFolderCopy.sync(context);
        return restored;
    }

    // ── Rule 3: moving things never breaks anything ─────────────────────

    /**
     * Before a project loads: any of its files the user moved or renamed inside the Joy Creator
     * folder (with a file manager, or by gathering a project into its own folder) is found again
     * by its contents, and the project is pointed at where it is now. Projects that use nothing
     * inside the folder return straight away.
     *
     * @return true when the project file was updated
     */
    public static boolean healMovedFiles(Context context, String projectId, File projectJson) {
        Context app = context.getApplicationContext();
        if (!JoyFolderHome.isChosen(app) || !projectJson.isFile()) return false;
        healMovedOriginals(app, projectJson);
        try {
            String text = readText(projectJson);
            Uri tree = JoyFolderHome.treeUri(app);
            String treeId = tree == null ? null : android.provider.DocumentsContract.getTreeDocumentId(tree);
            // Links into a folder used before this one (renamed and picked again, or another chosen).
            final List<String> before = new ArrayList<>();
            for (String b : JoyFolderHome.foldersBefore(app)) {
                String id = treeIdOf(b);
                if (id != null && text.contains(Uri.encode(id))) before.add(id);
            }
            // Fast path: a project pointing at nothing inside the folder needs no folder access at all.
            if (treeId == null || (before.isEmpty() && !text.contains(Uri.encode(treeId)))) return false;
            JoyFolder jf = JoyFolderHome.open(app);
            SafJoyFs saf = JoyFolderHome.fsOf(jf);
            if (jf == null || saf == null) return false;
            // Only read once a file is really missing: a project the folder has no note of is looked for by opening every
            // project file in the folder, 2.7 s of a 5 s opening on the Note 9 with nothing wrong (12-23).
            final Map<String, String> found = new HashMap<>();
            final boolean[] asked = {false};
            final java.util.function.Function<String, String> fps = path -> {
                if (!asked[0]) {
                    asked[0] = true;
                    found.putAll(knownFingerprints(jf, projectId));
                }
                return found.get(path);
            };
            final boolean[] scanned = {false};
            final boolean[] changed = {false};
            JsonObject root = JsonParser.parseString(text).getAsJsonObject();
            rewrite(root, com.fadcam.joyfolder.ProjectRefs.once(value -> {
                Uri u = parse(value);
                String rel = saf.relOf(u);
                if (rel == null && !before.isEmpty() && (rel = relInFolderBefore(u, before)) != null) {
                    if (sizeOf(app, value) >= 0) return value;   // the old folder is still there: the link is good
                    String fp = fps.apply(rel);
                    if (jf.fs.stat(rel) != null && (fp == null || fp.equals(com.fadcam.joyfolder.Fingerprint.of(jf.fs, rel)))) {
                        changed[0] = true;
                        return saf.documentUri(rel).toString();
                    }
                } else if (rel == null || rel.isEmpty() || jf.fs.stat(rel) != null) return value;
                String fp = fps.apply(rel);
                if (fp == null) return value;
                if (!scanned[0]) {
                    jf.index.scan(jf.fs);
                    scanned[0] = true;
                }
                String now = jf.index.find(jf.fs, null, fp);
                Uri doc = now == null ? null : saf.documentUri(now);
                if (doc == null) return value;   // truly gone: the relink screen takes it from here
                changed[0] = true;
                return doc.toString();
            }));
            if (!changed[0]) return false;
            File tmp = new File(projectJson.getParentFile(), projectJson.getName() + ".heal.tmp");
            try (FileOutputStream out = new FileOutputStream(tmp)) {
                out.write(GSON.toJson(root).getBytes(StandardCharsets.UTF_8));
                out.getFD().sync();
            }
            if (!tmp.renameTo(projectJson)) {
                tmp.delete();
                return false;
            }
            Log.i(TAG, "Found moved files again for " + projectId);
            return true;
        } catch (Exception e) {
            Log.w(TAG, "Could not check " + projectId + " for moved files", e);
            return false;
        }
    }

    private static String treeIdOf(String tree) {
        try {
            return android.provider.DocumentsContract.getTreeDocumentId(Uri.parse(tree));
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    private static String relInFolderBefore(Uri u, List<String> before) {
        if (u == null || !"content".equals(u.getScheme())) return null;
        String doc;
        try {
            doc = android.provider.DocumentsContract.getDocumentId(u);
        } catch (IllegalArgumentException e) {
            return null;
        }
        for (String b : before) {
            String rel = com.fadcam.joyfolder.StorageIds.relUnder(doc, b);
            if (rel != null) return rel;
        }
        return null;
    }

    /**
     * The folder was renamed and picked again, or another was chosen: every project's links into the old one are pointed at the
     * same files in this one, BEFORE anything is copied into it. They were left dead, and then written over the folder's own
     * good copies of the projects (edge hunt 12-22). Folder thread.
     */
    public static void followFolder(Context context) {
        Context app = context.getApplicationContext();
        java.util.Set<String> before = JoyFolderHome.foldersBefore(app);
        File[] dirs = projectsRoot(app).listFiles();
        if (before.isEmpty()) return;
        java.util.Set<String> linked = new java.util.HashSet<>();
        if (dirs != null) for (File d : dirs) {
            File json = new File(d, "project.json");
            if (!json.isFile()) continue;
            if (healMovedFiles(app, d.getName(), json)) Log.i(TAG, d.getName() + " follows the folder");
            try {
                String text = readText(json);
                for (String b : before) {
                    String id = treeIdOf(b);
                    if (id != null && text.contains(Uri.encode(id))) linked.add(b);
                }
            } catch (Exception unreadable) {
                linked.addAll(before);   // can't tell: keep the permission
            }
        }
        for (String b : before) if (!linked.contains(b)) JoyFolderHome.letGo(app, b);
    }

    /** Folder path → fingerprint for every folder file this project is known to use. */
    private static Map<String, String> knownFingerprints(JoyFolder jf, String projectId) {
        Map<String, String> fps = new HashMap<>();
        State st = State.load(jf);
        for (State.Media m : st.media.values()) if (m.fp != null) fps.put(m.path, m.fp);
        try {
            String rel = st.projectPath(projectId);
            if (rel == null || jf.fs.stat(rel) == null) rel = findById(jf, projectId);
            if (rel != null) {
                JsonObject copy = JsonParser.parseString(new String(jf.readAll(rel), StandardCharsets.UTF_8)).getAsJsonObject();
                if (copy.has("joyFolder") && copy.getAsJsonObject("joyFolder").has("files")) {
                    for (Map.Entry<String, JsonElement> e : copy.getAsJsonObject("joyFolder").getAsJsonObject("files").entrySet()) {
                        if (!e.getValue().isJsonNull()) fps.put(e.getKey(), e.getValue().getAsString());
                    }
                }
            }
        } catch (Exception ignored) {
        }
        return fps;
    }

    // ── Consent: how much would be copied ────────────────────────────────

    /** Bytes of media that only lives inside the app and isn't in the folder yet. */
    public static long bytesAtRisk(Context context) {
        long total = 0;
        java.util.Set<String> seen = new java.util.HashSet<>();
        File[] dirs = projectsRoot(context).listFiles();
        if (dirs == null) return 0;
        for (File d : dirs) {
            File json = new File(d, "project.json");
            if (!json.isFile()) continue;
            try {
                JsonObject root = JsonParser.parseString(readText(json)).getAsJsonObject();
                final File projectDir = d;
                final long[] sum = {0};
                rewrite(root, value -> {
                    Source s = atRisk(context, projectDir, value, parse(value));
                    if (s != null && s.file != null && seen.add(s.file.getAbsolutePath())) sum[0] += s.size;
                    return value;
                });
                total += sum[0];
            } catch (Exception ignored) {
            }
        }
        return total;
    }

    // ── Files outside the folder ─────────────────────────────────────────
    //
    // The owner, 2026-10-14: really large files are linked where they are rather than copied, with a
    // warning and a Copy button; a project can be gathered into the folder at any time; and there's an
    // easy way to see which projects still use files from outside it (the yellow dot).

    private static final String OUTSIDE_PREFS = "joy_outside";

    /** How much of a project lives outside the Joy Creator folder (and outside the app). */
    public static final class Outside {
        public final int count;
        public final long bytes;

        Outside(int count, long bytes) {
            this.count = count;
            this.bytes = bytes;
        }
    }

    /**
     * A link to a file that is neither in the Joy Creator folder nor inside the app: the gallery, Downloads, another
     * app's folder. Removing it there breaks the project, and a new phone won't have it. Main thread is fine.
     */
    public static boolean isOutside(Context context, String ref) {
        if (ref == null || ref.startsWith(JOY) || ref.startsWith("project://")) return false;
        Uri uri = parse(ref);
        if (uri == null) return false;
        if ("content".equals(uri.getScheme())) {
            String auth = uri.getAuthority();
            if (auth == null || auth.startsWith(context.getPackageName())) return false;
            // A folder link (the asset browser's pinned folder, its history) is not a file.
            String p = uri.getPath();
            if (p != null && p.startsWith("/tree/") && !p.contains("/document/")) return false;
            return !inJoyFolder(context, usageKey(ref));
        }
        String path = ref.startsWith("file://") ? uri.getPath() : ref.startsWith("/") ? ref : null;
        if (path == null) return false;
        File f = new File(path);
        return !insideApp(context, f) && !inJoyFolder(context, path) && f.isFile();
    }

    private static boolean inJoyFolder(Context context, String key) {
        Uri tree = JoyFolderHome.treeUri(context);
        if (tree == null || key == null) return false;
        String root = usageKey(tree.toString());
        return key.equals(root) || key.startsWith(root + "/");
    }

    /** The last count for a project's outside files, from its last save; null when there are none. */
    public static Outside outside(Context context, String projectId) {
        String v = context.getSharedPreferences(OUTSIDE_PREFS, Context.MODE_PRIVATE).getString(projectId, null);
        if (v == null) return null;
        try {
            int bar = v.indexOf('|');
            int n = Integer.parseInt(v.substring(0, bar));
            return n > 0 ? new Outside(n, Long.parseLong(v.substring(bar + 1))) : null;
        } catch (RuntimeException e) {
            return null;
        }
    }

    private static void rememberOutside(Context context, String projectId, java.util.Collection<String> refs) {
        long bytes = 0;
        for (String r : refs) bytes += Math.max(0, sizeOf(context, r));
        android.content.SharedPreferences.Editor ed =
                context.getSharedPreferences(OUTSIDE_PREFS, Context.MODE_PRIVATE).edit();
        if (refs.isEmpty()) ed.remove(projectId);
        else ed.putString(projectId, refs.size() + "|" + bytes);
        ed.apply();
    }

    /** A file's size in bytes, or -1 when it can't be told. */
    public static long sizeOf(Context context, String ref) {
        Uri uri = parse(ref);
        if (uri == null) return -1;
        if ("content".equals(uri.getScheme())) {
            try (android.content.res.AssetFileDescriptor fd = context.getContentResolver().openAssetFileDescriptor(uri, "r")) {
                return fd == null ? -1 : fd.getLength();
            } catch (Exception e) {
                return -1;
            }
        }
        String path = ref.startsWith("file://") ? uri.getPath() : ref;
        return path == null ? -1 : new File(path).length();
    }

    /** The outside files a saved project links to, read fresh from its file. Not the main thread. */
    public static java.util.List<String> outsideFiles(Context context, String projectId) {
        java.util.Set<String> out = new java.util.LinkedHashSet<>();
        File json = new File(new File(projectsRoot(context), projectId), "project.json");
        try {
            rewrite(JsonParser.parseString(readText(json)), value -> {
                if (isOutside(context, value)) out.add(value);
                return value;
            });
        } catch (Exception ignored) {
        }
        return new ArrayList<>(out);
    }

    /**
     * Copy one outside file into the folder, beside the project (the owner's rule for things that belong to a
     * work), named as it was. The same file brought in twice is one copy. Returns its link in the folder.
     * Folder I/O: call on {@link JoyFolderHome#io()}.
     */
    public static Uri bringIn(Context context, String projectId, String ref) throws IOException {
        JoyFolder jf = JoyFolderHome.open(context);
        SafJoyFs saf = JoyFolderHome.fsOf(jf);
        if (jf == null || saf == null) throw new IOException("your Joy Creator folder can't be reached");
        Uri uri = parse(ref);
        if (uri == null) throw new IOException("not a file link");
        String workRel = null;
        try {
            workRel = folderPathOf(context, projectId);
        } catch (Exception ignored) {
        }
        String name;
        InputStream in;
        if ("content".equals(uri.getScheme())) {
            name = displayName(context, uri);
            in = context.getContentResolver().openInputStream(uri);
        } else {
            File f = new File(ref.startsWith("file://") ? uri.getPath() : ref);
            name = f.getName();
            in = new FileInputStream(f);
        }
        if (in == null) throw new IOException("can't read " + name);
        String rel;
        try (InputStream src = in) {
            String dir = jf.prepareDir(Placement.What.IMPORT, workRel, null, null);
            rel = jf.addFile(dir, name, src, "import");
        }
        // A source that stops answering part-way just ends its stream: the copy is short and nothing
        // threw. A short copy is not a copy. Without this the project was pointed at it and, on a
        // MOVE, the whole original was then deleted (work-loss audit 2026-11-10).
        long want = sizeOf(context, ref);
        FolderIndex.Item made = jf.index.get(rel);
        if (want > 0 && made != null && made.size != want) {
            jf.fs.delete(rel);
            jf.index.remove(rel);
            throw new IOException("the copy of " + name + " came out incomplete, so the original was left as it is");
        }
        // Already there under another name? Keep the first copy.
        FolderIndex.Item it = jf.index.get(rel);
        if (it != null && it.fingerprint != null) {
            for (FolderIndex.Item other : jf.index.items()) {
                if (!other.path.equals(rel) && it.fingerprint.equals(other.fingerprint) && jf.fs.stat(other.path) != null) {
                    // The fingerprint is the size plus three samples: enough to FIND a file again, not to
                    // call two files the same one. A MOVE deletes the original next, so "already there"
                    // has to be true byte for byte, or the copy just made stays (work-loss audit 2026-11-10).
                    if (!sameBytes(jf, rel, other.path)) continue;
                    jf.fs.delete(rel);
                    jf.index.remove(rel);
                    rel = other.path;
                    noteAlreadyThere(saf.documentUri(rel).toString());   // may be the original itself: MoveRule
                    break;
                }
            }
        }
        jf.saveIndex();
        return saf.documentUri(rel);
    }

    /** Folder files used as "the copy" of an outside file though they were there before it, since the app started. */
    private static final java.util.Set<String> ALREADY_THERE = java.util.Collections.synchronizedSet(new java.util.HashSet<>());

    static void noteAlreadyThere(String copyLink) {
        ALREADY_THERE.add(copyLink);
    }

    static boolean wasAlreadyThere(String copyLink) {
        return ALREADY_THERE.contains(copyLink);
    }

    /** True when two folder files hold exactly the same bytes. Reads both to the end. */
    static boolean sameBytes(JoyFolder jf, String a, String b) {
        try (InputStream x = jf.fs.open(a)) {
            return sameBytes(jf, x, b);
        } catch (IOException e) {
            return false;
        }
    }

    /** True when {@code source} holds exactly the bytes of the folder file {@code b}. Does not close {@code source}. */
    static boolean sameBytes(JoyFolder jf, InputStream source, String b) {
        try (InputStream x = new java.io.BufferedInputStream(source, 256 * 1024);
             InputStream y = new java.io.BufferedInputStream(jf.fs.open(b), 256 * 1024)) {
            byte[] p = new byte[64 * 1024];
            byte[] q = new byte[64 * 1024];
            while (true) {
                int n = readFully(x, p);
                int m = readFully(y, q);
                if (n != m) return false;
                if (n <= 0) return true;
                for (int i = 0; i < n; i++) if (p[i] != q[i]) return false;
            }
        } catch (IOException e) {
            return false;   // can't tell: treat as different, which only ever keeps a file
        }
    }

    private static int readFully(InputStream in, byte[] buf) throws IOException {
        int off = 0;
        while (off < buf.length) {
            int n = in.read(buf, off, buf.length - off);
            if (n < 0) break;
            off += n;
        }
        return off;
    }

    /**
     * Gather a closed project's outside files into the folder: each is copied in and the project's links are
     * pointed at the copies. The editor does the same for an open project in memory. Returns how many.
     * Folder I/O: call on {@link JoyFolderHome#io()}.
     */
    public static int bringInAll(Context context, String projectId, Progress progress) throws IOException {
        return bringInSome(context, projectId, outsideFiles(context, projectId), progress).size();
    }

    /**
     * Copy these outside files of a closed project into the folder and point the project at the copies.
     * Returns original link to its copy's link, for the files that made it. Folder I/O.
     */
    public static Map<String, String> bringInSome(Context context, String projectId,
                                                  java.util.Collection<String> refs, Progress progress) throws IOException {
        Map<String, String> copied = new HashMap<>();
        for (String ref : refs) {
            if (progress != null) progress.onStep(nameOf(context, ref));
            copied.put(ref, bringIn(context, projectId, ref).toString());
        }
        if (copied.isEmpty()) return copied;
        rewriteProject(context, projectId, copied);
        return copied;
    }

    // ── Moved originals ──────────────────────────────────────────────────
    //
    // A MOVE removes the original. Undo history keeps whole copies of the project from before the
    // move, so undoing past it would bring back a link to a file that is gone. Every move is
    // written down here (the original, by its usageKey, to its copy's link), and links to a moved
    // original are pointed at the copy whenever a project loads and after every undo or redo.

    private static final String MOVED_PREFS = "joy_moved";
    private static boolean movedKeysPlain;
    /**
     * The notes' own lock. {@link #mirror} holds the class's for the whole folder copy, and every Undo asks here from the
     * main thread: pressing Undo while a save was being copied froze the screen for up to two seconds (Note 9, 12-22).
     */
    private static final Object MOVED_LOCK = new Object();

    /**
     * The written-down moves. The first use in a run brings over notes an earlier build keyed by /storage/home/… (a folder
     * picked through Android's Documents shortcut, 12-22), or undoing past such a move would bring back a dead link.
     */
    private static android.content.SharedPreferences movedPrefs(Context context) {
        synchronized (MOVED_LOCK) {
            android.content.SharedPreferences p = context.getSharedPreferences(MOVED_PREFS, Context.MODE_PRIVATE);
            if (!movedKeysPlain) {
                Map<String, String> moved = new HashMap<>();
                for (Map.Entry<String, ?> e : p.getAll().entrySet()) {
                    if (e.getValue() instanceof String) moved.put(e.getKey(), (String) e.getValue());
                }
                if (com.fadcam.joyfolder.StorageIds.plainKeys(moved)) {
                    android.content.SharedPreferences.Editor ed = p.edit().clear();
                    for (Map.Entry<String, String> e : moved.entrySet()) ed.putString(e.getKey(), e.getValue());
                    if (!ed.commit()) return p;      // the disk refused: try again next time, the old notes are still there
                }
                movedKeysPlain = true;
            }
            return p;
        }
    }

    /** Write down that these originals now live at these copies. */
    public static void rememberMoved(Context context, Map<String, String> moved) {
        android.content.SharedPreferences.Editor ed = movedPrefs(context).edit();
        for (Map.Entry<String, String> e : moved.entrySet()) ed.putString(usageKey(e.getKey()), e.getValue());
        ed.apply();
    }

    /**
     * LIB-m3 (owner, 12-17): a folder file was renamed or moved in the Library. Every saved project that names it (a
     * link, a {@code joy:} path, a bare folder path) is pointed at its new place and its folder copy written again; the
     * remembered moves follow too, so an open editor and its undo history find it ({@link RenameLinks#follow}). Folder
     * thread. Undo is the same call the other way round.
     *
     * @param oldRef the file's link before the rename ({@link FileRenamed#linkOf}), null when it had none
     * @return how many projects changed
     */
    public static int followRename(Context context, String fromRel, String toRel, String oldRef, String newRef) {
        Context app = context.getApplicationContext();
        int n = 0;
        File[] dirs = projectsRoot(app).listFiles();
        if (dirs != null) {
            for (File d : dirs) {
                File json = new File(d, "project.json");
                if (!json.isFile()) continue;
                try {
                    String out = RenameLinks.rewrite(readText(json), fromRel, toRel, oldRef, newRef, StudioMirror::usageKey);
                    if (out == null) continue;
                    writeProjectJson(json, JsonParser.parseString(out));
                    mirror(app, d.getName());
                    n++;
                } catch (Exception e) {
                    Log.w(TAG, "Could not point " + d.getName() + " at the renamed file", e);
                }
            }
        }
        if (oldRef != null && newRef != null) {
            android.content.SharedPreferences p = movedPrefs(app);
            Map<String, String> moved = new HashMap<>();
            for (Map.Entry<String, ?> e : p.getAll().entrySet()) {
                if (e.getValue() instanceof String) moved.put(e.getKey(), (String) e.getValue());
            }
            RenameLinks.follow(moved, oldRef, newRef, StudioMirror::usageKey);
            android.content.SharedPreferences.Editor ed = p.edit().clear();
            for (Map.Entry<String, String> e : moved.entrySet()) ed.putString(e.getKey(), e.getValue());
            ed.commit();
        }
        Log.i(TAG, "Renamed " + fromRel + " -> " + toRel + ": " + n + " project(s) follow");
        return n;
    }

    /** Where a moved original's copy is now, or null when this link was never moved. */
    public static String movedTo(Context context, String ref) {
        return movedPrefs(context).getString(usageKey(ref), null);
    }

    /** True when anything has ever been moved (most people: never), so the checks cost nothing otherwise. */
    public static boolean anyMoved(Context context) {
        return !movedPrefs(context).getAll().isEmpty();
    }

    /** Point a saved project's links to moved originals at their copies. Before a load. */
    private static boolean healMovedOriginals(Context app, File projectJson) {
        if (!anyMoved(app)) return false;
        try {
            JsonElement root = JsonParser.parseString(readText(projectJson));
            final boolean[] hit = {false};
            rewrite(root, value -> {
                String to = movedTo(app, value);
                if (to == null || to.equals(value)) return value;
                hit[0] = true;
                return to;
            });
            if (!hit[0]) return false;
            writeProjectJson(projectJson, root);
            return true;
        } catch (Exception e) {
            Log.w(TAG, "Could not re-point moved originals in " + projectJson, e);
            return false;
        }
    }

    /** A file's name as a person would know it ("IMG_2041.jpg"), from any kind of link. */
    public static String nameOf(Context context, String ref) {
        Uri uri = parse(ref);
        if (uri == null) return ref;
        if ("content".equals(uri.getScheme())) return displayName(context, uri);
        String path = ref.startsWith("file://") ? uri.getPath() : ref;
        return path == null ? ref : new File(path).getName();
    }

    /**
     * After a MOVE: every other saved project that linked to one of these originals now links to its copy, so
     * removing the original breaks nothing. Matched by the file, not the spelling of the link. Folder I/O.
     *
     * @param moved original link to the copy's link
     * @return how many projects were re-pointed
     */
    public static int repointOthers(Context context, Map<String, String> moved, String exceptProjectId) {
        Map<String, String> byKey = new HashMap<>();
        for (Map.Entry<String, String> e : moved.entrySet()) byKey.put(usageKey(e.getKey()), e.getValue());
        File[] dirs = projectsRoot(context).listFiles();
        if (dirs == null) return 0;
        int n = 0;
        for (File d : dirs) {
            if (d.getName().equals(exceptProjectId)) continue;
            File json = new File(d, "project.json");
            if (!json.isFile()) continue;
            try {
                final boolean[] hit = {false};
                JsonElement root = JsonParser.parseString(readText(json));
                rewrite(root, value -> {
                    String to = byKey.get(usageKey(value));
                    if (to == null) return value;
                    hit[0] = true;
                    return to;
                });
                if (!hit[0]) continue;
                writeProjectJson(json, root);
                mirror(context, d.getName());
                n++;
            } catch (Exception e) {
                Log.w(TAG, "Could not re-point " + d.getName(), e);
            }
        }
        return n;
    }

    private static void rewriteProject(Context context, String projectId, Map<String, String> copied) throws IOException {
        File json = new File(new File(projectsRoot(context), projectId), "project.json");
        JsonElement root = JsonParser.parseString(readText(json));
        rewrite(root, value -> copied.containsKey(value) ? copied.get(value) : value);
        writeProjectJson(json, root);
        mirror(context, projectId);
    }

    private static void writeProjectJson(File json, JsonElement root) throws IOException {
        File tmp = new File(json.getPath() + ".joytmp");
        try (FileOutputStream out = new FileOutputStream(tmp)) {
            out.write(GSON.toJson(root).getBytes(StandardCharsets.UTF_8));
            out.getFD().sync();
        }
        if (!tmp.renameTo(json)) throw new IOException("couldn't update the project file");
    }

    // ── "Not used in any project" ────────────────────────────────────────

    /** Every quoted link or path in a text that is no longer whole JSON. */
    static java.util.List<String> linksIn(String text) {
        java.util.List<String> out = new ArrayList<>();
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("\"((?:content:|file:|/)[^\"]*)").matcher(text);
        while (m.find()) out.add(m.group(1).replace("\\u003d", "=").replace("\\u0026", "&").replace("\\u0027", "'").replace("\\/", "/"));
        return out;
    }

    /**
     * Every file any Studio project points at, as {@link #usageKey} keys, for the asset browser's
     * "not used in any project" filter. Reads each project's saved file; call off the main thread.
     */
    public static java.util.Set<String> usedByAnyProject(Context context) {
        java.util.Set<String> used = new java.util.HashSet<>();
        File[] dirs = projectsRoot(context).listFiles();
        if (dirs == null) return used;
        for (File d : dirs) {
            File json = new File(d, "project.json");
            if (!json.isFile()) continue;
            try {
                rewrite(JsonParser.parseString(readText(json)), value -> {
                    used.add(usageKey(value));
                    return value;
                });
            } catch (Exception unreadable) {
                // A project file that can't be read still says what it uses: a file it may need is never offered as unused.
                try {
                    for (String link : linksIn(readText(json))) used.add(usageKey(link));
                } catch (Exception ignored) {
                }
            }
        }
        // The folder's own copies count too: media copied in so a project survives an uninstall is
        // linked only from the project's folder copy (the app keeps working from its own copy).
        try {
            JoyFolder jf = JoyFolderHome.open(context);
            SafJoyFs saf = JoyFolderHome.fsOf(jf);
            if (jf != null && saf != null) {
                // a walk of the whole folder under a minute old (the Lobby's sync, the Library) is used as it is
                if (!jf.index.scannedWithin(60_000L)) jf.index.scan(jf.fs);
                for (FolderIndex.Item it : jf.index.items()) {
                    if (FileKind.of(Placement.nameOf(it.path)) != FileKind.PROJECT) continue;
                    for (String f : filesOfCopy(jf, it.path, false)) used.add(usageKey(saf.documentUri(f).toString()));
                }
            }
        } catch (Exception ignored) {
        }
        return used;
    }

    /**
     * Where each link sits in the Joy Creator folder ("Clips/x.mp4"), or null for links outside
     * it. Folder I/O: call on {@link JoyFolderHome#io()}.
     */
    public static java.util.List<String> folderPathsOf(Context context, java.util.List<Uri> uris) {
        java.util.List<String> out = new ArrayList<>();
        SafJoyFs saf = JoyFolderHome.fsOf(JoyFolderHome.open(context));
        for (Uri u : uris) out.add(saf == null ? null : saf.relOf(u));
        return out;
    }

    /**
     * Move folder files to the one Trash (restorable from "Recently deleted").
     * Folder I/O: call on {@link JoyFolderHome#io()}.
     *
     * @return how many went
     */
    public static int trashFiles(Context context, java.util.List<String> rels) throws IOException {
        JoyFolder jf = JoyFolderHome.open(context);
        if (jf == null) return 0;
        int n = 0;
        long now = System.currentTimeMillis();
        for (String rel : rels) {
            if (rel == null || jf.fs.stat(rel) == null) continue;
            jf.trash(rel, now);
            n++;
        }
        try {
            jf.saveIndex();
        } catch (IOException noRoom) {
            // LIB-MESS (12-23): the files are in the Trash by now. On a full phone this list can't be written, and that was
            // told as "nothing was changed"; it is read again from the folder itself.
            FLog.w(TAG, "the folder's list was not saved after a move to Trash", noRoom);
        }
        return n;
    }

    /**
     * One spelling for one file, whichever way a project linked it: a folder-picker link
     * ({@code content://…/document/primary%3AJoy%20Creator%2Fx.mp4}), a {@code file://} link or a
     * plain path all become {@code /storage/emulated/0/Joy Creator/x.mp4}. Other links stay as they are.
     */
    public static String usageKey(String ref) {
        if (ref.startsWith("content://")) {
            Uri uri = parse(ref);
            if (uri != null && "com.android.externalstorage.documents".equals(uri.getAuthority())) {
                try {
                    String docId;
                    try {
                        docId = android.provider.DocumentsContract.getDocumentId(uri);
                    } catch (IllegalArgumentException folderOnly) {
                        docId = android.provider.DocumentsContract.getTreeDocumentId(uri);
                    }
                    docId = com.fadcam.joyfolder.StorageIds.plain(docId);
                    int c = docId.indexOf(':');
                    if (c > 0) {
                        String volume = docId.substring(0, c);
                        return ("primary".equalsIgnoreCase(volume) ? "/storage/emulated/0" : "/storage/" + volume)
                                + "/" + docId.substring(c + 1);
                    }
                } catch (RuntimeException ignored) {
                }
            }
            return ref;
        }
        if (ref.startsWith("file://")) {
            Uri uri = parse(ref);
            return uri != null && uri.getPath() != null ? uri.getPath() : ref;
        }
        return ref;
    }

    // ── helpers ──────────────────────────────────────────────────────────

    /** Visit every string in the JSON that looks like a file reference, replacing it in place. */
    static void rewrite(JsonElement el, com.fadcam.joyfolder.ProjectRefs.Rewriter fn) throws IOException {
        com.fadcam.joyfolder.ProjectRefs.rewrite(el, fn);
    }

    static boolean looksLikeReference(String s) { return com.fadcam.joyfolder.ProjectRefs.looksLikeReference(s); }

    private static Uri parse(String s) {
        try {
            return Uri.parse(s);
        } catch (RuntimeException e) {
            return null;
        }
    }

    private static String displayName(Context c, Uri uri) {
        try (Cursor cur = c.getContentResolver().query(uri, new String[]{OpenableColumns.DISPLAY_NAME}, null, null, null)) {
            if (cur != null && cur.moveToFirst() && !cur.isNull(0)) return cur.getString(0);
        } catch (RuntimeException ignored) {
        }
        String last = uri.getLastPathSegment();
        return last == null ? "file" : last;
    }

    static File projectsRoot(Context c) {
        return new File(c.getFilesDir(), "faditor/projects");
    }

    private static String canonical(File f) {
        try {
            return f.getCanonicalPath();
        } catch (IOException e) {
            return f.getAbsolutePath();
        }
    }

    private static String readText(File f) throws IOException {
        try (InputStream in = new FileInputStream(f)) {
            java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
            byte[] buf = new byte[64 * 1024];
            int n;
            while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
            return new String(out.toByteArray(), StandardCharsets.UTF_8);
        }
    }

    private static String sha(byte[] b) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            byte[] d = md.digest(b);
            StringBuilder sb = new StringBuilder();
            for (int i = 0; i < 12; i++) sb.append(String.format("%02x", d[i] & 0xff));
            return sb.toString();
        } catch (Exception e) {
            return String.valueOf(java.util.Arrays.hashCode(b));
        }
    }

    // ── Bookkeeping in .joycreator/studio.json ───────────────────────────

    static final class State {
        static final class Project {
            final String path;
            final String hash;

            Project(String path, String hash) {
                this.path = path;
                this.hash = hash;
            }
        }

        static final class Media {
            final String path;
            final String fp;

            Media(String path, String fp) {
                this.path = path;
                this.fp = fp;
            }
        }

        final Map<String, Project> projects = new LinkedHashMap<>();
        final Map<String, Media> media = new LinkedHashMap<>();

        String projectPath(String id) {
            Project p = projects.get(id);
            return p == null ? null : p.path;
        }

        String mediaFingerprint(String rel) {
            for (Media m : media.values()) if (m.path.equals(rel)) return m.fp;
            return null;
        }

        static State load(JoyFolder jf) {
            State st = new State();
            try {
                if (jf.fs.stat(STATE) == null) return st;
                JsonObject o = JsonParser.parseString(new String(jf.readAll(STATE), StandardCharsets.UTF_8)).getAsJsonObject();
                if (o.has("projects")) {
                    for (Map.Entry<String, JsonElement> e : o.getAsJsonObject("projects").entrySet()) {
                        JsonObject p = e.getValue().getAsJsonObject();
                        st.projects.put(e.getKey(), new Project(p.get("path").getAsString(),
                                p.has("hash") ? p.get("hash").getAsString() : null));
                    }
                }
                if (o.has("media")) {
                    for (Map.Entry<String, JsonElement> e : o.getAsJsonObject("media").entrySet()) {
                        JsonObject m = e.getValue().getAsJsonObject();
                        st.media.put(e.getKey(), new Media(m.get("path").getAsString(),
                                m.has("fp") ? m.get("fp").getAsString() : null));
                    }
                }
            } catch (Exception e) {
                Log.w(TAG, "studio.json unreadable; starting fresh", e);
            }
            return st;
        }

        void save(JoyFolder jf) throws IOException {
            JsonObject o = new JsonObject();
            JsonObject ps = new JsonObject();
            for (Map.Entry<String, Project> e : projects.entrySet()) {
                JsonObject p = new JsonObject();
                p.addProperty("path", e.getValue().path);
                if (e.getValue().hash != null) p.addProperty("hash", e.getValue().hash);
                ps.add(e.getKey(), p);
            }
            o.add("projects", ps);
            JsonObject ms = new JsonObject();
            for (Map.Entry<String, Media> e : media.entrySet()) {
                JsonObject m = new JsonObject();
                m.addProperty("path", e.getValue().path);
                if (e.getValue().fp != null) m.addProperty("fp", e.getValue().fp);
                ms.add(e.getKey(), m);
            }
            o.add("media", ms);
            jf.writeAtomic(STATE, GSON.toJson(o).getBytes(StandardCharsets.UTF_8));
        }
    }
}
