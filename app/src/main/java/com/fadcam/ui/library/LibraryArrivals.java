package com.fadcam.ui.library;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.fadcam.FLog;
import com.fadcam.joyfolder.JoyFolder;

/**
 * LIB-x2: every finished file that joins the Joy Creator folder (an export from the Studio, TextLab or anywhere
 * else that saves through {@link JoyFolder#addFile} / {@link JoyFolder#finishWrite}) goes onto the Library's
 * {@link LibraryShelf} the moment it is final, so an open Library paints it at once and the next one shows it on
 * its quick pass. The folder walk stays as the backstop. Installed once, by the application.
 */
public final class LibraryArrivals {

    private static final String TAG = "LibraryArrivals";
    /** Recent files placed, by their document address, for the export notice's "Show in Library". */
    private static final java.util.Map<String, String> KEY_BY_URI = java.util.Collections.synchronizedMap(
            new java.util.LinkedHashMap<String, String>(16, .75f, false) {
                @Override protected boolean removeEldestEntry(java.util.Map.Entry<String, String> e) { return size() > 32; }
            });

    private LibraryArrivals() { }

    /** Package-only broadcast: a file joined the folder in another of the app's processes (the export runs in ":export"). */
    static final String ACTION_PLACED = "com.fadcam.library.PLACED";

    /**
     * Phone checks only: set by the debug room door ("folder-news") so news from the export's process comes this many ms late, as
     * on a slow device, or never (-1). Never set by the app itself.
     */
    public static volatile int debugNewsMs = 0;

    /** What an export brought into the folder, until the folder's own list on the disk holds it. The app's private storage, never in a backup: it names this phone's folder. */
    private static java.io.File notes(@NonNull android.content.Context app) {
        return new java.io.File(app.getNoBackupFilesDir(), "folder-arrivals");
    }

    /**
     * LIB-indexrace (12-31): the app only. The list is written here for what a guest brought in: an export that wrote it itself met
     * the app's own save, one was told as failed and the list was lost. Folder thread. When it can't be written the note stays.
     */
    private static void takeIn(@NonNull android.content.Context app, @NonNull JoyFolder jf, @Nullable String came) {
        if (jf.isGuest()) return;
        try {
            java.util.List<String> in = com.fadcam.joyfolder.FolderArrivals.takeIn(notes(app), String.valueOf(jf.fs.place()), jf);
            if (came != null && !in.contains(came)) jf.saveIndex();   // it could not leave a note (a full phone)
            if (!in.isEmpty()) FLog.i(TAG, "on the folder's list now: " + in);
        } catch (java.io.IOException | RuntimeException e) {
            FLog.w(TAG, "not on the folder's list yet; tried again at the next start", e);
        }
    }

    /** At the start of the app: what an export brought in while the app was closed. */
    public static void onAppStart(@NonNull android.content.Context c) {
        final android.content.Context app = c.getApplicationContext();
        com.fadcam.joyfolder.android.JoyFolderHome.io().execute(() -> {
            if (!com.fadcam.joyfolder.FolderArrivals.any(notes(app))) return;
            JoyFolder jf = com.fadcam.joyfolder.android.JoyFolderHome.open(app);
            if (jf != null) takeIn(app, jf, null);
        });
    }

    public static void install(@NonNull android.content.Context c) {
        final android.content.Context app = c.getApplicationContext();
        final int me = android.os.Process.myPid();
        JoyFolder.setPlacedListener((folder, rel, size, modified, origin) -> {
            com.fadcam.joyfolder.FolderIndex.Item fi = folder.index.get(rel);
            shelve(folder, rel, origin);
            if (folder.isGuest()) {
                try {   // before the app is told: it may be closed, or close before it has written the list
                    com.fadcam.joyfolder.FolderArrivals.note(notes(app), String.valueOf(folder.fs.place()), folder, rel);
                } catch (java.io.IOException | RuntimeException e) {
                    FLog.w(TAG, "no note of " + rel, e);
                }
            }
            // The Library lives in the main process; an export finishes in ":export". Tell every process.
            try {
                app.sendBroadcast(new android.content.Intent(ACTION_PLACED).setPackage(app.getPackageName())
                        .putExtra("pid", me).putExtra("rel", rel).putExtra("size", size).putExtra("modified", modified)
                        .putExtra("fingerprint", fi == null ? null : fi.fingerprint).putExtra("origin", origin));
            } catch (RuntimeException e) {
                FLog.w(TAG, "could not tell the other processes about " + rel, e);
            }
        });
        android.content.BroadcastReceiver r = new android.content.BroadcastReceiver() {
            @Override public void onReceive(android.content.Context ctx, android.content.Intent i) {
                if (i.getIntExtra("pid", me) == me) return;   // placed here: already on this shelf
                final String rel = i.getStringExtra("rel");
                if (rel == null || debugNewsMs < 0) return;
                final long size = i.getLongExtra("size", 0L), modified = i.getLongExtra("modified", 0L);
                final String fp = i.getStringExtra("fingerprint"), origin = i.getStringExtra("origin");
                com.fadcam.joyfolder.android.JoyFolderHome.io().execute(() -> {
                    if (debugNewsMs > 0) android.os.SystemClock.sleep(debugNewsMs);
                    JoyFolder jf = com.fadcam.joyfolder.android.JoyFolderHome.open(app);
                    if (jf == null) return;
                    // This process's copy of the index learns the file as the writer's did (origin, fingerprint).
                    jf.index.put(rel, size, modified, fp, origin);
                    shelve(jf, rel, origin);
                    takeIn(app, jf, rel);
                });
            }
        };
        android.content.IntentFilter f = new android.content.IntentFilter(ACTION_PLACED);
        androidx.core.content.ContextCompat.registerReceiver(app, r, f, androidx.core.content.ContextCompat.RECEIVER_NOT_EXPORTED);
    }

