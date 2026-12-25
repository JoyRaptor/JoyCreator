package com.fadcam.ui.player.edit;

import android.content.Context;
import android.os.StatFs;

import androidx.annotation.NonNull;
import androidx.annotation.WorkerThread;

import com.fadcam.FLog;
import com.fadcam.joyfolder.JoyFolder;
import com.fadcam.joyfolder.android.JoyFolderHome;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.Objects;

/**
 * Keeps the player toolkit's recipes ({@link EditStack}) and its render cache (PTK-r). The recipes live in the Joy
 * Creator folder's hidden folder ({@code .joycreator/Edits.json}, beside {@code studio.json}), so an uninstall
 * never loses an edit and the folder carries them to a new phone; with no folder they stay in the app. Renders live
 * in the app's cache ({@code cache/ptk-render}): any of them can be made again from the recipe.
 *
 * <p>The recipes are read, joined and written on the folder's one thread, whole, so an edit and a Library rename can never
 * wait for each other. Call these from a worker, never the main thread.</p>
 *
 * <p>The folder may be out of reach, chosen later, or fail to read once: its file is never written before it was read, and
 * what is in it is joined with what was edited meanwhile ({@link EditStack#takeNewer}).</p>
 */
public final class EditStackStore {

    private static final String TAG = "EditStackStore";
    public static final String FOLDER_FILE = JoyFolder.HIDDEN + "/Edits.json";
    /** Recent work only: the files least recently edited go past this many. */
    private static final int MAX_FILES = 500;

    public interface Change {
        void apply(@NonNull EditStack s);
    }

    private static volatile EditStack memo;
    /** The folder whose recipes are in {@link #memo}; null while none was read. */
    private static volatile String readFrom;
    /**
     * The files that play with edits, for the main thread; null before the first read. The class's lock is held while the
     * recipes wait for the folder's one thread, which may be copying a big recording: the Library asked under that lock for
     * every card and stood still until the copy was done (12-22).
     */
    private static volatile java.util.Set<String> editedNow;

    /** The class's lock held: what {@link #peekEdited} answers from now on. */
    private static void publish() {
        java.util.Set<String> now = new java.util.HashSet<>();
        for (String k : memo.sources()) if (memo.edited(k)) now.add(k);
        editedNow = now;
    }

    private static RenderCache cache;

    private EditStackStore() {}

    @WorkerThread
    @NonNull
    public static EditStack read(@NonNull Context c) {
        final Context app = c.getApplicationContext();
        EditStack now = memo;
        if (now != null && Objects.equals(readFrom, chosen(app))) return now;
        return onFolder(() -> {
            synchronized (EditStackStore.class) {
                meet(app, reach(app));
                return memo;
            }
        });
    }

    /** True once the recipes were read this run (so {@link #peekEdited} can answer at once). */
    public static boolean loaded() { return editedNow != null; }

    /** Main-thread safe: true when this file plays with edits, as far as is known now (false before loading). */
    public static boolean peekEdited(@NonNull String key) {
        java.util.Set<String> now = editedNow;
        return now != null && now.contains(key);
    }

    private static final java.util.List<Runnable> waiting = new java.util.ArrayList<>();

    /** Reads the recipes in the background once, then runs {@code then} on the main thread (Library badges). */
    public static void warm(@NonNull Context c, @NonNull Runnable then) {
        final Context app = c.getApplicationContext();
        if (loaded()) { then.run(); return; }
        synchronized (waiting) {   // never the class's lock here: the reader holds it for as long as the folder is busy
            waiting.add(then);
            if (waiting.size() > 1) return;
        }
        new Thread(() -> {
            read(app);
            java.util.List<Runnable> go;
            synchronized (waiting) { go = new java.util.ArrayList<>(waiting); waiting.clear(); }
            android.os.Handler main = new android.os.Handler(android.os.Looper.getMainLooper());
            for (Runnable r : go) main.post(r);
        }, "edits-read").start();
    }

    /** Changes the recipes and writes them back, in one step. */
    @WorkerThread
    public static void change(@NonNull Context c, @NonNull Change ch) {
        final Context app = c.getApplicationContext();
        onFolder(() -> {
            synchronized (EditStackStore.class) {
                JoyFolder jf = reach(app);
                meet(app, jf);
                ch.apply(memo);
                memo.trim(MAX_FILES);
                publish();
                store(app, jf);
                return null;
            }
        });
    }

    // ── a file renamed while an edit of it is being made ────────────────────

    private static final java.util.Map<String, String> followed = new java.util.HashMap<>();

    /** An edit begins: from here {@link #nowKey} knows where its file went. */
    static void startFollowing() { synchronized (followed) { followed.clear(); } }

    /** What this file is called now, if the Library renamed or moved it since the edit began. */
    @NonNull
    static String nowKey(@NonNull String key) {
        synchronized (followed) { return followed.getOrDefault(key, key); }
    }

    private static void follow(String from, String to) {
        synchronized (followed) {
            for (java.util.Map.Entry<String, String> e : followed.entrySet()) if (e.getValue().equals(from)) e.setValue(to);
            followed.put(from, to);
        }
    }

    /** The one render cache of the app. */
    @NonNull
    public static synchronized RenderCache cache(@NonNull Context c) {
        if (cache == null) cache = new RenderCache(new File(c.getApplicationContext().getCacheDir(), "ptk-render"));
        return cache;
    }

