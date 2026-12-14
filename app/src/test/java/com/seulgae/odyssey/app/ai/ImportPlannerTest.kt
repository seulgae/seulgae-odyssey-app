package com.seulgae.odyssey.app.ai

import com.seulgae.odyssey.app.todo.Priority
import com.seulgae.odyssey.app.todo.Todo
import com.seulgae.odyssey.app.todo.data.TodoDraft
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.fail
import org.junit.Test
import java.time.Instant
import java.time.LocalDate

class ImportPlannerTest {
    private fun todo(
        id: Long,
        title: String,
        completed: Boolean = false,
        due: LocalDate? = null,
        priority: Priority = Priority.MEDIUM,
        memo: String? = null,
    ) = Todo(
        id = id, title = title, memo = memo, dueDate = due, priority = priority,
        completed = completed, completedAt = null, held = false, holdReason = null, heldAt = null,
        completionNote = null, aiFeedback = null, aiFeedbackAt = null,
        createdAt = Instant.EPOCH, updatedAt = Instant.EPOCH,
    )

    private fun json(vararg items: String) = """{"version":1,"todos":[${items.joinToString(",")}]}"""

    private fun errorsOf(raw: String, existing: List<Todo> = emptyList()): List<String> = try {
        ImportPlanner.plan(raw, existing)
        fail("예외가 나야 해요")
        emptyList()
    } catch (e: PasteException) {
        e.errors
    }

    @Test
    fun 새_제목은_CREATE이고_기본값이_채워진다() {
        val rows = ImportPlanner.plan(json("""{"title":"  이력서 수정 ","dueDate":"2026-11-30"}"""), emptyList())
        val row = rows.single()
        assertEquals(RowKind.CREATE, row.kind)
        assertEquals("이력서 수정", row.title)
        assertEquals(TodoDraft("이력서 수정", null, LocalDate.of(2026, 11, 30), Priority.MEDIUM), row.draft)
        assertEquals(false, row.completed)
        assertNull(row.targetId)
        assertEquals(emptyList<FieldChange>(), row.changes)
    }

    @Test
    fun CREATE에서_completed_true를_읽는다() {
        val row = ImportPlanner.plan(json("""{"title":"README 정리","completed":true,"priority":"high"}"""), emptyList()).single()
        assertEquals(true, row.completed)
        assertEquals(Priority.HIGH, row.draft.priority)
    }

    @Test
    fun 같은_제목의_미완료는_UPDATE이고_바뀐_필드만_changes에_담긴다() {
        val existing = listOf(todo(5, "이력서 수정", due = LocalDate.of(2026, 11, 28), memo = "초안"))
        val row = ImportPlanner.plan(
            json("""{"title":" 이력서 수정 ","dueDate":"2026-11-30","priority":"HIGH"}"""), existing,
        ).single()
        assertEquals(RowKind.UPDATE, row.kind)
        assertEquals(5L, row.targetId)
        assertEquals("이력서 수정", row.title)
        assertEquals(
            listOf(
                FieldChange("dueDate", "2026-11-28", "2026-11-30"),
                FieldChange("priority", "MEDIUM", "HIGH"),
            ),
            row.changes,
        )
        // null 값(memo)은 기존 유지
        assertEquals("초안", row.draft.memo)
    }

    @Test
    fun 제목_비교는_공백_trim과_대소문자를_무시한다() {
        val existing = listOf(todo(1, "README Update"))
        val row = ImportPlanner.plan(json("""{"title":"  readme update","completed":true}"""), existing).single()
        assertEquals(RowKind.UPDATE, row.kind)
        assertEquals("README Update", row.title)
        assertEquals(listOf(FieldChange("completed", "false", "true")), row.changes)
        assertEquals(true, row.completed)
    }

    @Test
    fun 바뀐_게_없으면_UNCHANGED() {
        val existing = listOf(todo(1, "A", due = LocalDate.of(2026, 12, 1), priority = Priority.HIGH, memo = "m"))
        val row = ImportPlanner.plan(
            json("""{"title":"A","dueDate":"2026-12-01","priority":"HIGH","memo":"m","completed":false}"""), existing,
        ).single()
        assertEquals(RowKind.UNCHANGED, row.kind)
        assertEquals(emptyList<FieldChange>(), row.changes)
    }

