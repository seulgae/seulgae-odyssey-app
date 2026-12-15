package com.seulgae.odyssey.app.reward

import java.time.Instant
import java.time.YearMonth
import java.time.ZoneId

/** 적립 계산 규칙. 안드로이드에 의존하지 않는 순수 함수 모음이다. */
object RewardCalculator {

    /** [month] 이하에서 가장 최근에 적용을 시작한 설정. 없으면 null. */
    fun settingFor(month: YearMonth, settings: List<RewardSetting>): RewardSetting? =
        settings.filter { it.effectiveMonth <= month }.maxByOrNull { it.effectiveMonth }

    /** 거슬러 볼 수 있는 가장 이른 달 = 가장 먼저 설정한 달. 설정이 없으면 null. */
    fun firstBrowsableMonth(settings: List<RewardSetting>): YearMonth? =
        settings.minOfOrNull { it.effectiveMonth }

    /**
     * [month] 한 달의 적립 요약. 완료 건수는 [completedAts] 중 [zone] 기준으로 그 달에 속한 것만 센다.
     * 적립 = min(월 한도, ⌊완료 건수 / N⌋ × X), 한도 잔여 = max(0, 월 한도 − 이전 사용액 − 사용),
     * 남은 금액 = max(0, min(적립 − 사용, 한도 잔여)). 서버와 같은 식이다.
     */
    fun summarize(
        month: YearMonth,
        current: YearMonth,
        setting: RewardSetting,
        completedAts: List<Instant>,
        spends: List<Spend>,
        zone: ZoneId,
    ): RewardSummary {
        val n = setting.completionsPerReward
        val completed = completedAts.count { YearMonth.from(it.atZone(zone)) == month }
        val earned = minOf(
            MONTHLY_LIMIT.toLong(),
            (completed / n).toLong() * setting.rewardAmount,
        ).toInt()
        val spentLong = spends.filter { it.kind == SpendKind.SPEND }.sumOf { it.amount.toLong() }
        val previousLong = spends.filter { it.kind == SpendKind.PREVIOUS }.sumOf { it.amount.toLong() }
        val budgetRemaining = maxOf(0L, MONTHLY_LIMIT - previousLong - spentLong)
        val available = maxOf(0L, minOf(earned - spentLong, budgetRemaining))
        val remainder = completed % n
        return RewardSummary(
            month = month,
            isCurrentMonth = month == current,
            setting = setting,
            completed = completed,
            earned = earned,
            spent = spentLong.coerceAtMost(Int.MAX_VALUE.toLong()).toInt(),
            previousSpent = previousLong.coerceAtMost(Int.MAX_VALUE.toLong()).toInt(),
            budgetRemaining = budgetRemaining.toInt(),
            available = available.toInt(),
            toNextReward = n - remainder,
            progress = remainder.toFloat() / n,
            spends = spends.sortedWith(compareByDescending<Spend> { it.spentOn }.thenByDescending { it.id }),
        )
    }
}
