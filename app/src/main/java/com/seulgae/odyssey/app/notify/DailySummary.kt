package com.seulgae.odyssey.app.notify

import com.seulgae.odyssey.app.todo.Todo
import java.time.LocalDate

/** 알림에 보여 줄 제목과 본문. */
data class SummaryText(val title: String, val body: String)

/** 아침 요약 문구를 만드는 순수 규칙. */
object DailySummary {
    /**
     * 오늘 마감인 미완료와 마감이 지난 미완료 개수로 문구를 만든다(보류 중이어도 미완료면 센다).
     * 둘 다 0이면 알림을 띄우지 않도록 null을 돌려준다.
     */
    fun build(todos: List<Todo>, today: LocalDate): SummaryText? {
        val open = todos.filter { !it.completed && it.dueDate != null }
        val todayCount = open.count { it.dueDate == today }
        val overdueCount = open.count { it.dueDate!!.isBefore(today) }
        val parts = buildList {
            if (todayCount > 0) add("오늘 할 일 ${todayCount}개")
            if (overdueCount > 0) add("밀린 할 일 ${overdueCount}개")
        }
        if (parts.isEmpty()) return null
        return SummaryText("오늘의 할 일", parts.joinToString(", "))
    }
}
