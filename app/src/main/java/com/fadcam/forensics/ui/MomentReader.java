package com.fadcam.forensics.ui;

import android.content.Context;
import android.content.res.AssetFileDescriptor;
import android.net.Uri;

import androidx.annotation.NonNull;

import com.fadcam.forensics.data.local.ForensicsDatabase;
import com.fadcam.forensics.data.local.model.ForensicsSnapshotWithMedia;
import com.fadcam.forensics.service.FilmFiles;
import com.fadcam.forensics.service.MomentRepair;

import java.io.File;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/** Reads Detect's pictures for the wall. Slow: never on the main thread. */
final class MomentReader {
    private MomentReader() {}

    private static final Map<String, Long> SIZES = new ConcurrentHashMap<>();

    /** Every picture that is still there, newest first; which films are gone is looked up anew. Throws when the store cannot be read. */
    @NonNull static List<ForensicsSnapshotWithMedia> read(@NonNull Context c) {
        MomentRepair.run(c);
        ForensicsDatabase db = ForensicsDatabase.getInstance(c);
        List<ForensicsSnapshotWithMedia> out = new ArrayList<>();
        Map<String, Boolean> gone = new HashMap<>();
        Set<String> written = new HashSet<>();
        for (ForensicsSnapshotWithMedia r : db.aiEventSnapshotDao().getGallerySnapshots(null, 0f, null, 0L, Integer.MAX_VALUE)) {
            if (r.imageUri == null || r.imageUri.isEmpty() || pictureGone(r.imageUri)) continue;     // moved out, or in the Trash
            boolean missing = gone.computeIfAbsent(r.mediaUri == null ? "" : r.mediaUri, u -> FilmFiles.gone(c, u));
            if (missing != r.mediaMissing && r.mediaUid != null && written.add(r.mediaUid)) {
                db.aiEventDao().updateMediaMissingByMediaUid(r.mediaUid, missing);
            }
            r.mediaMissing = missing;
            out.add(r);
        }
        return out;
    }

    private static boolean pictureGone(String picture) {
        if (!picture.startsWith("file:")) return false;
        String path = Uri.parse(picture).getPath();
        return path != null && !new File(path).exists();
    }

    /** What these pictures take up. A picture never changes, so each is measured once. */
    static long bytes(@NonNull Context c, @NonNull List<ForensicsSnapshotWithMedia> pictures) {
        long all = 0;
        for (ForensicsSnapshotWithMedia r : pictures) {
            Long n = SIZES.get(r.imageUri);
            if (n == null) {
                n = size(c, Uri.parse(r.imageUri));
                if (n > 0) SIZES.put(r.imageUri, n);
            }
            all += n;
        }
        return all;
    }

    private static long size(Context c, Uri u) {
        if ("file".equals(u.getScheme()) && u.getPath() != null) return new File(u.getPath()).length();
        try (AssetFileDescriptor f = c.getContentResolver().openAssetFileDescriptor(u, "r")) {
            return f == null ? 0 : Math.max(0, f.getLength());
        } catch (Exception gone) {
            return 0;
        }
    }
}
