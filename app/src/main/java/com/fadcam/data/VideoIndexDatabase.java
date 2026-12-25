package com.fadcam.data;

import android.content.Context;

import androidx.room.Database;
import androidx.room.Room;
import androidx.room.RoomDatabase;

import com.fadcam.data.dao.VideoIndexDao;
import com.fadcam.data.entity.VideoIndexEntity;

/** Holds nothing that the films themselves do not say: a version it cannot read may be thrown away and is made anew. */
@Database(entities = {VideoIndexEntity.class}, version = 1, exportSchema = false)
public abstract class VideoIndexDatabase extends RoomDatabase {

    private static VideoIndexDatabase instance;

    public abstract VideoIndexDao videoIndexDao();

    static synchronized VideoIndexDatabase getInstance(Context c) {
        if (instance == null) {
            instance = Room.databaseBuilder(c.getApplicationContext(), VideoIndexDatabase.class, "video_index.db")
                    .fallbackToDestructiveMigration().build();
        }
        return instance;
    }
}
