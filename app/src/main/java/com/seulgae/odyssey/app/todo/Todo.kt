package com.seulgae.odyssey.app.todo

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/** 할 일의 중요도. */
enum class Priority(val label: String) {
    LOW("낮음"),
    MEDIUM("보통"),
    HIGH("중요"),
}

/** 할 일 한 건. 화면과 규칙이 함께 쓰는 순수 모델이다. */
data class Todo(
    val id: Long,
    val title: String,
    val memo: String?,
    val dueDate: LocalDate?,
    val priority: Priority,
    val completed: Boolean,
    val completedAt: Instant?,
    val held: Boolean,
    val holdReason: String?,
    val heldAt: Instant?,
    val completionNote: String?,
    val aiFeedback: String?,
    val aiFeedbackAt: Instant?,
    val createdAt: Instant,
    val updatedAt: Instant,
)

/** 목록 상단의 상태 필터. */
enum class TodoFilter(val label: String) {
    OPEN("진행 중"),
    HELD("보류"),
    DONE_TODAY("오늘 완료"),
    DONE("완료"),
    ALL("전체");

    /** [todo]가 이 필터에 속하는지 본다. "오늘"은 [today], 완료 시각의 날짜는 [zone]으로 계산한다. */
    fun matches(todo: Todo, today: LocalDate, zone: ZoneId): Boolean = when (this) {
        OPEN -> !todo.completed && !todo.held
        HELD -> !todo.completed && todo.held
        DONE_TODAY -> todo.completed &&
            todo.completedAt?.atZone(zone)?.toLocalDate() == today
        DONE -> todo.completed
        ALL -> true
    }
}
