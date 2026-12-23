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

/**
 * Keeps the player toolkit's recipes ({@link EditStack}) and its render cache (PTK-r). The recipes live in the Joy
 * Creator folder's hidden folder ({@code .joycreator/Edits.json}, beside {@code studio.json}), so an uninstall
 * never loses an edit and the folder carries them to a new phone; with no folder they stay in the app. Renders live
 * in the app's cache ({@code cache/ptk-render}): any of them can be made again from the recipe.
 *
 * <p>Folder reads and writes run on the folder's one thread; call these from a worker, never the main thread.</p>
 */
public final class EditStackStore {

    private static final String TAG = "EditStackStore";
    public static final String FOLDER_FILE = JoyFolder.HIDDEN + "/Edits.json";
    /** Recent work only: the files least recently edited go past this many. */
    private static final int MAX_FILES = 500;

    public interface Change {
        void apply(@NonNull EditStack s);
    }

    private static EditStack memo;
    private static RenderCache cache;

    private EditStackStore() {}

    @WorkerThread
    @NonNull
    public static synchronized EditStack read(@NonNull Context c) {
        if (memo == null) memo = EditStack.parse(load(c.getApplicationContext()));
        return memo;
    }

    /** True once the recipes were read this run (so {@link #peekEdited} can answer at once). */
    public static synchronized boolean loaded() { return memo != null; }

    /** Main-thread safe: true when this file plays with edits, as far as is known now (false before loading). */
    public static synchronized boolean peekEdited(@NonNull String key) { return memo != null && memo.edited(key); }

    private static final java.util.List<Runnable> waiting = new java.util.ArrayList<>();

    /** Reads the recipes in the background once, then runs {@code then} on the main thread (Library badges). */
    public static void warm(@NonNull Context c, @NonNull Runnable then) {
        final Context app = c.getApplicationContext();
        synchronized (EditStackStore.class) {
            if (memo != null) { then.run(); return; }
            waiting.add(then);
            if (waiting.size() > 1) return;
        }
        new Thread(() -> {
            read(app);
            java.util.List<Runnable> go;
            synchronized (EditStackStore.class) { go = new java.util.ArrayList<>(waiting); waiting.clear(); }
            android.os.Handler main = new android.os.Handler(android.os.Looper.getMainLooper());
            for (Runnable r : go) main.post(r);
        }, "edits-read").start();
    }

    /** Changes the recipes and writes them back, in one step. */
    @WorkerThread
    public static synchronized void change(@NonNull Context c, @NonNull Change ch) {
        EditStack s = read(c);
        ch.apply(s);
        s.trim(MAX_FILES);
        store(c.getApplicationContext(), s.toJson());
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
        synchronized (EditStackStore.class) {
            try {
                if (memo == null) {
                    memo = EditStack.parse(jf.fs.stat(FOLDER_FILE) == null ? null
                            : new String(jf.readAll(FOLDER_FILE), StandardCharsets.UTF_8));
                }
                if (!memo.sources().contains(from)) return;
                memo.renamed(from, to);
                jf.writeAtomic(FOLDER_FILE, memo.toJson().getBytes(StandardCharsets.UTF_8));
                cache(app).renamed(from, to);
                FLog.i(TAG, "edits follow " + from + " -> " + to);
            } catch (Exception e) {
                FLog.w(TAG, "edits did not follow the rename", e);
            }
        }
    }

    // ── where the file is ───────────────────────────────────────────────────

    private static File local(Context app) {
        return new File(new File(app.getFilesDir(), "ptk"), "edits.json");
    }

    private static String load(Context app) {
        try {
            if (JoyFolderHome.isReachable(app)) {
                String text = JoyFolderHome.io().submit(() -> {
                    JoyFolder jf = JoyFolderHome.open(app);
                    if (jf == null || jf.fs.stat(FOLDER_FILE) == null) return null;
                    return new String(jf.readAll(FOLDER_FILE), StandardCharsets.UTF_8);
                }).get();
                if (text != null) return text;
            }
        } catch (Exception e) {
            FLog.w(TAG, "folder recipes not read", e);
        }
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

    private static void store(Context app, String text) {
        byte[] data = text.getBytes(StandardCharsets.UTF_8);
        boolean inFolder = false;
        try {
            if (JoyFolderHome.isReachable(app)) {
                inFolder = JoyFolderHome.io().submit(() -> {
                    JoyFolder jf = JoyFolderHome.open(app);
                    if (jf == null) return false;
                    jf.writeAtomic(FOLDER_FILE, data);
                    return true;
                }).get();
            }
        } catch (Exception e) {
            FLog.w(TAG, "folder recipes not written; kept in the app", e);
        }
        File f = local(app);
        if (inFolder) { if (f.isFile()) f.delete(); return; }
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
