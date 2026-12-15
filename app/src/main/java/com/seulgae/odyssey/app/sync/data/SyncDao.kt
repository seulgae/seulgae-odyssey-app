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

    /** 서버에 알린 삭제 기록만 지운다. 요청을 만든 뒤 새로 생긴 기록은 남는다. */
    @Query("DELETE FROM sync_deletions WHERE kind = :kind AND serverId IN (:serverIds)")
    suspend fun deleteByKindAndServerIds(kind: String, serverIds: Collection<Long>)

    @Query("DELETE FROM sync_deletions")
    suspend fun clear()
}
