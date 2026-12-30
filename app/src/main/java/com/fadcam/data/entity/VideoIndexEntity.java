package com.fadcam.data.entity;

import androidx.annotation.NonNull;
import androidx.room.ColumnInfo;
import androidx.room.Entity;
import androidx.room.Index;
import androidx.room.PrimaryKey;

/**
 * One take in the list. The columns are those the database on people's phones has had from the start, used or not
 * (is_temporary; thumbnail_path holds something else now): with others Android would throw the list away, and every film would be measured again.
 */
@Entity(tableName = "video_index",
        indices = {@Index(value = "uri_string", unique = true), @Index("category"), @Index("last_modified")})
public class VideoIndexEntity {
    @PrimaryKey(autoGenerate = true) public long id;
    @NonNull @ColumnInfo(name = "uri_string") public String uriString = "";
    @ColumnInfo(name = "display_name") public String displayName;
    @ColumnInfo(name = "file_size") public long fileSize;
    @ColumnInfo(name = "last_modified") public long lastModified;
    /** Counts only when {@link #durationResolved}. */
    @ColumnInfo(name = "duration_ms") public long durationMs;
    @ColumnInfo(name = "duration_resolved") public boolean durationResolved;
    /** These five are names of the kinds in {@link cc.joycreator.takes.TakeFile}. */
    @ColumnInfo(name = "category") public String category;
    @ColumnInfo(name = "media_type") public String mediaType;
    @ColumnInfo(name = "shot_subtype") public String shotSubtype;
    @ColumnInfo(name = "camera_subtype") public String cameraSubtype;
    @ColumnInfo(name = "faditor_subtype") public String faditorSubtype;
    /** The film's size and date when its length was measured ({@link com.fadcam.ui.library.VideoLengthRule#of}); else nobody knows. */
    @ColumnInfo(name = "thumbnail_path") public String durationOf;
    @ColumnInfo(name = "is_temporary") public boolean isTemporary;
    @ColumnInfo(name = "indexed_at") public long indexedAt;
}
