package com.seulgae.odyssey.app.todo

import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** 기준일 2026-12-14(월), 시간대 Asia/Seoul. */
class TodoRulesTest {
    private val zone = ZoneId.of("Asia/Seoul")
    private val today = LocalDate.of(2026, 12, 14)
    private val now = Instant.parse("2026-12-14T00:00:00Z")

    private fun kst(y: Int, m: Int, d: Int, h: Int, min: Int): Instant =
        LocalDateTime.of(y, m, d, h, min).atZone(zone).toInstant()

    private fun todo(
        id: Long = 1,
        due: LocalDate? = null,
        completed: Boolean = false,
        completedAt: Instant? = null,
        held: Boolean = false,
    ) = Todo(
        id = id, title = "t$id", memo = null, dueDate = due, priority = Priority.MEDIUM,
        completed = completed, completedAt = completedAt, held = held, holdReason = null,
        heldAt = null, completionNote = null, aiFeedback = null, aiFeedbackAt = null,
        createdAt = now, updatedAt = now,
    )

    private fun ids(list: List<Todo>) = list.map { it.id }

    @Test
    fun 오늘_목록은_오늘_마감과_밀린_미완료만_담는다() {
        val list = listOf(
            todo(1, today, completed = true),
            todo(2, today.minusDays(1)),
            todo(3, today.minusDays(1), completed = true),
            todo(4, today.plusDays(1)),
            todo(5, null),
            todo(6, today),
        )
        assertEquals(listOf(1L, 2L, 6L), ids(TodoRules.todayList(list, today)))
    }

    @Test
    fun 필터는_상태별로_맞춘다() {
        val open = todo(1)
        val held = todo(2, held = true)
        val doneToday = todo(3, completed = true, completedAt = kst(2026, 12, 14, 0, 0))
        val doneYesterday = todo(4, due = today, completed = true, completedAt = kst(2026, 12, 13, 23, 59))
        val doneNoTime = todo(5, completed = true, completedAt = null)
        val all = listOf(open, held, doneToday, doneYesterday, doneNoTime)
        fun f(filter: TodoFilter) = ids(all.filter { filter.matches(it, today, zone) })
        assertEquals(listOf(1L), f(TodoFilter.OPEN))
        assertEquals(listOf(2L), f(TodoFilter.HELD))
        assertEquals(listOf(3L), f(TodoFilter.DONE_TODAY))
        assertEquals(listOf(3L, 4L, 5L), f(TodoFilter.DONE))
        assertEquals(listOf(1L, 2L, 3L, 4L, 5L), f(TodoFilter.ALL))
    }

    @Test
    fun 주간_기간은_월요일부터_일요일이다() {
        val anchor = LocalDate.of(2026, 12, 17)
        assertEquals(
            Period(LocalDate.of(2026, 12, 14), LocalDate.of(2026, 12, 20)),
            TodoRules.periodOf(anchor, PeriodView.WEEK),
        )
        assertEquals(
            Period(LocalDate.of(2026, 12, 7), LocalDate.of(2026, 12, 13)),
            TodoRules.periodOf(anchor, PeriodView.WEEK, -1),
        )
    }

    @Test
    fun 월간_기간은_달의_처음부터_끝이다() {
        val anchor = LocalDate.of(2026, 12, 17)
        assertEquals(
            Period(LocalDate.of(2026, 12, 1), LocalDate.of(2026, 12, 31)),
            TodoRules.periodOf(anchor, PeriodView.MONTH),
        )
        assertEquals(
            Period(LocalDate.of(2027, 1, 1), LocalDate.of(2027, 1, 31)),
            TodoRules.periodOf(anchor, PeriodView.MONTH, 1),
        )
    }

    @Test
    fun 전체_보기는_기간이_없다() {
        assertNull(TodoRules.periodOf(today, PeriodView.ALL))
    }

    @Test
    fun 기간_필터는_경계일을_포함하고_마감_없는_것을_뺀다() {
        val period = Period(LocalDate.of(2026, 12, 14), LocalDate.of(2026, 12, 20))
        val list = listOf(
            todo(1, LocalDate.of(2026, 12, 13)),
            todo(2, LocalDate.of(2026, 12, 14)),
            todo(3, LocalDate.of(2026, 12, 20)),
            todo(4, LocalDate.of(2026, 12, 21)),
            todo(5, null),
        )
        assertEquals(listOf(2L, 3L), ids(TodoRules.inPeriod(list, period)))
        assertEquals(listOf(1L, 2L, 3L, 4L, 5L), ids(TodoRules.inPeriod(list, null)))
    }

    @Test
    fun 정렬은_미완료_마감일_id_순이고_마감_없음은_뒤다() {
        val list = listOf(
            todo(1, null),
            todo(2, today.plusDays(2), completed = true),
            todo(3, today.plusDays(2)),
            todo(4, today.plusDays(1)),
            todo(5, today.plusDays(2)),
            todo(6, null, completed = true),
        )
        assertEquals(listOf(4L, 3L, 5L, 1L, 2L, 6L), ids(TodoRules.sorted(list)))
    }

    @Test
    fun 필터별_개수를_센다() {
        val list = listOf(
            todo(1),
            todo(2, held = true),
            todo(3, completed = true, completedAt = kst(2026, 12, 14, 9, 0)),
            todo(4, completed = true, completedAt = kst(2026, 12, 10, 9, 0)),
        )
        val counts = TodoRules.counts(list, today, zone)
        assertEquals(1, counts[TodoFilter.OPEN])
        assertEquals(1, counts[TodoFilter.HELD])
        assertEquals(1, counts[TodoFilter.DONE_TODAY])
        assertEquals(2, counts[TodoFilter.DONE])
        assertEquals(4, counts[TodoFilter.ALL])
    }
}
