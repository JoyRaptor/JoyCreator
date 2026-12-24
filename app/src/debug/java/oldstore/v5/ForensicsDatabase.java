package oldstore.v5;

import android.content.Context;

import androidx.room.Database;
import androidx.room.Room;
import androidx.room.RoomDatabase;

import oldstore.v5.dao.AiEventDao;
import oldstore.v5.dao.AiEventSnapshotDao;
import oldstore.v5.dao.IntegrityLinkLogDao;
import oldstore.v5.dao.MediaAssetDao;
import oldstore.v5.dao.SyncQueueDao;
import oldstore.v5.entity.AiEventEntity;
import oldstore.v5.entity.AiEventSnapshotEntity;
import oldstore.v5.entity.IntegrityLinkLogEntity;
import oldstore.v5.entity.MediaAssetEntity;
import oldstore.v5.entity.SyncQueueEntity;

@Database(
    entities = {
        MediaAssetEntity.class,
        AiEventEntity.class,
        AiEventSnapshotEntity.class,
        IntegrityLinkLogEntity.class,
        SyncQueueEntity.class
    },
    version = 5,
    exportSchema = false
)
public abstract class ForensicsDatabase extends RoomDatabase {

    private static final String DB_NAME = "digital_forensics.db";
    private static volatile ForensicsDatabase instance;

    public abstract MediaAssetDao mediaAssetDao();

    public abstract AiEventDao aiEventDao();

    public abstract AiEventSnapshotDao aiEventSnapshotDao();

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
