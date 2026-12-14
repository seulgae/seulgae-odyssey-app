package com.seulgae.odyssey.app.reward.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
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
}
