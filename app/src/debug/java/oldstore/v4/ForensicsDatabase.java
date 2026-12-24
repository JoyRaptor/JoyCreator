package oldstore.v4;

import android.content.Context;

import androidx.room.Database;
import androidx.room.Room;
import androidx.room.RoomDatabase;

import oldstore.v4.dao.AiEventDao;
import oldstore.v4.dao.IntegrityLinkLogDao;
import oldstore.v4.dao.MediaAssetDao;
import oldstore.v4.dao.SyncQueueDao;
import oldstore.v4.entity.AiEventEntity;
import oldstore.v4.entity.IntegrityLinkLogEntity;
import oldstore.v4.entity.MediaAssetEntity;
import oldstore.v4.entity.SyncQueueEntity;

@Database(
    entities = {
        MediaAssetEntity.class,
        AiEventEntity.class,
        IntegrityLinkLogEntity.class,
        SyncQueueEntity.class
    },
    version = 4,
    exportSchema = false
)
public abstract class ForensicsDatabase extends RoomDatabase {

    private static final String DB_NAME = "digital_forensics.db";
    private static volatile ForensicsDatabase instance;

    public abstract MediaAssetDao mediaAssetDao();

    public abstract AiEventDao aiEventDao();

    public abstract IntegrityLinkLogDao integrityLinkLogDao();

    public abstract SyncQueueDao syncQueueDao();

    public static ForensicsDatabase getInstance(Context context) {
        if (instance == null) {
            synchronized (ForensicsDatabase.class) {
                if (instance == null) {
                    instance = Room.databaseBuilder(
                            context.getApplicationContext(),
                            ForensicsDatabase.class,
                            DB_NAME
                        )
                        .fallbackToDestructiveMigration()
                        .build();
                }
            }
        }
        return instance;
    }
}
