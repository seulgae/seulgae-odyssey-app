package com.seulgae.odyssey.app.todo.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Transaction
import com.seulgae.odyssey.app.sync.data.SyncDeletionEntity
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface TodoDao {
    @Query("SELECT * FROM todos ORDER BY id")
    fun observeAll(): Flow<List<TodoEntity>>

    @Query("SELECT * FROM todos ORDER BY id")
    suspend fun all(): List<TodoEntity>

    @Query("SELECT * FROM todos WHERE id = :id")
    suspend fun get(id: Long): TodoEntity?

    @Insert
    suspend fun insert(entity: TodoEntity): Long

    /** 불러오기용. id를 그대로 보존해 넣는다. */
    @Insert
    suspend fun insertAll(entities: List<TodoEntity>)

    @Update
    suspend fun update(entity: TodoEntity)

    @Query("DELETE FROM todos")
    suspend fun clear()

    /** 계정이 바뀌어 서버 번호가 더는 맞지 않을 때 모두 비운다. */
    @Query("UPDATE todos SET serverId = NULL")
    suspend fun clearServerIds()

    @Query("DELETE FROM todos WHERE id IN (:ids)")
    suspend fun deleteByIds(ids: Collection<Long>)

    /** 서버와 짝이 있는 할 일. */
    @Query("SELECT * FROM todos WHERE serverId IS NOT NULL ORDER BY id")
    suspend fun todosWithServer(): List<TodoEntity>

    /** [ids] 중 서버 번호가 있는 행의 서버 번호. */
    @Query("SELECT serverId FROM todos WHERE id IN (:ids) AND serverId IS NOT NULL")
    suspend fun serverIdsOf(ids: Collection<Long>): List<Long>

    @Insert
    suspend fun insertDeletions(entities: List<SyncDeletionEntity>)

    /** 지우면서, 서버 번호가 있던 행은 같은 트랜잭션에서 삭제 기록을 남긴다. */
    @Transaction
    suspend fun deleteRecording(ids: Collection<Long>) {
        val serverIds = serverIdsOf(ids)
        deleteByIds(ids)
        if (serverIds.isNotEmpty()) insertDeletions(serverIds.map { SyncDeletionEntity(kind = SyncDeletionEntity.TODO, serverId = it) })
    }
}
