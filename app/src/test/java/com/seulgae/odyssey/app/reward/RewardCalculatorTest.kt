package com.seulgae.odyssey.app.reward

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId

class RewardCalculatorTest {
    private val zone = ZoneId.of("Asia/Seoul")
    private val dec = YearMonth.of(2026, 12)
    private val nov = YearMonth.of(2026, 11)
    private val setting = RewardSetting(dec, 100_000, 3, 5_000)

    private fun inDec(count: Int): List<Instant> =
        List(count) { Instant.parse("2026-12-10T03:00:00Z") }

    private fun summarize(count: Int, spends: List<Spend> = emptyList(), s: RewardSetting = setting) =
        RewardCalculator.summarize(dec, dec, s, inDec(count), spends, zone)

    @Test
    fun `완료 15건이면 25000원 적립되고 사용을 뺀 남은 금액이 나온다`() {
        val r = summarize(15, listOf(Spend(1, 10_000, LocalDate.of(2026, 12, 5), null)))
        assertEquals(25_000, r.earned)
        assertEquals(10_000, r.spent)
        assertEquals(15_000, r.available)
        assertEquals(3, r.toNextReward)
        assertEquals(0f, r.progress, 0.0001f)
        assertTrue(r.isCurrentMonth)
    }

    @Test
    fun `완료 16건이면 다음 적립까지 2건 진행률 3분의 1`() {
        val r = summarize(16)
        assertEquals(2, r.toNextReward)
        assertEquals(1f / 3f, r.progress, 0.0001f)
    }

    @Test
    fun `적립은 월 한도를 넘지 않는다`() = assertEquals(100_000, summarize(70).earned)

    @Test
    fun `N건 미만이면 적립 0`() {
        val r = summarize(2)
        assertEquals(0, r.earned)
        assertEquals(1, r.toNextReward)
    }

    @Test
    fun `월 경계는 기기 시간대 기준이다`() {
        val times = listOf(
            Instant.parse("2026-11-30T14:59:00Z"), // 11-30 23:59 KST
            Instant.parse("2026-11-30T15:00:00Z"), // 12-01 00:00 KST
        )
        val novSetting = setting.copy(effectiveMonth = nov)
        assertEquals(1, RewardCalculator.summarize(nov, dec, novSetting, times, emptyList(), zone).completed)
        val decSummary = RewardCalculator.summarize(dec, dec, setting, times, emptyList(), zone)
        assertEquals(1, decSummary.completed)
        assertFalse(RewardCalculator.summarize(nov, dec, novSetting, times, emptyList(), zone).isCurrentMonth)
    }

    @Test
    fun `완료가 줄어 적립이 사용보다 적어도 남은 금액은 0이다`() {
        val r = summarize(12, listOf(Spend(1, 25_000, LocalDate.of(2026, 12, 5), null)))
        assertEquals(20_000, r.earned)
        assertEquals(0, r.available)
    }

    @Test
    fun `사용 목록은 날짜 최신순 그다음 id 최신순`() {
        val a = Spend(1, 100, LocalDate.of(2026, 12, 5), null)
        val b = Spend(2, 100, LocalDate.of(2026, 12, 9), null)
        val c = Spend(3, 100, LocalDate.of(2026, 12, 5), null)
        assertEquals(listOf(2L, 3L, 1L), summarize(15, listOf(a, b, c)).spends.map { it.id })
    }

    @Test
    fun `settingFor는 그 달 이하에서 가장 최근 설정을 고른다`() {
        val s9 = RewardSetting(YearMonth.of(2026, 9), 50_000, 4, 1_000)
        val s12 = setting
        val all = listOf(s12, s9)
        assertNull(RewardCalculator.settingFor(YearMonth.of(2026, 8), all))
        assertEquals(s9, RewardCalculator.settingFor(nov, all))
        assertEquals(s12, RewardCalculator.settingFor(dec, all))
        assertEquals(s12, RewardCalculator.settingFor(YearMonth.of(2027, 1), all))
    }

    @Test
    fun `firstBrowsableMonth는 가장 이른 적용 월`() {
        assertNull(RewardCalculator.firstBrowsableMonth(emptyList()))
        val s9 = RewardSetting(YearMonth.of(2026, 9), 50_000, 4, 1_000)
        assertEquals(YearMonth.of(2026, 9), RewardCalculator.firstBrowsableMonth(listOf(setting, s9)))
    }
}
