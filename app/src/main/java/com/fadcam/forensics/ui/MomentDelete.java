package com.fadcam.forensics.ui;

import android.content.Context;
import android.net.Uri;

import androidx.annotation.NonNull;

import com.fadcam.Constants;
import com.fadcam.FLog;
import com.fadcam.forensics.data.local.ForensicsDatabase;
import com.fadcam.forensics.data.local.entity.AiEventSnapshotEntity;
import com.fadcam.forensics.data.local.model.ForensicsSnapshotWithMedia;
import com.fadcam.model.TrashItem;
import com.fadcam.ui.library.TrashUndo;
import com.fadcam.utils.TrashManager;

import java.io.File;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Detect's pictures into the Trash, and back at once with {@link #back}. Their moments stay noted, so one put back later
 * from the Trash itself is in Detect again too (MomentRepair).
 */
final class MomentDelete {
    private MomentDelete() {}

    private static final int AT_A_TIME = 200;

    /** What one deleting sent off. */
    static final class Gone {
        final List<ForensicsSnapshotWithMedia> pictures = new ArrayList<>();
        /** Empty when the Trash is set to keep nothing: then there is no way back. */
        List<TrashItem> items = new ArrayList<>();
    }

    @NonNull static Gone toTrash(@NonNull Context c, @NonNull List<ForensicsSnapshotWithMedia> rows) {
        Gone gone = new Gone();
        List<TrashItem> before = TrashManager.loadTrashMetadata(c);
        for (int at = 0; at < rows.size(); at += AT_A_TIME) {
            Map<File, ForensicsSnapshotWithMedia> of = new LinkedHashMap<>();
            for (ForensicsSnapshotWithMedia row : rows.subList(at, Math.min(rows.size(), at + AT_A_TIME))) {
                String path = row.imageUri == null ? null : Uri.parse(row.imageUri).getPath();
                if (path != null && row.snapshotUid != null) of.put(new File(path), row);
            }
            try {
                List<String> uids = new ArrayList<>();
                for (File f : TrashManager.moveAllToTrash(c, new ArrayList<>(of.keySet()), Constants.TRASH_SUBDIR_FORENSICS_EVIDENCE)) {
                    ForensicsSnapshotWithMedia row = of.get(f);
                    if (row == null) continue;
                    gone.pictures.add(row);
                    uids.add(row.snapshotUid);
                }
                if (!uids.isEmpty()) ForensicsDatabase.getInstance(c).aiEventSnapshotDao().deleteBySnapshotUids(uids);
            } catch (RuntimeException e) {          // a full phone: what went is in Trash, and Detect hides a picture that is not there
                FLog.w("MomentDelete", "Not all could be deleted", e);
            }
        }
        gone.items = TrashUndo.added(before, TrashManager.loadTrashMetadata(c));
        return gone;
    }

    /** Puts them back where they were, each noted exactly as before. How many files came back. */
    static int back(@NonNull Context c, @NonNull Gone gone) {
        int files = TrashManager.putBack(c, gone.items).back;
        for (ForensicsSnapshotWithMedia r : gone.pictures) {
            String path = Uri.parse(r.imageUri).getPath();
            if (path == null || !new File(path).exists() || r.eventUid == null || r.mediaUid == null) continue;
            AiEventSnapshotEntity e = new AiEventSnapshotEntity();
            e.snapshotUid = r.snapshotUid;
            e.eventUid = r.eventUid;
            e.mediaUid = r.mediaUid;
            e.capturedEpochMs = r.capturedEpochMs;
            e.timelineMs = r.timelineMs;
            e.eventType = r.eventType;
            e.className = r.className;
            e.confidence = r.confidence;
            e.bboxNorm = r.bboxNorm;
            e.imageUri = r.imageUri;
            e.sha256 = r.sha256;
            try {
                ForensicsDatabase.getInstance(c).aiEventSnapshotDao().upsert(e);
            } catch (RuntimeException full) {       // the file is back; MomentRepair notes it again from its name
                FLog.w("MomentDelete", "One could not be noted again", full);
            }
        }
        return files;
    }
}
