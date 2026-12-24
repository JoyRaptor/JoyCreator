package oldstore.v3.dao;

import androidx.room.Dao;
import androidx.room.Insert;
import androidx.room.OnConflictStrategy;

import oldstore.v3.entity.SyncQueueEntity;

@Dao
public interface SyncQueueDao {

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    void upsert(SyncQueueEntity entity);
}
