package com.seulgae.odyssey.app.todo

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.TemporalAdjusters

/** 기간 보기 종류. */
enum class PeriodView { ALL, WEEK, MONTH }

/** 양 끝날을 포함하는 날짜 범위. */
data class Period(val start: LocalDate, val end: LocalDate)

/** 할 일 목록에 적용하는 날짜·정렬·개수 규칙. */
object TodoRules {
    /** 오늘 마감이거나(완료 포함), 마감이 지났는데 아직 끝내지 못한 할 일. */
    fun todayList(todos: List<Todo>, today: LocalDate): List<Todo> = todos.filter {
        val due = it.dueDate ?: return@filter false
        due == today || (due.isBefore(today) && !it.completed)
    }

    /** [anchor]가 속한 주(월~일) 또는 달에서 [offset]만큼 옮긴 기간. ALL 이면 null. */
    fun periodOf(anchor: LocalDate, view: PeriodView, offset: Int = 0): Period? = when (view) {
        PeriodView.ALL -> null
        PeriodView.WEEK -> {
            val start = anchor
                .with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
                .plusWeeks(offset.toLong())
            Period(start, start.plusDays(6))
        }
        PeriodView.MONTH -> {
            val first = anchor.withDayOfMonth(1).plusMonths(offset.toLong())
            Period(first, first.with(TemporalAdjusters.lastDayOfMonth()))
        }
    }

    /** 기간이 있으면 마감일이 기간 안(경계 포함)인 것만, 없으면 전부 돌려준다. */
    fun inPeriod(todos: List<Todo>, period: Period?): List<Todo> {
        if (period == null) return todos
        return todos.filter {
            val due = it.dueDate ?: return@filter false
            !due.isBefore(period.start) && !due.isAfter(period.end)
        }
    }

    /** 미완료 먼저, 마감일 오름차순(없으면 뒤), 같으면 id 오름차순. */
    fun sorted(todos: List<Todo>): List<Todo> = todos.sortedWith(
        compareBy<Todo> { it.completed }
            .thenBy { it.dueDate == null }
            .thenBy { it.dueDate }
            .thenBy { it.id },
    )

    /** 필터마다 해당하는 할 일 개수. */
    fun counts(todos: List<Todo>, today: LocalDate, zone: ZoneId): Map<TodoFilter, Int> =
        TodoFilter.entries.associateWith { filter ->
            todos.count { filter.matches(it, today, zone) }
        }
}
