package com.seulgae.odyssey.app.reward

import java.time.LocalDate
import java.time.YearMonth
import java.util.Locale

/** 월 한도. 서버와 같은 값으로 고정이며 설정으로 바꿀 수 없다. */
const val MONTHLY_LIMIT = 250_000

/** 이 달부터 적용되는 적립 규칙. N건 완료마다 X원을 적립한다(월 한도는 [MONTHLY_LIMIT]로 고정). */
data class RewardSetting(
    val effectiveMonth: YearMonth,
    val completionsPerReward: Int,
    val rewardAmount: Int,
)

/** 사용 기록의 종류. [PREVIOUS]는 화면에서 "이전 사용액"으로 보인다. */
enum class SpendKind { SPEND, PREVIOUS }

/** 사용 기록 한 건. */
data class Spend(
    val id: Long,
    val amount: Int,
    val spentOn: LocalDate,
    val memo: String?,
    val kind: SpendKind = SpendKind.SPEND,
)

/** 한 달 치 적립 요약. 화면이 그리는 값이다. */
data class RewardSummary(
    val month: YearMonth,
    val isCurrentMonth: Boolean,
    val setting: RewardSetting,
    val completed: Int,
    val earned: Int,
    /** [SpendKind.SPEND] 기록의 합. */
    val spent: Int,
    /** [SpendKind.PREVIOUS] 기록의 합. */
    val previousSpent: Int,
    /** 월 한도에서 이전 사용액과 사용을 뺀 나머지. 음수가 되지 않는다. */
    val budgetRemaining: Int,
    /** 남은 금액 = max(0, min(적립 − 사용, 월 한도 잔여)). 완료 해제로 적립이 사용보다 적어져도 음수가 되지 않는다. */
    val available: Int,
    val toNextReward: Int,
    val progress: Float,
    val spends: List<Spend>,
)

/** `25,000원` 형식으로 금액을 적는다. */
fun formatWon(amount: Int): String = String.format(Locale.KOREA, "%,d원", amount)
