package com.fadcam.utils;

import android.content.Context;
import android.net.Uri;
import android.os.Environment;
import android.provider.DocumentsContract;
import android.provider.OpenableColumns;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.documentfile.provider.DocumentFile;

import com.fadcam.Constants;
import com.fadcam.FLog;
import com.fadcam.SharedPreferencesManager;
import com.fadcam.Utils;
import com.fadcam.model.TrashItem;

import java.io.File;
import java.io.FileInputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.List;

/**
 * The app's Trash (recordings, evidence pictures, mini-app files) for Android callers. REB-TRASH: rewritten small over
 * {@link TrashStore}, which holds every file and list rule and is tested on a JVM against a Trash the old FadCam code wrote
 * (tools/jvm-harness/TrashStoreTest). What stays here is what needs Android: the app's folders, the auto-empty preference,
 * a SAF source or destination, and the media scanner. Same files on disk, same calls, same answers.
 */
public class TrashManager {

    private static final String TAG = "TrashManager";
    private static final String ENGINE_PREFS = "trash_engine", CLASSIC = "classic";

    /** The old (FadCam) Trash code is chosen in Recently deleted > Options (REB-TRASH: kept until the rewrite passes on the Note 9). */
    public static boolean classicEngine(Context context) {
        return context != null && context.getSharedPreferences(ENGINE_PREFS, Context.MODE_PRIVATE).getBoolean(CLASSIC, false);
    }

    public static void setClassicEngine(Context context, boolean on) {
        context.getSharedPreferences(ENGINE_PREFS, Context.MODE_PRIVATE).edit().putBoolean(CLASSIC, on).apply();
    }

    public interface MoveToTrashProgressListener {
        void onProgress(@NonNull MoveToTrashProgress progress);
    }

    public static class MoveToTrashProgress {
        public final long bytesCopied;
        public final long totalBytes;

        public MoveToTrashProgress(long bytesCopied, long totalBytes) {
            this.bytesCopied = Math.max(0L, bytesCopied);
            this.totalBytes = Math.max(0L, totalBytes);
        }
    }

    /** Where a restored recording goes. */
    public enum RestoreDestination {
        DOWNLOADS_FOLDER, // Downloads/Joy Creator/
        INTERNAL_STORAGE, // the app's own recordings folder
        SAF_STORAGE       // the custom storage folder the person chose (for items that came from there)
    }

    /** The Trash folder ({@code <external files>/Trash/}), made if missing; null when there is no external files folder. */
    public static File getTrashDirectory(Context context) {
        if (context == null) return null;
        File ext = context.getExternalFilesDir(null);
        if (ext == null) {
            FLog.e(TAG, "No external files folder: no Trash folder.");
            return null;
        }
        File dir = new File(ext, Constants.TRASH_DIRECTORY_NAME);
        if (!dir.isDirectory() && !dir.mkdirs()) {
            FLog.e(TAG, "Could not make the Trash folder " + dir.getAbsolutePath());
            return null;
        }
        return dir;
    }

    /** The store over this app's Trash folder and list; null without a Trash folder. */
    @Nullable
    private static TrashStore store(Context context) {
        File dir = getTrashDirectory(context);
        return dir == null ? null : new TrashStore(dir, listFile(context));
    }

    private static File listFile(Context context) {
        return new File(context.getFilesDir(), Constants.TRASH_METADATA_FILENAME);
    }

    /** The Trash list (its backup when the list does not read: work-loss audit 2026-11-10); empty when there is none. */
    public static List<TrashItem> loadTrashMetadata(Context context) {
        if (context == null) return new ArrayList<>();
        if (classicEngine(context)) return TrashManagerClassic.loadTrashMetadata(context);
        return new TrashStore(new File(context.getExternalFilesDir(null), Constants.TRASH_DIRECTORY_NAME), listFile(context)).load();
    }

    /** Saves the list (written beside it, the old one kept as the backup). */
    public static boolean saveTrashMetadata(Context context, List<TrashItem> items) {
        if (context == null) return false;
        if (classicEngine(context)) return TrashManagerClassic.saveTrashMetadata(context, items);
        return new TrashStore(new File(context.getExternalFilesDir(null), Constants.TRASH_DIRECTORY_NAME), listFile(context)).save(items);
    }

    // ── into the Trash ──

    public static boolean moveToTrash(Context context, Uri videoUri, String originalDisplayName, boolean isSafSource) {
        return moveToTrash(context, videoUri, originalDisplayName, isSafSource, Constants.TRASH_SUBDIR_VIDEO_RECORDINGS, null);
    }

    public static boolean moveToTrash(Context context, Uri videoUri, String originalDisplayName, boolean isSafSource, String subDirectory) {
        return moveToTrash(context, videoUri, originalDisplayName, isSafSource, subDirectory, null);
    }

