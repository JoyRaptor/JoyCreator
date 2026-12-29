package com.fadcam.ui.trash;

import android.content.Context;

import androidx.annotation.NonNull;
import androidx.annotation.WorkerThread;

import com.fadcam.joyfolder.studio.JoyTrashBridge;
import com.fadcam.model.TrashItem;
import com.fadcam.utils.TrashManager;

import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

/** The one Trash for screens outside it: how much room it takes, and emptying it with the Trash's own question. */
public final class TrashRoom {

    private TrashRoom() { }

    /** Both Trashes, the app's own and the folder's, as the Trash screen lists them. */
    @WorkerThread
    @NonNull public static List<TrashItem> items(@NonNull Context c) {
        List<TrashItem> all = new ArrayList<>();
        for (TrashItem t : TrashManager.loadTrashMetadata(c)) if (t != null && t.getTrashFileName() != null) all.add(t);
        all.addAll(JoyTrashBridge.items(c));
        return all;
    }

    @WorkerThread
    public static long size(@NonNull Context c, @NonNull TrashItem t) {
        if (!JoyTrashBridge.isFolderItem(t)) {
            File dir = TrashManager.getTrashDirectory(c), f = dir == null ? null : new File(dir, t.getTrashFileName());
            if (f != null && f.isFile()) return f.length();
        }
        return Math.max(0, t.getSizeBytes());
    }

    /** What the app's own Trash takes among the app's files. */
    @WorkerThread
    public static long appBytes(@NonNull Context c) {
        File dir = TrashManager.getTrashDirectory(c);
        File[] all = dir == null ? null : dir.listFiles();
        long n = 0;
        if (all != null) for (File f : all) n += f.length();
        return n;
    }

    /** Asks first: this is for good. */
    public static void empty(@NonNull Context c, int things, @NonNull Consumer<String> done) {
        TrashFlows.emptyTrash(c, things, done::accept);
    }
}
