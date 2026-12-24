package com.fadcam.forensics.data.local.dao;

import androidx.room.Dao;
import androidx.room.Insert;
import androidx.room.OnConflictStrategy;
import androidx.room.Query;
import androidx.room.Update;

import com.fadcam.forensics.data.local.entity.MediaAssetEntity;
import com.fadcam.forensics.data.local.model.FilmWithMoments;

import java.util.List;

@Dao
public interface MediaAssetDao {

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    long insertIgnore(MediaAssetEntity entity);

    @Update
    int update(MediaAssetEntity entity);

    @Query("SELECT * FROM media_asset WHERE current_uri = :currentUri LIMIT 1")
    MediaAssetEntity findByCurrentUri(String currentUri);

    /** The file is somewhere else now (FR2-d). */
    @Query("UPDATE media_asset SET current_uri = :to WHERE current_uri = :from")
    int moved(String from, String to);

    @Query("SELECT * FROM media_asset WHERE media_uid = :mediaUid LIMIT 1")
    MediaAssetEntity findByMediaUid(String mediaUid);

    /** Each film that has moments, and when it began: a moment's clock time less its place in the film. */
    @Query("SELECT m.media_uid AS uid, m.current_uri AS uri, m.size_bytes AS bytes, m.duration_ms AS ms, "
            + "MAX(e.first_seen_epoch_ms - e.start_ms) AS beganAt, MAX(e.end_ms) AS lastMs "
            + "FROM media_asset m JOIN ai_event e ON e.media_uid = m.media_uid GROUP BY m.media_uid")
    List<FilmWithMoments> filmsWithMoments();

    @Query("UPDATE media_asset SET size_bytes = :bytes, duration_ms = :ms WHERE media_uid = :uid")
    void measured(String uid, long bytes, long ms);

    /** Only one without moments. */
    @Query("DELETE FROM media_asset WHERE media_uid = :uid AND NOT EXISTS (SELECT 1 FROM ai_event WHERE media_uid = :uid)")
    void forgetEmpty(String uid);

    @Query("UPDATE media_asset SET current_uri = :currentUri, display_name = :displayName, size_bytes = :sizeBytes, duration_ms = :durationMs, codec_info = :codecInfo, last_seen_at = :lastSeenAt, link_status = :linkStatus WHERE media_uid = :mediaUid")
    void updateLinkAndMetadata(
        String mediaUid,
        String currentUri,
        String displayName,
        long sizeBytes,
        long durationMs,
        String codecInfo,
        long lastSeenAt,
        String linkStatus
    );
}
