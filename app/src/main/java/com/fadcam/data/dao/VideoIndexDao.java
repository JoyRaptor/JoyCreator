package com.fadcam.data.dao;

import androidx.room.Dao;
import androidx.room.Insert;
import androidx.room.OnConflictStrategy;
import androidx.room.Query;

import com.fadcam.data.entity.VideoIndexEntity;

import java.util.List;

/** Reading and writing the rows of the list of takes. Off the main thread. */
@Dao
public interface VideoIndexDao {

    @Query("SELECT * FROM video_index ORDER BY last_modified DESC")
    List<VideoIndexEntity> getAllNewestFirst();

    @Query("SELECT COUNT(*) FROM video_index")
    int getCount();

    @Query("SELECT COALESCE(SUM(file_size), 0) FROM video_index")
    long getTotalSize();

    /** What it takes to see whether a file changed. */
    class DeltaCheckRow {
        public String uri_string;
        public long last_modified;
        public long file_size;
    }

    @Query("SELECT uri_string, last_modified, file_size FROM video_index")
    List<DeltaCheckRow> getDeltaCheckRows();

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    void insertOrReplaceAll(List<VideoIndexEntity> rows);

    @Query("UPDATE OR REPLACE video_index SET uri_string = :to WHERE uri_string = :from")
    void moved(String from, String to);

    @Query("UPDATE video_index SET duration_ms = :ms, duration_resolved = 1, thumbnail_path = :of WHERE uri_string = :uri")
    void updateDuration(String uri, long ms, String of);

    /** Not more than 999 at once. */
    @Query("DELETE FROM video_index WHERE uri_string IN (:uris)")
    void deleteByUris(List<String> uris);
}
