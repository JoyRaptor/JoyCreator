package com.fadcam.forensics.ui;

import android.content.Context;
import android.net.Uri;

import com.fadcam.Constants;
import com.fadcam.FLog;
import com.fadcam.forensics.data.local.ForensicsDatabase;
import com.fadcam.forensics.data.local.model.ForensicsSnapshotWithMedia;
import com.fadcam.utils.TrashManager;

import java.io.File;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Detect's pictures into the Trash. Their moments stay noted, so one put back is in Detect again (MomentRepair). */
final class MomentDelete {
    private MomentDelete() {}

    private static final int AT_A_TIME = 200;

    /** How many went. */
    static int toTrash(Context c, List<ForensicsSnapshotWithMedia> rows) {
        int done = 0;
        for (int at = 0; at < rows.size(); at += AT_A_TIME) {
            Map<File, String> uids = new LinkedHashMap<>();
            for (ForensicsSnapshotWithMedia row : rows.subList(at, Math.min(rows.size(), at + AT_A_TIME))) {
                String path = row.imageUri == null ? null : Uri.parse(row.imageUri).getPath();
                if (path != null && row.snapshotUid != null) uids.put(new File(path), row.snapshotUid);
            }
            try {
                List<String> gone = new ArrayList<>();
                for (File f : TrashManager.moveAllToTrash(c, new ArrayList<>(uids.keySet()), Constants.TRASH_SUBDIR_FORENSICS_EVIDENCE)) {
                    gone.add(uids.get(f));
                }
                done += gone.size();
                if (!gone.isEmpty()) ForensicsDatabase.getInstance(c).aiEventSnapshotDao().deleteBySnapshotUids(gone);
            } catch (RuntimeException e) {          // a full phone: what went is in Trash, and Detect hides a picture that is not there
                FLog.w("MomentDelete", "Not all could be deleted", e);
            }
        }
        return done;
    }
}
