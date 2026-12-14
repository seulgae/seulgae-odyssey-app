package com.seulgae.odyssey.app.notify

import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.Duration
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime

class SummarySchedulerTest {
    private val zone = ZoneId.of("Asia/Seoul")
    private fun at(h: Int, m: Int = 0, s: Int = 0) =
        ZonedDateTime.of(LocalDate.of(2026, 12, 14), LocalTime.of(h, m, s), zone)

    @Test
    fun `07시에 08시 예약이면 1시간 뒤다`() {
        assertEquals(Duration.ofHours(1), SummaryScheduler.delayUntilNext(at(7), LocalTime.of(8, 0)))
    }

    @Test
    fun `정확히 08시이면 다음 날 같은 시각이라 24시간 뒤다`() {
        assertEquals(Duration.ofHours(24), SummaryScheduler.delayUntilNext(at(8), LocalTime.of(8, 0)))
    }

    @Test
    fun `09시에 08시 예약이면 23시간 뒤다`() {
        assertEquals(Duration.ofHours(23), SummaryScheduler.delayUntilNext(at(9), LocalTime.of(8, 0)))
    }

    @Test
    fun `초 단위가 남아 있어도 정각 기준으로 계산한다`() {
        assertEquals(
            Duration.ofMinutes(29).plusSeconds(30),
            SummaryScheduler.delayUntilNext(at(7, 30, 30), LocalTime.of(8, 0)),
        )
    }
}