    public static boolean moveToTrash(Context context, Uri videoUri, String originalDisplayName, boolean isSafSource,
                                      @Nullable MoveToTrashProgressListener progressListener) {
        return moveToTrash(context, videoUri, originalDisplayName, isSafSource, Constants.TRASH_SUBDIR_VIDEO_RECORDINGS, progressListener);
    }

    /**
     * Moves one file into the Trash and lists it. A plain file is moved (or copied, then the original removed); a SAF document is
     * copied, then the original deleted (a copy kept when the original will not go: it is listed, nothing lost). With the rule
     * "delete at once" the file is deleted instead of listed. When the list will not save, the file STAYS in the Trash folder,
     * unlisted (deleting it there would delete the only copy: work-loss audit 2026-11-10) and the answer is false.
     */
    public static boolean moveToTrash(Context context, Uri videoUri, String originalDisplayName, boolean isSafSource,
                                      String subDirectory, @Nullable MoveToTrashProgressListener progressListener) {
        if (context == null || videoUri == null || originalDisplayName == null) return false;
        if (classicEngine(context))
            return TrashManagerClassic.moveToTrash(context, videoUri, originalDisplayName, isSafSource, subDirectory, progressListener);
        TrashStore s = store(context);
        if (s == null) return false;
        String sub = subDirectory == null || subDirectory.trim().isEmpty() ? Constants.TRASH_SUBDIR_VIDEO_RECORDINGS : subDirectory.trim();
        long total = sizeOf(context, videoUri);
        TrashStore.Progress p = progressListener == null ? null : (c, t) -> progressListener.onProgress(new MoveToTrashProgress(c, t));
        String name;
        if (isSafSource) {
            name = s.freeName(originalDisplayName, sub);
            File to = new File(s.dir, name);
            try {
                InputStream in = context.getContentResolver().openInputStream(videoUri);
                if (in == null) return false;
                TrashStore.copy(in, to, total, p);
            } catch (Exception e) {
                FLog.e(TAG, "Could not copy " + videoUri + " into the Trash", e);
                return false;
            }
            try {
                if (!DocumentsContract.deleteDocument(context.getContentResolver(), videoUri))
                    FLog.w(TAG, "The original stays where it was (it would not delete): " + videoUri);
            } catch (Exception e) {
                FLog.w(TAG, "The original stays where it was: " + videoUri, e);
            }
        } else {
            String path = videoUri.getPath();
            name = path == null ? null : s.moveIn(new File(path), originalDisplayName, sub, p);
            if (name == null) {
                FLog.e(TAG, "Could not move " + videoUri + " into the Trash");
                return false;
            }
        }
        File inTrash = new File(s.dir, name);
        long size = inTrash.length() > 0 ? inTrash.length() : Math.max(0L, total);
        if (p != null) p.at(size, Math.max(size, total));
        if (SharedPreferencesManager.getInstance(context).getTrashAutoDeleteMinutes() == TrashStore.AT_ONCE && inTrash.delete()) return true;
        if (s.add(new TrashItem(videoUri.toString(), originalDisplayName, name, System.currentTimeMillis(), isSafSource, size))) return true;
        FLog.e(TAG, "In the Trash folder but not listed (the list would not save): " + name);
        return false;
    }

    /** Many of the app's own plain files into the Trash in one go; returns those that went. */
    public static List<File> moveAllToTrash(Context context, List<File> files, String subDirectory) {
        List<File> went = new ArrayList<>();
        if (context == null || files == null || files.isEmpty()) return went;
        TrashStore s = classicEngine(context) ? null : store(context);
        if (s == null || SharedPreferencesManager.getInstance(context).getTrashAutoDeleteMinutes() == TrashStore.AT_ONCE) {
            for (File f : files) if (moveToTrash(context, Uri.fromFile(f), f.getName(), false, subDirectory)) went.add(f);
            return went;
        }
        return s.moveInAll(files, subDirectory, System.currentTimeMillis());
    }

    /** The source's size in bytes (0 when not known). */
    private static long sizeOf(@NonNull Context context, @NonNull Uri uri) {
        if ("file".equals(uri.getScheme())) {
            String path = uri.getPath();
            return path == null ? 0L : new File(path).length();
        }
        try (android.database.Cursor c = context.getContentResolver().query(uri, new String[]{OpenableColumns.SIZE}, null, null, null)) {
            if (c != null && c.moveToFirst()) {
                int i = c.getColumnIndex(OpenableColumns.SIZE);
                if (i >= 0) return Math.max(0L, c.getLong(i));
            }
        } catch (Exception ignored) {
        }
        return 0L;
    }

    // ── out of the Trash ──