    /**
     * News of a file another process placed never came (or is still queued): look for the newest file of this name in the folder
     * ourselves and put it on the shelf. Runs behind whatever the folder is already doing; any thread.
     */
    static void lookFor(@NonNull android.content.Context c, @NonNull String name) {
        final android.content.Context app = c.getApplicationContext();
        com.fadcam.joyfolder.android.JoyFolderHome.io().execute(() -> {
            if (LibraryShelf.get().find(keyOfUri(name)) != null) return;   // the news came while this waited
            try {
                JoyFolder jf = com.fadcam.joyfolder.android.JoyFolderHome.open(app);
                if (jf == null) return;
                jf.index.scan(jf.fs);
                com.fadcam.joyfolder.FolderIndex.Item newest = null;
                for (com.fadcam.joyfolder.FolderIndex.Item it : jf.index.items()) {
                    if (name.equals(com.fadcam.joyfolder.Placement.nameOf(it.path)) && (newest == null || it.modified > newest.modified)) newest = it;
                }
                FLog.d(TAG, "looked for " + name + ": " + (newest == null ? "not there" : newest.path));
                if (newest != null) shelve(jf, newest.path, newest.origin);
            } catch (Exception e) {
                FLog.w(TAG, "looking for " + name, e);
            }
        });
    }

    private static void shelve(@NonNull JoyFolder folder, @NonNull String rel, @Nullable String origin) {
        LibraryItem it = FolderReader.placedItem(folder, rel);
        if (it == null) return;
        if (it.uri != null) KEY_BY_URI.put(it.uri, it.key);
        // the Studio reports a folder export by its name alone
        KEY_BY_URI.put(com.fadcam.joyfolder.Placement.nameOf(rel), it.key);
        KEY_BY_URI.put(rel, it.key);   // TextLab reports its folder path
        FLog.d(TAG, "placed " + rel + " (" + origin + ")");
        LibraryShelf.get().arrived(it, System.currentTimeMillis());
    }

    /**
     * LIB-x1/x2: a recording finished (screen or camera), written straight into its file rather than through
     * {@link JoyFolder#addFile}. When it sits in the Joy Creator folder it is indexed and put on the shelf like an
     * export; then, if one of the app's screens is up, the finished notice shows there (never a bare system toast:
     * the system notification already says it when the app is away). Any thread.
     */
    public static void recorded(@NonNull android.content.Context c, @Nullable String link, @NonNull CharSequence words) {
        if (link == null || link.isEmpty()) return;
        final android.content.Context app = c.getApplicationContext();
        com.fadcam.joyfolder.android.JoyFolderHome.io().execute(() -> {
            try {
                android.net.Uri uri = android.net.Uri.parse(link);
                if ("content".equals(uri.getScheme()) && com.fadcam.joyfolder.android.JoyFolderHome.isChosen(app)) {
                    JoyFolder jf = com.fadcam.joyfolder.android.JoyFolderHome.open(app);
                    com.fadcam.joyfolder.android.SafJoyFs saf = jf == null ? null : com.fadcam.joyfolder.android.JoyFolderHome.fsOf(jf);
                    String rel = saf == null ? null : saf.relOf(uri);
                    com.fadcam.joyfolder.JoyFs.Entry e = rel == null ? null : jf.fs.stat(rel);
                    if (e != null) {
                        jf.index.put(rel, e.size, e.modified, com.fadcam.joyfolder.Fingerprint.of(jf.fs, rel), "recording");
                        LibraryItem it = FolderReader.placedItem(jf, rel);
                        if (it != null) {
                            KEY_BY_URI.put(link, it.key);
                            if (it.uri != null) KEY_BY_URI.put(it.uri, it.key);
                            FLog.d(TAG, "recorded " + rel);
                            LibraryShelf.get().arrived(it, System.currentTimeMillis());
                        }
                    }
                }
            } catch (Exception e) {
                FLog.w(TAG, "recorded " + link, e);
            }
            new android.os.Handler(android.os.Looper.getMainLooper()).post(() -> {
                android.app.Activity a = com.fadcam.ui.dialogkit.JoyToast.resumedActivity();
                if (a != null) ExportNotice.show(a, words, com.fadcam.ui.dialogkit.JoyBanner.Kind.SAVED, link);
            });
        });
    }

    /** The Library card of a file placed in this run, by its document address or its name; null when none was. */
    @Nullable
    public static String keyOfUri(@Nullable String uri) {
        return uri == null ? null : KEY_BY_URI.get(uri);
    }
}
