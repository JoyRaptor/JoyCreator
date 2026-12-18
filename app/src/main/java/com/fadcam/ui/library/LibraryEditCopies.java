package com.fadcam.ui.library;

import android.content.Context;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.WorkerThread;

import com.fadcam.FLog;
import com.fadcam.joyfolder.JoyFolder;
import com.fadcam.joyfolder.Placement;
import com.fadcam.joyfolder.android.JoyFolderHome;

import java.io.File;
import java.io.FileInputStream;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Future;

/**
 * The Library's side of the player toolkit (PTK-1): a quick edit's copy saved beside its source in the Joy Creator
 * folder (where exports go when the source lives outside it), its card shown at once, and copies moved to Recently
 * deleted with an Undo. Every folder step runs on the folder's own thread, like the Library's other actions.
 */
public final class LibraryEditCopies {

    private static final String TAG = "LibraryEditCopies";
    /** The folder index remembers what made a file: these are the player toolkit's. */
    public static final String ORIGIN = "player-edit";

    /** What a removal did: a sentence, and how to put them back (null when nothing moved). */
    public interface Removed {
        void onRemoved(@NonNull String message, @Nullable Runnable undo);
    }

    private LibraryEditCopies() {}

    /** The key the toolkit's trail knows a file by: its place in the folder, else its link. */
    @NonNull
    public static String keyOf(@NonNull LibraryItem it) {
        return it.folderPath != null ? it.folderPath : "uri:" + it.uri;
    }

    /** True when this key is a file of the Joy Creator folder (so it can go to Recently deleted from here). */
    public static boolean inFolder(@NonNull String key) { return !key.startsWith("uri:"); }

    /**
     * Saves {@code made} as a new file named {@code name} beside {@code source} and returns its card (null when there
     * is no Joy Creator folder to save into). Blocks; call it off the main thread.
     */
    @WorkerThread
    @Nullable
    public static LibraryItem save(@NonNull Context c, @NonNull LibraryItem source, @NonNull File made,
                                   @NonNull String name) throws Exception {
        final Context app = c.getApplicationContext();
        Future<LibraryItem> f = JoyFolderHome.io().submit(() -> {
            JoyFolder jf = JoyFolderHome.open(app);
            if (jf == null) return null;
            String dir = source.folderPath != null ? Placement.parentOf(source.folderPath)
                    : jf.prepareDir(Placement.What.EXPORT, null, null, null);
            String rel;
            try (InputStream in = new FileInputStream(made)) {
                rel = jf.addFile(dir, name, in, ORIGIN);
            }
            LibraryItem now = FolderReader.placedItem(jf, rel);
            FLog.i(TAG, "saved " + rel + " (" + made.length() + " bytes) beside " + keyOf(source));
            if (now != null) LibraryShelf.get().arrived(now, System.currentTimeMillis());
            return now;
        });
        return f.get();
    }

    /** The cards of these folder files, as they are now (missing ones left out). Blocks. */
    @WorkerThread
    @NonNull
    public static List<LibraryItem> cards(@NonNull Context c, @NonNull List<String> keys) throws Exception {
        final Context app = c.getApplicationContext();
        return JoyFolderHome.io().submit(() -> {
            List<LibraryItem> out = new ArrayList<>();
            JoyFolder jf = JoyFolderHome.open(app);
            if (jf == null) return out;
            for (String k : keys) {
                if (!inFolder(k)) continue;
                LibraryItem it = FolderReader.placedItem(jf, k);
                if (it != null) out.add(it);
            }
            return out;
        }).get();
    }

    /** Moves these to Recently deleted (never permanently); the undo puts them back where they were. */
    public static void remove(@NonNull Context c, @NonNull List<LibraryItem> its, @NonNull Removed done) {
        final Context app = c.getApplicationContext();
        if (its.isEmpty()) { done.onRemoved(app.getString(com.fadcam.R.string.ptk_nothing_removed), null); return; }
        LibraryActions.trashAll(c, its, (message, changed, added) -> {
            Runnable undo = changed && !added.isEmpty()
                    ? () -> LibraryActions.undoTrash(app, added, (m, ch) -> { }) : null;
            done.onRemoved(message, undo);
        });
    }

    /** Folder files only: a removable original must be one. */
    public static boolean removable(@NonNull LibraryItem it) { return LibraryActions.canTrash(it) && it.folderPath != null; }
}
