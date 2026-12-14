package com.seulgae.odyssey.app.todo

import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class DateLabelsTest {
    private val zone = ZoneId.of("Asia/Seoul")
    private val today = LocalDate.of(2026, 12, 14)

    private fun at(y: Int, m: Int, d: Int, h: Int, min: Int) =
        LocalDateTime.of(y, m, d, h, min).atZone(zone).toInstant()

    @Test
    fun 마감일이_없으면_디데이도_없다() {
        assertNull(DateLabels.dDay(null, today))
    }

    @Test
    fun 오늘은_D_day_주의다() {
        assertEquals(DDay("D-day", Tone.WARNING), DateLabels.dDay(today, today))
    }

    @Test
    fun 사흘_뒤까지는_주의다() {
        assertEquals(DDay("D-3", Tone.WARNING), DateLabels.dDay(today.plusDays(3), today))
    }

    @Test
    fun 나흘_뒤부터는_보통이다() {
        assertEquals(DDay("D-4", Tone.NORMAL), DateLabels.dDay(today.plusDays(4), today))
    }

    @Test
    fun 지난_마감은_위험이다() {
        assertEquals(DDay("D+2", Tone.DANGER), DateLabels.dDay(today.minusDays(2), today))
    }

    @Test
    fun 오늘_완료는_오늘_시각이다() {
        assertEquals("오늘 14:05", DateLabels.doneAt(at(2026, 12, 14, 14, 5), today, zone))
    }

    @Test
    fun 어제_완료는_어제_시각이다() {
        assertEquals("어제 09:00", DateLabels.doneAt(at(2026, 12, 13, 9, 0), today, zone))
    }

    @Test
    fun 그_전_완료는_날짜와_요일을_보여준다() {
        assertEquals("12월 10일 (목) 18:30", DateLabels.doneAt(at(2026, 12, 10, 18, 30), today, zone))
    }
}
