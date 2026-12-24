package oldstore.v1.dao;

import androidx.room.Dao;
import androidx.room.Insert;
import androidx.room.OnConflictStrategy;

import oldstore.v1.entity.IntegrityLinkLogEntity;

@Dao
public interface IntegrityLinkLogDao {

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    void upsert(IntegrityLinkLogEntity entity);
}
