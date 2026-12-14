package com.seulgae.odyssey.app.notify

import com.seulgae.odyssey.app.todo.Priority
import com.seulgae.odyssey.app.todo.Todo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.Instant
import java.time.LocalDate

class DailySummaryTest {
    private val today = LocalDate.of(2026, 12, 14)

    private fun todo(due: LocalDate?, completed: Boolean = false, held: Boolean = false) = Todo(
        id = 0, title = "t", memo = null, dueDate = due, priority = Priority.MEDIUM,
        completed = completed, completedAt = null, held = held, holdReason = null, heldAt = null,
        completionNote = null, aiFeedback = null, aiFeedbackAt = null,
        createdAt = Instant.EPOCH, updatedAt = Instant.EPOCH,
    )

    private fun todays(n: Int) = List(n) { todo(today) }
    private fun overdue(n: Int) = List(n) { todo(today.minusDays(1)) }

    @Test
    fun `오늘과 밀린 할 일이 둘 다 있으면 둘 다 보여 준다`() {
        val s = DailySummary.build(todays(3) + overdue(1), today)
        assertEquals(SummaryText("오늘의 할 일", "오늘 할 일 3개, 밀린 할 일 1개"), s)
    }

    @Test
    fun `밀린 것이 없으면 오늘 할 일만 보여 준다`() {
        assertEquals("오늘 할 일 2개", DailySummary.build(todays(2), today)?.body)
    }

    @Test
    fun `오늘 할 일이 없으면 밀린 할 일만 보여 준다`() {
        assertEquals("밀린 할 일 1개", DailySummary.build(overdue(1), today)?.body)
    }

    @Test
    fun `완료된 할 일은 세지 않는다`() {
        val list = listOf(todo(today, completed = true), todo(today.minusDays(2), completed = true))
        assertNull(DailySummary.build(list, today))
    }

    @Test
    fun `보류 중인 미완료 할 일도 센다`() {
        assertEquals("오늘 할 일 1개", DailySummary.build(listOf(todo(today, held = true)), today)?.body)
    }

    @Test
    fun `마감 없는 할 일과 앞으로의 할 일은 세지 않고 둘 다 0이면 null이다`() {
        val list = listOf(todo(null), todo(today.plusDays(1)))
        assertNull(DailySummary.build(list, today))
        assertNull(DailySummary.build(emptyList(), today))
    }
}
