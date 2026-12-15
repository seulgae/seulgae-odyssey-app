package com.seulgae.odyssey.app.todo.data

import androidx.room.withTransaction
import com.seulgae.odyssey.app.data.AppDatabase
import com.seulgae.odyssey.app.todo.Priority
import com.seulgae.odyssey.app.todo.Todo
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.time.Clock
import java.time.Instant
import java.time.LocalDate

/** 할 일을 만들거나 고칠 때 화면이 넘기는 입력값. */
data class TodoDraft(
    val title: String,
    val memo: String?,
    val dueDate: LocalDate?,
    val priority: Priority,
)

/** 할 일 저장소. 모든 변경은 `updatedAt`을 [clock]의 현재 시각으로 갱신한다. */
class TodoRepository(
    private val dao: TodoDao,
    private val db: AppDatabase,
    private val clock: Clock,
) {
    private fun now(): Instant = clock.instant()

    fun observeAll(): Flow<List<Todo>> = dao.observeAll().map { list -> list.map { it.toTodo() } }

    suspend fun all(): List<Todo> = dao.all().map { it.toTodo() }

    suspend fun get(id: Long): Todo? = dao.get(id)?.toTodo()

    suspend fun create(draft: TodoDraft, completed: Boolean = false): Long {
        val now = now()
        return dao.insert(
            TodoEntity(
                title = draft.title,
                memo = draft.memo,
                dueDate = draft.dueDate,
                priority = draft.priority,
                completed = completed,
                completedAt = if (completed) now else null,
                held = false,
                holdReason = null,
                heldAt = null,
                completionNote = null,
                aiFeedback = null,
                aiFeedbackAt = null,
                createdAt = now,
                updatedAt = now,
            ),
        )
    }

    /** 제목·메모·마감일·중요도만 바꾼다. 없는 id는 무시한다. */
    suspend fun update(id: Long, draft: TodoDraft) = modify(id) {
        it.copy(title = draft.title, memo = draft.memo, dueDate = draft.dueDate, priority = draft.priority)
    }

    /** 완료하면 보류를 풀고 완료 시각을 기록한다. 완료를 해제하면 완료 시각을 지운다. */
    suspend fun setCompleted(id: Long, completed: Boolean) = modify(id) {
        if (completed) {
            it.copy(
                completed = true, completedAt = now(),
                held = false, holdReason = null, heldAt = null,
            )
        } else {
            it.copy(completed = false, completedAt = null)
        }
    }

    /** 보류한다. 완료된 할 일이면 [IllegalStateException], 사유가 공백이면 [IllegalArgumentException]. */
    suspend fun hold(id: Long, reason: String) {
        require(reason.isNotBlank()) { "보류 사유가 비어 있어요" }
        modify(id) {
            check(!it.completed) { "완료된 할 일은 보류할 수 없어요" }
            it.copy(held = true, holdReason = reason, heldAt = now())
        }
    }

    suspend fun release(id: Long) = modify(id) {
        it.copy(held = false, holdReason = null, heldAt = null)
    }

    /** 공백뿐인 내용은 null로 저장한다. */
    suspend fun saveCompletionNote(id: Long, note: String?) = modify(id) {
        it.copy(completionNote = note?.takeIf { text -> text.isNotBlank() })
    }

    /** 여러 건의 AI 피드백을 한 트랜잭션으로 저장한다. */
    suspend fun saveFeedbacks(feedbacks: Map<Long, String>) = transaction {
        val now = now()
        feedbacks.forEach { (id, text) ->
            dao.get(id)?.let { dao.update(it.copy(aiFeedback = text, aiFeedbackAt = now, updatedAt = now)) }
        }
    }

    /** 서버와 짝이 있던 할 일이면 삭제 기록도 남긴다. */
    suspend fun delete(id: Long) = dao.deleteRecording(listOf(id))

    /** API 26~29의 SQL 변수 한도(999)를 넘지 않도록 [DELETE_CHUNK]개씩 나눠 한 트랜잭션으로 지운다. */
    suspend fun deleteAll(ids: Collection<Long>) {
        if (ids.isEmpty()) return
        transaction { ids.chunked(DELETE_CHUNK).forEach { dao.deleteRecording(it) } }
    }

    suspend fun <T> transaction(block: suspend () -> T): T = db.withTransaction(block)

    /** 읽고 고쳐 쓰는 동작을 한 트랜잭션으로 묶는다. 없는 id는 무시한다. */
    private suspend fun modify(id: Long, change: (TodoEntity) -> TodoEntity) = transaction {
        val current = dao.get(id) ?: return@transaction
        dao.update(change(current).copy(updatedAt = now()))
    }

    private companion object {
        const val DELETE_CHUNK = 500
    }
}
