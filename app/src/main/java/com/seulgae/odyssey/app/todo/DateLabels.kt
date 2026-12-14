package com.seulgae.odyssey.app.todo

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Locale

/** D-day 배지의 강조 단계. */
enum class Tone { NORMAL, WARNING, DANGER }

/** D-day 배지 문구와 강조 단계. */
data class DDay(val label: String, val tone: Tone)

/** 화면에 보여 줄 날짜 문구 규칙. */
object DateLabels {
    private val time = DateTimeFormatter.ofPattern("HH:mm", Locale.KOREAN)
    private val older = DateTimeFormatter.ofPattern("M월 d일 (E) HH:mm", Locale.KOREAN)

    /** 마감일이 없으면 null. 3일 이내(오늘 포함)는 주의, 지난 마감은 위험. */
    fun dDay(due: LocalDate?, today: LocalDate): DDay? {
        if (due == null) return null
        val days = ChronoUnit.DAYS.between(today, due)
        return when {
            days == 0L -> DDay("D-day", Tone.WARNING)
            days in 1..3 -> DDay("D-$days", Tone.WARNING)
            days > 3 -> DDay("D-$days", Tone.NORMAL)
            else -> DDay("D+${-days}", Tone.DANGER)
        }
    }

    /** 완료 시각 문구. 오늘·어제는 짧게, 그 전은 날짜와 요일까지 보여 준다. */
    fun doneAt(at: Instant, today: LocalDate, zone: ZoneId): String {
        val local = at.atZone(zone)
        return when (local.toLocalDate()) {
            today -> "오늘 ${local.format(time)}"
            today.minusDays(1) -> "어제 ${local.format(time)}"
            else -> local.format(older)
        }
    }
}