    /** Deletes these items for good (files and rows). True when every file went and the list saved. */
    public static boolean permanentlyDeleteItems(Context context, List<TrashItem> itemsToDelete) {
        if (context == null || itemsToDelete == null || itemsToDelete.isEmpty()) return true;
        if (classicEngine(context)) return TrashManagerClassic.permanentlyDeleteItems(context, itemsToDelete);
        TrashStore s = store(context);
        return s != null && s.delete(itemsToDelete);
    }

    /** Deletes everything in the Trash folder and empties the list. True when the list saved empty. */
    public static boolean emptyAllTrash(Context context) {
        if (context == null) return false;
        if (classicEngine(context)) return TrashManagerClassic.emptyAllTrash(context);
        TrashStore s = store(context);
        if (s == null) {                                         // no Trash folder: no files to delete, the list emptied all the same
            saveTrashMetadata(context, new ArrayList<>());
            return true;
        }
        return s.emptyAll();
    }

    public static boolean restoreItemsFromTrash(Context context, List<TrashItem> itemsToRestore) {
        return restoreItemsFromTrash(context, itemsToRestore, RestoreDestination.DOWNLOADS_FOLDER);
    }

    /**
     * Undo of a Move to Trash for recordings kept in the app: each goes back to the very place it came from, so the Library
     * lists it and a project that uses it still finds it (Undo used to put them in Downloads, where neither looks: edge hunt
     * 12-22). One whose old place is not a plain folder any more goes to the app's recordings folder.
     */
    public static TrashStore.Restored putBack(Context context, List<TrashItem> items) {
        if (context == null || items == null || items.isEmpty()) return new TrashStore.Restored();
        TrashStore s = store(context);
        if (s != null && classicEngine(context)) return classicRestore(context, s, items, RestoreDestination.INTERNAL_STORAGE);
        File inApp = folderFor(context, RestoreDestination.INTERNAL_STORAGE);
        if (s == null || inApp == null) return nothingBack();
        return s.restoreCounted(items, TrashStore.whereItWas(inApp));
    }

    private static TrashStore.Restored nothingBack() {
        TrashStore.Restored r = new TrashStore.Restored();
        r.ok = false;
        return r;
    }

    /** The old code answers only yes or no and drops the row of a missing file, so it is given only the files that are there. */
    private static TrashStore.Restored classicRestore(Context context, TrashStore s, List<TrashItem> items, RestoreDestination destination) {
        TrashStore.Restored r = new TrashStore.Restored();
        List<TrashItem> there = new ArrayList<>();
        for (TrashItem it : items) if (it != null && it.getTrashFileName() != null) (s.isGone(it) ? r.gone : there).add(it);
        r.ok = there.isEmpty() || TrashManagerClassic.restoreItemsFromTrash(context, there, destination);
        for (TrashItem it : there) if (r.ok || s.isGone(it)) r.back++;
        return r;
    }

    /** Drops the rows of items whose file is gone (never one whose file is there). How many went. */
    public static int clearGone(Context context, List<TrashItem> items) {
        TrashStore s = context == null ? null : store(context);
        return s == null ? 0 : s.clearGone(items);
    }

    /** True when every item came back. */
    public static boolean restoreItemsFromTrash(Context context, List<TrashItem> itemsToRestore, RestoreDestination destination) {
        return restoreCounted(context, itemsToRestore, destination).all();
    }

    /** Puts these items back, under their old names (a taken name gets " (1)"), in the chosen place; their rows go. */
    public static TrashStore.Restored restoreCounted(Context context, List<TrashItem> itemsToRestore, RestoreDestination destination) {
        if (context == null || itemsToRestore == null || itemsToRestore.isEmpty()) return new TrashStore.Restored();
        TrashStore s = store(context);
        if (s == null) return nothingBack();
        if (classicEngine(context)) return classicRestore(context, s, itemsToRestore, destination);
        if (destination == RestoreDestination.SAF_STORAGE) {
            DocumentFile tree = safTree(context);
            return tree == null ? nothingBack() : s.restoreCounted(itemsToRestore, (it, f) -> intoSaf(context, tree, it, f));
        }
        File to = folderFor(context, destination);
        if (to == null) return nothingBack();
        if (!to.isDirectory() && !to.mkdirs() && destination == RestoreDestination.INTERNAL_STORAGE) return nothingBack();
        boolean scan = destination == RestoreDestination.DOWNLOADS_FOLDER;
        TrashStore.Sink folder = TrashStore.intoFolder(to, f -> {
            if (scan) Utils.scanFileWithMediaStore(context, f.getAbsolutePath());   // so it shows in gallery apps
        });
        TrashStore.Sink back = TrashStore.whereItWas(to);                            // Detect's pictures go back into Detect
        return s.restoreCounted(itemsToRestore, (it, f) -> (!scan && it.isForensicsEvidence() ? back : folder).take(it, f));
    }

