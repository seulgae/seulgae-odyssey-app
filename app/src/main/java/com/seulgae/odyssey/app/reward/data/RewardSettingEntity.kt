package com.seulgae.odyssey.app.reward.data

import androidx.room.Entity
import androidx.room.PrimaryKey
import com.seulgae.odyssey.app.reward.RewardSetting
import java.time.YearMonth

/** `reward_settings` 테이블의 한 행. 적용 시작 월("YYYY-MM")이 기본키라 같은 달에 다시 저장하면 덮어쓴다. */
@Entity(tableName = "reward_settings")
data class RewardSettingEntity(
    @PrimaryKey val month: String,
    val monthlyLimit: Int,
    val completionsPerReward: Int,
    val rewardAmount: Int,
) {
    fun toSetting() = RewardSetting(YearMonth.parse(month), monthlyLimit, completionsPerReward, rewardAmount)
}
