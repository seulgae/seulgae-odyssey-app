package com.seulgae.odyssey.app.reward.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import com.seulgae.odyssey.app.sync.data.SyncDeletionEntity
import kotlinx.coroutines.flow.Flow
import java.time.LocalDate

@Dao
interface RewardDao {
    @Query("SELECT * FROM reward_settings ORDER BY month")
    fun observeSettings(): Flow<List<RewardSettingEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertSetting(entity: RewardSettingEntity)

    /** [from]~[to](양 끝 포함) 사이의 사용 기록. 날짜 최신순, 같으면 id 최신순. */
    @Query("SELECT * FROM reward_spends WHERE spentOn >= :from AND spentOn <= :to ORDER BY spentOn DESC, id DESC")
    fun observeSpends(from: LocalDate, to: LocalDate): Flow<List<SpendEntity>>

    @Query("SELECT * FROM reward_spends WHERE id = :id")
    suspend fun getSpend(id: Long): SpendEntity?

    @Insert
    suspend fun insertSpend(entity: SpendEntity): Long

    @Update
    suspend fun updateSpend(entity: SpendEntity)

    @Query("DELETE FROM reward_spends WHERE id = :id")
    suspend fun deleteSpend(id: Long)

    /** 서버와 짝이 있는 사용 기록. */
    @Query("SELECT * FROM reward_spends WHERE serverId IS NOT NULL ORDER BY id")
    suspend fun spendsWithServer(): List<SpendEntity>

    @Insert
    suspend fun insertDeletion(entity: SyncDeletionEntity)

    /** 지우면서, 서버 번호가 있던 행은 같은 트랜잭션에서 삭제 기록을 남긴다. */
    @Transaction
    suspend fun deleteSpendRecording(id: Long) {
        val serverId = getSpend(id)?.serverId
        deleteSpend(id)
        if (serverId != null) insertDeletion(SyncDeletionEntity(kind = SyncDeletionEntity.SPEND, serverId = serverId))
    }

    @Query("SELECT * FROM reward_settings ORDER BY month")
    suspend fun allSettings(): List<RewardSettingEntity>

    @Query("SELECT * FROM reward_spends ORDER BY id")
    suspend fun allSpends(): List<SpendEntity>

    /** 불러오기용. 먼저 [clearSettings]로 비운 뒤 넣는다. */
    @Insert
    suspend fun insertSettings(entities: List<RewardSettingEntity>)

    /** 불러오기용. id를 그대로 보존해 넣는다. */
    @Insert
    suspend fun insertSpends(entities: List<SpendEntity>)

    @Query("DELETE FROM reward_settings")
    suspend fun clearSettings()

    @Query("DELETE FROM reward_spends")
    suspend fun clearSpends()

    /** 계정이 바뀌어 서버 번호가 더는 맞지 않을 때 모두 비운다. */
    @Query("UPDATE reward_spends SET serverId = NULL")
    suspend fun clearServerIds()
}
