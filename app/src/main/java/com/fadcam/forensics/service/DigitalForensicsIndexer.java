package com.fadcam.forensics.service;

import com.fadcam.Log;
import com.fadcam.FLog;
import android.content.Context;
import android.net.Uri;
import com.fadcam.SharedPreferencesManager;
import com.fadcam.forensics.data.local.ForensicsDatabase;
import com.fadcam.forensics.data.local.dao.MediaAssetDao;
import com.fadcam.forensics.data.local.entity.MediaAssetEntity;
import com.fadcam.forensics.data.local.model.FilmWithMoments;
import com.fadcam.forensics.domain.fingerprint.ForensicsMetadataUtils;
import com.fadcam.ui.VideoItem;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

public class DigitalForensicsIndexer {

    private static final String TAG = "DigitalForensicsIndexer";

    private final Context appContext;
    private final SharedPreferencesManager prefs;
    private final MediaAssetDao mediaAssetDao;

    public DigitalForensicsIndexer(Context context) {
        this.appContext = context.getApplicationContext();
        this.prefs = SharedPreferencesManager.getInstance(appContext);
        ForensicsDatabase db = ForensicsDatabase.getInstance(appContext);
        this.mediaAssetDao = db.mediaAssetDao();
    }

    public void index(List<VideoItem> videoItems) {
        if (!prefs.isDigitalForensicsEnabled() || videoItems == null || videoItems.isEmpty()) {
            return;
        }

        long now = System.currentTimeMillis();
        withMoments = mediaAssetDao.filmsWithMoments();
        for (VideoItem item : videoItems) {
            if (item == null || item.uri == null || item.mediaType != VideoItem.MediaType.VIDEO) {
                continue;
            }
            try {
                processVideoItem(item, now);
            } catch (Exception e) {
                FLog.w(TAG, "Skipping item after index failure: " + item.uri, e);
            }
        }
    }

    private void processVideoItem(VideoItem item, long now) {
        String uriString = item.uri.toString();
        MediaAssetEntity existingByUri = mediaAssetDao.findByCurrentUri(uriString);

        long durationMs = ForensicsMetadataUtils.extractDurationMs(appContext, item.uri);
        String codecInfo = ForensicsMetadataUtils.extractCodecInfo(appContext, item.uri);

        FilmWithMoments was = whatItWas(item, durationMs);
        if (was != null) {
            if (existingByUri != null) mediaAssetDao.forgetEmpty(existingByUri.mediaUid);    // listed as a new film before
            mediaAssetDao.updateLinkAndMetadata(was.uid, uriString, item.displayName, item.size, durationMs, codecInfo, now, "PROBABLE");
            was.uri = uriString;
            was.bytes = item.size;
            was.ms = durationMs;
            return;
        }

        if (existingByUri != null) {
            mediaAssetDao.updateLinkAndMetadata(
                existingByUri.mediaUid,
                uriString,
                item.displayName,
                item.size,
                durationMs,
                codecInfo,
                now,
                existingByUri.linkStatus == null ? "EXACT" : existingByUri.linkStatus
            );
            return;
        }

        MediaAssetEntity fresh = new MediaAssetEntity();
        fresh.mediaUid = UUID.randomUUID().toString();
        fresh.currentUri = uriString;
        fresh.displayName = item.displayName;
        fresh.categorySubtype = item.category + "/" + item.cameraSubtype;
        fresh.sizeBytes = item.size;
        fresh.durationMs = durationMs;
        fresh.codecInfo = codecInfo;
        fresh.exactFingerprint = null;
        fresh.visualFingerprint = null;
        fresh.firstSeenAt = now;
        fresh.lastSeenAt = now;
        fresh.linkStatus = "NEW";
        mediaAssetDao.insertIgnore(fresh);
    }

    /** Films with moments, read once for each listing. */
    private List<FilmWithMoments> withMoments;

    /** The film this one was before it was renamed or moved, if it was. */
    private FilmWithMoments whatItWas(VideoItem item, long durationMs) {
        String here = item.uri.toString(), folder = MomentRules.folderOf(here);
        List<MomentRules.Film> known = new ArrayList<>();
        for (FilmWithMoments f : withMoments) {
            if (here.equals(f.uri)) return null;                 // it has its moments
            boolean size = f.bytes == item.size && Math.abs(f.ms - durationMs) <= 100;
            boolean time = Math.abs(item.lastModified - durationMs - f.beganAt) <= 2 * MomentRules.FINISH_MS;
            if (!size && !time) continue;                        // looking whether a file is there takes time
            known.add(new MomentRules.Film(f.uid, f.bytes, f.ms, !FilmFiles.gone(appContext, f.uri),
                    MomentRules.folderOf(f.uri), f.beganAt, f.lastMs));
        }
        String id = MomentRules.renamed(known, item.size, durationMs);
        if (id == null) id = MomentRules.renamedUnmeasured(known, folder, item.lastModified, durationMs);
        for (FilmWithMoments f : withMoments) if (f.uid.equals(id)) return f;
        return null;
    }
}
