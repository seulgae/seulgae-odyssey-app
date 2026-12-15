package com.seulgae.odyssey.app.reward.data

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import com.seulgae.odyssey.app.reward.Spend
import com.seulgae.odyssey.app.reward.SpendKind
import java.time.Instant
import java.time.LocalDate

/** `reward_spends` 테이블의 한 행. */
@Entity(tableName = "reward_spends", indices = [Index(value = ["serverId"], unique = true)])
data class SpendEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val amount: Int,
    val spentOn: LocalDate,
    val memo: String?,
    val createdAt: Instant,
    /** 운영 서버에서의 번호. 아직 서버와 짝이 없으면 null. */
    val serverId: Long? = null,
    /** 사용 기록 종류. 기존 기록은 모두 [SpendKind.SPEND]. */
    val kind: SpendKind = SpendKind.SPEND,
) {
    fun toSpend() = Spend(id, amount, spentOn, memo, kind)
}
