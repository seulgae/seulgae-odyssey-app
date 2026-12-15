package com.seulgae.odyssey.app.todo.data

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import com.seulgae.odyssey.app.todo.Priority
import com.seulgae.odyssey.app.todo.Todo
import java.time.Instant
import java.time.LocalDate

/** `todos` 테이블의 한 행. */
@Entity(tableName = "todos", indices = [Index(value = ["serverId"], unique = true)])
data class TodoEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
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
    /** 운영 서버에서의 번호. 아직 서버와 짝이 없으면 null. */
    val serverId: Long? = null,
) {
    fun toTodo() = Todo(
        id, title, memo, dueDate, priority, completed, completedAt, held, holdReason, heldAt,
        completionNote, aiFeedback, aiFeedbackAt, createdAt, updatedAt,
    )
}
