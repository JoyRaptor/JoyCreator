package com.fadcam.forensics.service;

import com.fadcam.Log;
import com.fadcam.FLog;
import android.content.Context;
import android.net.Uri;
import com.fadcam.SharedPreferencesManager;
import com.fadcam.forensics.data.local.ForensicsDatabase;
import com.fadcam.forensics.data.local.dao.IntegrityLinkLogDao;
import com.fadcam.forensics.data.local.dao.MediaAssetDao;
import com.fadcam.forensics.data.local.entity.IntegrityLinkLogEntity;
import com.fadcam.forensics.data.local.entity.MediaAssetEntity;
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
    private final IntegrityLinkLogDao linkLogDao;

    public DigitalForensicsIndexer(Context context) {
        this.appContext = context.getApplicationContext();
        this.prefs = SharedPreferencesManager.getInstance(appContext);
        ForensicsDatabase db = ForensicsDatabase.getInstance(appContext);
        this.mediaAssetDao = db.mediaAssetDao();
        this.linkLogDao = db.integrityLinkLogDao();
    }

    public void index(List<VideoItem> videoItems) {
        if (!prefs.isDigitalForensicsEnabled() || videoItems == null || videoItems.isEmpty()) {
            return;
        }

        long now = System.currentTimeMillis();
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

        MediaAssetEntity match = findProbableMatch(item, durationMs);
        if (match != null) {
            mediaAssetDao.updateLinkAndMetadata(
                match.mediaUid,
                uriString,
                item.displayName,
                item.size,
                durationMs,
                codecInfo,
                now,
                "PROBABLE"
            );
            logLink(match.mediaUid, "LINKED_PROBABLE", 0.90f, now);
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

    /** The film this one was before it was renamed or moved, if it was. */
    private MediaAssetEntity findProbableMatch(VideoItem item, long durationMs) {
        List<MediaAssetEntity> candidates = mediaAssetDao.findProbableCandidates(item.size, item.size, durationMs - 100L, durationMs + 100L);
        List<MomentRules.Film> known = new ArrayList<>();
        for (MediaAssetEntity m : candidates) {
            known.add(new MomentRules.Film(m.mediaUid, m.sizeBytes, m.durationMs, !FilmFiles.gone(appContext, m.currentUri)));
        }
        String id = MomentRules.renamed(known, item.size, durationMs);
        if (id != null) for (MediaAssetEntity m : candidates) if (id.equals(m.mediaUid)) return m;
        return null;
    }

    private void logLink(String mediaUid, String action, float score, long now) {
        IntegrityLinkLogEntity log = new IntegrityLinkLogEntity();
        log.logUid = UUID.randomUUID().toString();
        log.mediaUid = mediaUid;
        log.action = action;
        log.score = score;
        log.timestamp = now;
        linkLogDao.upsert(log);
    }
}
