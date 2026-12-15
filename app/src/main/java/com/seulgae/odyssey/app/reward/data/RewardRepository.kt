package com.seulgae.odyssey.app.reward.data

import com.seulgae.odyssey.app.reward.MONTHLY_LIMIT
import com.seulgae.odyssey.app.reward.RewardSetting
import com.seulgae.odyssey.app.reward.Spend
import com.seulgae.odyssey.app.reward.SpendKind
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.time.Clock
import java.time.LocalDate
import java.time.YearMonth

/**
 * 적립 설정과 사용 기록 저장소. "오늘·이번 달"은 [clock]에서 구한다.
 * 검증에 실패하면 사용자에게 보여 줄 문구를 담은 [IllegalArgumentException]을 던진다.
 */
class RewardRepository(
    private val dao: RewardDao,
    private val clock: Clock,
) {
    fun observeSettings(): Flow<List<RewardSetting>> =
        dao.observeSettings().map { list -> list.map { it.toSetting() } }

    /** 이번 달부터 적용되는 설정을 저장한다. 이번 달 설정이 이미 있으면 덮어쓴다. */
    suspend fun saveSetting(completionsPerReward: Int, rewardAmount: Int) {
        require(completionsPerReward in 1..100) { "적립 건수는 1~100 사이여야 해요" }
        require(rewardAmount in 1..MONTHLY_LIMIT) { "적립 금액은 1원 이상, 월 한도 이하여야 해요" }
        dao.upsertSetting(
            RewardSettingEntity(YearMonth.now(clock).toString(), MONTHLY_LIMIT, completionsPerReward, rewardAmount),
        )
    }

    /** [month] 한 달의 사용 기록. 날짜 최신순, 같으면 id 최신순. */
    fun observeSpends(month: YearMonth): Flow<List<Spend>> =
        dao.observeSpends(month.atDay(1), month.atEndOfMonth()).map { list -> list.map { it.toSpend() } }

    /** 사용 기록을 더한다. [available]은 호출한 화면이 보고 있는 그 달의 남은 금액이다. */
    suspend fun addSpend(amount: Int, spentOn: LocalDate, memo: String?, available: Int) {
        require(amount >= 1) { "금액은 1원 이상이어야 해요" }
        checkDate(spentOn, YearMonth.from(spentOn))
        val cleanMemo = cleanMemo(memo)
        require(amount <= available) { OVER_AVAILABLE }
        dao.insertSpend(SpendEntity(amount = amount, spentOn = spentOn, memo = cleanMemo, createdAt = clock.instant()))
    }

    /**
     * 사용 기록을 고친다. 날짜는 원래 기록이 속한 달 안이어야 하고,
     * 금액은 늘어난 만큼만 안이어야 한다(줄이는 수정은 언제나 된다). 일반 사용 기록은 [available],
     * 이전 사용액은 서버와 같이 월 한도 잔여 [budgetRemaining]을 기준으로 한다.
     */
    suspend fun updateSpend(id: Long, amount: Int, spentOn: LocalDate, memo: String?, available: Int, budgetRemaining: Int) {
        val old = dao.getSpend(id) ?: throw IllegalStateException("사용 기록을 찾을 수 없어요")
        require(amount >= 1) { "금액은 1원 이상이어야 해요" }
        checkDate(spentOn, YearMonth.from(old.spentOn))
        val cleanMemo = cleanMemo(memo)
        val room = if (old.kind == SpendKind.PREVIOUS) budgetRemaining else available
        require(amount.toLong() - old.amount <= room) { OVER_AVAILABLE }
        dao.updateSpend(old.copy(amount = amount, spentOn = spentOn, memo = cleanMemo))
    }

    /** 서버와 짝이 있던 기록이면 삭제 기록도 남긴다. */
    suspend fun deleteSpend(id: Long) = dao.deleteSpendRecording(id)

    private fun checkDate(spentOn: LocalDate, month: YearMonth) {
        require(YearMonth.from(spentOn) == month && !spentOn.isAfter(LocalDate.now(clock))) {
            "사용한 날을 확인해 주세요"
        }
    }

    private fun cleanMemo(memo: String?): String? {
        val trimmed = memo?.trim()?.takeIf { it.isNotEmpty() }
        require(trimmed == null || trimmed.length <= MEMO_MAX) { "메모는 ${MEMO_MAX}자 이하로 적어 주세요" }
        return trimmed
    }

    companion object {
        const val MEMO_MAX = 200
        private const val OVER_AVAILABLE = "남은 금액 안에서만 기록할 수 있어요"
    }
}
