package com.seulgae.odyssey.app.ai

import com.seulgae.odyssey.app.todo.Priority
import com.seulgae.odyssey.app.todo.Todo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

class FeedbackPromptTest {
    private val zone = ZoneId.of("Asia/Seoul")
    private val today = LocalDate.of(2026, 12, 14)
    private val template = "오늘 {{TODAY}}\n[완료]{{DONE}}[보류]{{HELD}}"

    private fun todo(
        id: Long,
        title: String = "할 일 $id",
        completedAt: String? = null,
        held: Boolean = false,
        holdReason: String? = null,
        memo: String? = null,
        dueDate: LocalDate? = null,
        note: String? = null,
    ) = Todo(
        id = id, title = title, memo = memo, dueDate = dueDate, priority = Priority.MEDIUM,
        completed = completedAt != null,
        completedAt = completedAt?.let { Instant.parse(it) },
        held = held, holdReason = holdReason, heldAt = null, completionNote = note,
        aiFeedback = null, aiFeedbackAt = null,
        createdAt = Instant.EPOCH, updatedAt = Instant.EPOCH,
    )

    // 2026-12-14 14:05 KST
    private val doneToday = "2026-12-14T05:05:00Z"

    @Test
    fun 완료_항목_블록은_웹과_같은_형식이다() {
        val t = todo(7, "이력서 수정", doneToday, dueDate = today, memo = "메모예요")
        val r = FeedbackPrompt.build(template, listOf(t), today, zone)
        val expected = "오늘 2026-12-14\n[완료]" +
            "\n---\n\"todoId\": 7\n할 일: 이력서 수정\n마감일: 2026-12-14\n메모: 메모예요\n완료 시각: 14:05\n완료 내용: (적지 않음)\n" +
            "[보류]\n(보류 중인 할 일이 없다.)\n"
        assertEquals(expected, r.prompt)
        assertEquals(1, r.doneCount)
        assertEquals(0, r.heldCount)
    }

    @Test
    fun 마감일과_메모가_없으면_줄을_생략하고_완료_내용을_넣는다() {
        val t = todo(1, completedAt = doneToday, memo = "  ", note = "다 했어요")
        val p = FeedbackPrompt.build(template, listOf(t), today, zone).prompt
        assertTrue(p.contains("할 일: 할 일 1\n완료 시각: 14:05\n완료 내용: 다 했어요\n"))
    }

    @Test
    fun 보류_항목은_보류_사유_줄을_갖고_완료는_없음_문구가_나온다() {
        val t = todo(3, held = true, holdReason = "답장 대기")
        val r = FeedbackPrompt.build(template, listOf(t), today, zone)
        assertEquals(
            "오늘 2026-12-14\n[완료]\n(오늘 완료한 할 일이 없다.)\n[보류]" +
                "\n---\n\"todoId\": 3\n할 일: 할 일 3\n보류 사유: 답장 대기\n",
            r.prompt,
        )
        assertEquals(0, r.doneCount)
        assertEquals(1, r.heldCount)
    }

    @Test
    fun 둘_다_없으면_프롬프트가_비어_있다() {
        val r = FeedbackPrompt.build(template, listOf(todo(1)), today, zone)
        assertEquals("", r.prompt)
        assertEquals(0, r.doneCount)
        assertEquals(0, r.heldCount)
    }

    @Test
    fun 어제_완료는_제외한다() {
        // 2026-12-13 14:05 KST
        val r = FeedbackPrompt.build(template, listOf(todo(1, completedAt = "2026-12-13T05:05:00Z")), today, zone)
        assertEquals("", r.prompt)
    }

    @Test
    fun 완료된_할_일의_예전_보류_기록은_보류로_세지_않는다() {
        val t = todo(2, completedAt = doneToday, held = true, holdReason = "옛 사유")
        val r = FeedbackPrompt.build(template, listOf(t), today, zone)
        assertEquals(1, r.doneCount)
        assertEquals(0, r.heldCount)
        assertTrue(!r.prompt.contains("보류 사유"))
    }

    @Test
    fun 날짜_경계는_지정한_시간대로_계산한다() {
        // 2026-12-13T16:00Z = 2026-12-14 01:00 KST → 오늘
        val r = FeedbackPrompt.build(template, listOf(todo(1, completedAt = "2026-12-13T16:00:00Z")), today, zone)
        assertEquals(1, r.doneCount)
        assertTrue(r.prompt.contains("완료 시각: 01:00"))
    }
}
