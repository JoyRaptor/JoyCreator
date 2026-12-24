package com.fadcam.forensics.ui;

import android.content.Context;
import android.net.Uri;

import com.fadcam.Constants;
import com.fadcam.FLog;
import com.fadcam.forensics.data.local.ForensicsDatabase;
import com.fadcam.forensics.data.local.model.ForensicsSnapshotWithMedia;
import com.fadcam.utils.TrashManager;

import java.util.List;

/** Detect's pictures into the Trash. Their moments stay noted, so one put back is in Detect again (MomentRepair). */
final class MomentDelete {
    private MomentDelete() {}

    /** How many went. */
    static int toTrash(Context c, List<ForensicsSnapshotWithMedia> rows) {
        ForensicsDatabase db = ForensicsDatabase.getInstance(c);
        int done = 0;
        for (ForensicsSnapshotWithMedia row : rows) {
            if (row.imageUri == null || row.imageUri.isEmpty() || row.snapshotUid == null) continue;
            Uri picture = Uri.parse(row.imageUri);
            String name = picture.getLastPathSegment();
            if (name == null || name.isEmpty()) name = "evidence_" + row.timelineMs + ".jpg";
            try {
                if (!TrashManager.moveToTrash(c, picture, name, false, Constants.TRASH_SUBDIR_FORENSICS_EVIDENCE)) continue;
                done++;
                db.aiEventSnapshotDao().deleteBySnapshotUid(row.snapshotUid);
            } catch (RuntimeException e) {
                FLog.w("MomentDelete", "Not deleted: " + name, e);
            }
        }
        return done;
    }
}
