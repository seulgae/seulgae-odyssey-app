package com.seulgae.odyssey.app.reward.data

import androidx.room.Entity
import androidx.room.PrimaryKey
import com.seulgae.odyssey.app.reward.Spend
import java.time.Instant
import java.time.LocalDate

/** `reward_spends` 테이블의 한 행. */
@Entity(tableName = "reward_spends")
data class SpendEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val amount: Int,
    val spentOn: LocalDate,
    val memo: String?,
    val createdAt: Instant,
) {
    fun toSpend() = Spend(id, amount, spentOn, memo)
}
