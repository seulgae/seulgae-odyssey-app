package com.seulgae.odyssey.app.todo.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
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

    @Query("DELETE FROM todos WHERE id IN (:ids)")
    suspend fun deleteByIds(ids: Collection<Long>)
}
