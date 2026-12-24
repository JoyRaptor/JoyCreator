package com.fadcam.ui.trash;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;

import androidx.annotation.NonNull;

import com.fadcam.FLog;
import com.fadcam.joyfolder.android.JoyFolderHome;
import com.fadcam.joyfolder.studio.JoyTrashBridge;
import com.fadcam.model.TrashItem;
import com.fadcam.ui.library.FolderReader;
import com.fadcam.utils.TrashManager;

import java.io.File;
import java.util.ArrayList;
import java.util.List;

/**
 * The names of what is in Trash, for the searches outside it: something looked for may have been deleted. Only names,
 * kinds and days (no pictures); nothing is swept, moved or changed. While the app lock is on, nothing at all.
 */
public final class TrashGlance {

    public interface Listener {
        /** On the main thread, newest deleted first. */
        void onTrash(@NonNull List<TrashEntry> entries);
    }

    private TrashGlance() {}

    public static void read(@NonNull Context context, @NonNull Listener listener) {
        final Context app = context.getApplicationContext();
        if (TrashLock.locked(app)) return;
        JoyFolderHome.io().execute(() -> {
            List<TrashEntry> out = new ArrayList<>();
            try {
                List<TrashItem> all = new ArrayList<>(TrashManager.loadTrashMetadata(app));
                all.addAll(JoyTrashBridge.items(app));
                for (TrashItem item : all) {
                    if (item == null || item.getTrashFileName() == null) continue;
                    String name = item.getOriginalDisplayName();
                    if (name == null || name.isEmpty()) name = new File(item.getTrashFileName()).getName();
                    out.add(TrashClassifier.entry(item.getTrashFileName(), name, item.getDateTrashed(), item.getSizeBytes(),
                            JoyTrashBridge.isFolderItem(item), item.isForensicsEvidence(), FolderReader.captureOf(name)));
                }
            } catch (Exception e) {
                FLog.w("TrashGlance", "trash not read", e);
            }
            List<TrashEntry> sorted = TrashFilter.apply(out, null);
            new Handler(Looper.getMainLooper()).post(() -> listener.onTrash(sorted));
        });
    }
}
