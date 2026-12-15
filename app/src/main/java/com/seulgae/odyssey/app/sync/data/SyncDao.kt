package com.seulgae.odyssey.app.sync.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query

@Dao
interface SyncDao {
    @Query("SELECT * FROM sync_deletions ORDER BY id")
    suspend fun all(): List<SyncDeletionEntity>

    @Insert
    suspend fun insertAll(entities: List<SyncDeletionEntity>)

    @Query("DELETE FROM sync_deletions WHERE id IN (:ids)")
    suspend fun deleteByIds(ids: Collection<Long>)

    @Query("DELETE FROM sync_deletions")
    suspend fun clear()
}