    /** The render cache's size limit now. */
    public static long budget(@NonNull Context c) { return RenderCache.budget(freeBytes(c)); }

    /** The phone bench's stand-in for the free space (to prove the export refusal); below -1 means off. */
    public static volatile long freeOverride = -2;

    /** Free bytes where renders and exports land (the phone's own storage); -1 when it cannot be read. */
    public static long freeBytes(@NonNull Context c) {
        if (freeOverride >= -1) return freeOverride;
        try {
            return new StatFs(c.getApplicationContext().getFilesDir().getPath()).getAvailableBytes();
        } catch (RuntimeException e) {
            return -1;
        }
    }

    /**
     * On the folder's own thread, right after a Library rename or move (LIB-m3's {@code FileRenamed.follow}): the
     * recipe and its render follow the file. Reads and writes the folder directly (a hop to the folder thread from
     * here would wait on itself).
     */
    public static void renamedOnFolder(@NonNull Context c, @NonNull JoyFolder jf, @NonNull String from, @NonNull String to) {
        if (from.equals(to)) return;
        Context app = c.getApplicationContext();
        follow(from, to);
        synchronized (EditStackStore.class) {
            try {
                meet(app, jf);
                cache(app).renamed(from, to);      // also when its first edit is only just made and not on the recipe yet
                if (!memo.sources().contains(from)) return;
                memo.renamed(from, to);
                publish();
                store(app, jf);
                FLog.i(TAG, "edits follow " + from + " -> " + to);
            } catch (RuntimeException e) {
                FLog.w(TAG, "edits did not follow the rename", e);
            }
        }
    }

    // ── where the file is ───────────────────────────────────────────────────

    private static File local(Context app) {
        return new File(new File(app.getFilesDir(), "ptk"), "edits.json");
    }

    /** The folder the person chose, reachable or not; null = none. */
    private static String chosen(Context app) {
        Object tree = JoyFolderHome.treeUri(app);
        return tree == null ? null : tree.toString();
    }

    /** On the folder's thread: the open folder, or null when it cannot be reached now. */
    private static JoyFolder reach(Context app) {
        try {
            return JoyFolderHome.isReachable(app) ? JoyFolderHome.open(app) : null;
        } catch (RuntimeException e) {
            FLog.w(TAG, "folder not reached", e);
            return null;
        }
    }

    private static <T> T onFolder(java.util.concurrent.Callable<T> work) {
        java.util.concurrent.Future<T> f = JoyFolderHome.io().submit(work);
        boolean stopped = false;
        try {
            while (true) {
                try {
                    return f.get();
                } catch (InterruptedException e) {
                    stopped = true;   // "Stop" on an edit: the recipes are still read and written whole
                } catch (java.util.concurrent.ExecutionException e) {
                    throw e.getCause() instanceof RuntimeException ? (RuntimeException) e.getCause() : new IllegalStateException(e.getCause());
                }
            }
        } finally {
            if (stopped) Thread.currentThread().interrupt();
        }
    }

    /** On the folder's thread, the class's lock held: {@link #memo} holds the app's own recipes and, once it can be read, the folder's. */
    private static void meet(Context app, JoyFolder jf) {
        String now = chosen(app);
        if (memo == null || readFrom != null && !readFrom.equals(now)) {   // another folder: the first one's are kept in it
            memo = EditStack.parse(own(app));
            readFrom = null;
        }
        if (jf != null && readFrom == null) {
            try {
                if (jf.fs.stat(FOLDER_FILE) != null)
                    memo.takeNewer(EditStack.parse(new String(jf.readAll(FOLDER_FILE), StandardCharsets.UTF_8)));
                readFrom = now;
            } catch (Exception e) {
                FLog.w(TAG, "folder recipes not read; not written either until they are", e);
            }
        }
        publish();
    }

    /** The recipes kept in the app: those made while the folder was out of reach. */
    private static String own(Context app) {
        File f = local(app);
        if (!f.isFile()) return null;
        try (InputStream in = new FileInputStream(f)) {
            byte[] b = new byte[(int) f.length()];
            int n = 0;
            while (n < b.length) { int r = in.read(b, n, b.length - n); if (r < 0) break; n += r; }
            return new String(b, 0, n, StandardCharsets.UTF_8);
        } catch (Exception e) {
            return null;
        }
    }

    /** On the folder's thread: into the folder once its own were read, else into the app. */
    private static void store(Context app, JoyFolder jf) {
        byte[] data = memo.toJson().getBytes(StandardCharsets.UTF_8);
        File f = local(app);
        if (jf != null && readFrom != null) {
            try {
                jf.writeAtomic(FOLDER_FILE, data);
                if (f.isFile() && !f.delete()) FLog.w(TAG, "the app's own copy stays: " + f);
                return;
            } catch (Exception e) {
                FLog.w(TAG, "folder recipes not written; kept in the app", e);
            }
        }
        try {
            File dir = f.getParentFile();
            if (dir != null && !dir.isDirectory()) dir.mkdirs();
            File tmp = new File(f.getPath() + ".tmp");
            try (OutputStream o = new FileOutputStream(tmp)) { o.write(data); }
            if (!tmp.renameTo(f)) { f.delete(); tmp.renameTo(f); }
        } catch (Exception e) {
            FLog.w(TAG, "recipes not written", e);
        }
    }
}