    @Test
    fun 값을_안_주면_기존_값을_유지한다() {
        val existing = listOf(todo(1, "A", due = LocalDate.of(2026, 12, 1), priority = Priority.LOW, memo = "m"))
        val row = ImportPlanner.plan(json("""{"title":"A"}"""), existing).single()
        assertEquals(RowKind.UNCHANGED, row.kind)
        assertEquals(TodoDraft("A", "m", LocalDate.of(2026, 12, 1), Priority.LOW), row.draft)
    }

    @Test
    fun memo가_바뀌면_before_after에_null이_들어간다() {
        val existing = listOf(todo(1, "A"))
        val row = ImportPlanner.plan(json("""{"title":"A","memo":"새 메모"}"""), existing).single()
        assertEquals(listOf(FieldChange("memo", null, "새 메모")), row.changes)
    }

    @Test
    fun 완료된_같은_제목만_있으면_CREATE() {
        val existing = listOf(todo(1, "A", completed = true))
        val row = ImportPlanner.plan(json("""{"title":"A"}"""), existing).single()
        assertEquals(RowKind.CREATE, row.kind)
        assertNull(row.targetId)
    }

    @Test
    fun 완료된_것과_미완료가_섞이면_미완료를_고른다() {
        val existing = listOf(todo(1, "A", completed = true), todo(2, "A"))
        assertEquals(2L, ImportPlanner.plan(json("""{"title":"A"}"""), existing).single().targetId)
    }

    @Test
    fun 오류는_모두_모아서_알려준다() {
        val long = "가".repeat(201)
        val memo = "나".repeat(2001)
        assertEquals(listOf("할 일 #1: title이 필요합니다"), errorsOf(json("""{"dueDate":"2026-12-01"}""")))
        assertEquals(listOf("할 일 #1: title이 필요합니다"), errorsOf(json("""{"title":"  "}""")))
        assertEquals(
            listOf("할 일 #2: title은 200자 이하여야 합니다"),
            errorsOf(json("""{"title":"ok"}""", """{"title":"$long"}""")),
        )
        assertEquals(
            listOf("할 일 #1: dueDate는 YYYY-MM-DD 형식이어야 합니다"),
            errorsOf(json("""{"title":"a","dueDate":"2026-13-45"}""")),
        )
        assertEquals(
            listOf("할 일 #1: priority는 LOW, MEDIUM, HIGH 중 하나여야 합니다"),
            errorsOf(json("""{"title":"a","priority":"URGENT"}""")),
        )
        assertEquals(
            listOf("할 일 #1: memo는 2000자 이하여야 합니다"),
            errorsOf(json("""{"title":"a","memo":"$memo"}""")),
        )
        assertEquals(
            listOf("할 일 #3: 같은 title 이 두 번 나옵니다: 이력서 수정"),
            errorsOf(json("""{"title":"이력서 수정"}""", """{"title":"b"}""", """{"title":" 이력서 수정 "}""")),
        )
        assertEquals(
            listOf("할 일 #1: title이 필요합니다", "할 일 #2: priority는 LOW, MEDIUM, HIGH 중 하나여야 합니다"),
            errorsOf(json("""{}""", """{"title":"b","priority":"x"}""")),
        )
    }

    @Test
    fun 구조_오류() {
        assertEquals(listOf("todos 배열이 필요합니다"), errorsOf("""{"version":1}"""))
        assertEquals(listOf("todos 배열이 필요합니다"), errorsOf("""{"todos":"x"}"""))
        assertEquals(listOf("todos가 비어 있습니다"), errorsOf("""{"todos":[]}"""))
        assertEquals(
            listOf("JSON을 찾을 수 없습니다. AI 답변의 ```json 블록을 그대로 붙여넣어 주세요"),
            errorsOf("그냥 글"),
        )
        assertEquals(listOf("JSON 형식 오류 (쉼표·따옴표·괄호를 확인하세요)"), errorsOf("""{"todos":[}"""))
    }

    @Test
    fun 설명문과_json_블록이_섞여도_읽는다() {
        val raw = "네, 정리했어요.\r\n```json\r\n${json("""{"title":"A"}""")}\r\n```\r\n끝"
        assertEquals(RowKind.CREATE, ImportPlanner.plan(raw, emptyList()).single().kind)
    }
}