    /** Downloads/Joy Creator/ (was Downloads/FadCam/, SHELL-44) or the app's recordings folder. */
    @Nullable
    private static File folderFor(Context context, RestoreDestination d) {
        if (d == RestoreDestination.DOWNLOADS_FOLDER)
            return new File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS), Constants.PUBLIC_FOLDER_NAME);
        if (d == RestoreDestination.INTERNAL_STORAGE) {
            return com.fadcam.utils.RecordingStoragePaths.getInternalBaseDir(context);   // files/Joy Creator (FR2-d)
        }
        return null;
    }

    /** The custom storage folder, when one is set, still granted for writing and there. */
    @Nullable
    private static DocumentFile safTree(Context context) {
        String u = SharedPreferencesManager.getInstance(context).getCustomStorageUri();
        if (u == null || u.isEmpty()) {
            FLog.e(TAG, "No custom storage folder: cannot restore there.");
            return null;
        }
        Uri tree = Uri.parse(u);
        boolean granted = false;
        for (android.content.UriPermission g : context.getContentResolver().getPersistedUriPermissions())
            if (g.getUri().equals(tree) && g.isWritePermission()) granted = true;
        if (!granted) {
            FLog.e(TAG, "The custom storage folder is no longer granted for writing: " + tree);
            return null;
        }
        DocumentFile d = DocumentFile.fromTreeUri(context, tree);
        return d != null && d.exists() && d.canWrite() ? d : null;
    }

    /** Copies one Trash file into the custom storage folder under a free name, then removes the Trash copy. */
    private static boolean intoSaf(Context context, DocumentFile tree, TrashItem it, File inTrash) throws java.io.IOException {
        String name = freeSafName(tree, it.getOriginalDisplayName());
        DocumentFile doc = tree.createFile(mimeOf(name), name);
        if (doc == null) return false;
        try (InputStream in = new FileInputStream(inTrash); OutputStream out = context.getContentResolver().openOutputStream(doc.getUri())) {
            if (out == null) {
                doc.delete();
                return false;
            }
            byte[] buf = new byte[8192];
            for (int len; (len = in.read(buf)) > 0; ) out.write(buf, 0, len);
            out.flush();
        }
        if (!inTrash.delete()) FLog.w(TAG, "Restored, but the Trash copy would not delete: " + inTrash.getName());
        return true;
    }

    private static String freeSafName(DocumentFile dir, String name) {
        if (dir.findFile(name) == null) return name;
        int dot = name.lastIndexOf('.');
        String base = dot > 0 && dot < name.length() - 1 ? name.substring(0, dot) : name;
        String ext = dot > 0 && dot < name.length() - 1 ? name.substring(dot) : "";
        for (int n = 1; n <= 1000; n++) {
            String c = base + " (" + n + ")" + ext;
            if (dir.findFile(c) == null) return c;
        }
        return java.util.UUID.randomUUID() + ext;
    }

    private static String mimeOf(String name) {
        String l = name == null ? "" : name.toLowerCase(java.util.Locale.ROOT);
        if (l.endsWith(".mkv")) return "video/x-matroska";
        if (l.endsWith(".webm")) return "video/webm";
        if (l.endsWith(".3gp")) return "video/3gpp";
        if (l.endsWith(".avi")) return "video/x-msvideo";
        if (l.endsWith(".mov")) return "video/quicktime";
        return "video/mp4";
    }

    /** Downloads and the app folder always; the custom storage folder when any of these came from it. */
    public static List<RestoreDestination> getAvailableRestoreDestinations(List<TrashItem> items) {
        List<RestoreDestination> d = new ArrayList<>();
        d.add(RestoreDestination.DOWNLOADS_FOLDER);
        d.add(RestoreDestination.INTERNAL_STORAGE);
        if (items != null) for (TrashItem it : items) if (it != null && it.isFromSaf()) {
            d.add(RestoreDestination.SAF_STORAGE);
            break;
        }
        return d;
    }

    /**
     * The auto-empty rule: 0 deletes everything now, {@link SharedPreferencesManager#TRASH_AUTO_DELETE_NEVER} nothing, otherwise
     * what is strictly older than that many minutes. Returns how many went.
     */
    public static synchronized int autoDeleteExpiredItems(Context context, int autoDeleteMinutes) {
        if (context == null) return 0;
        if (classicEngine(context)) return TrashManagerClassic.autoDeleteExpiredItems(context, autoDeleteMinutes);
        TrashStore s = store(context);
        return s == null ? 0 : s.expire(System.currentTimeMillis(), autoDeleteMinutes, SharedPreferencesManager.TRASH_AUTO_DELETE_NEVER);
    }
}
