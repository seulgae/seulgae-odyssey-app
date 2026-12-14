package com.seulgae.odyssey.app.ai

import com.seulgae.odyssey.app.todo.Todo
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/** 만들어진 프롬프트와 대상 건수. 대상이 없으면 [prompt]는 빈 문자열이다. */
data class FeedbackPromptResult(val prompt: String, val doneCount: Int, val heldCount: Int)

/** 하루 회고용 AI 프롬프트를 만든다. 템플릿은 호출하는 쪽이 읽어서 넘긴다(순수 함수). */
object FeedbackPrompt {
    private val time = DateTimeFormatter.ofPattern("HH:mm")

    /**
     * [today]에 완료한 할 일(완료 시각을 [zone]으로 환산)과 보류 중인 미완료 할 일을 템플릿에 채운다.
     * 완료된 할 일에 남은 예전 보류 기록은 보류로 세지 않는다.
     */
    fun build(template: String, todos: List<Todo>, today: LocalDate, zone: ZoneId): FeedbackPromptResult {
        val done = todos.filter {
            it.completed && it.completedAt != null && it.completedAt.atZone(zone).toLocalDate() == today
        }
        val held = todos.filter { !it.completed && it.held }
        if (done.isEmpty() && held.isEmpty()) return FeedbackPromptResult("", 0, 0)

        val doneItems = StringBuilder()
        for (t in done) {
            header(doneItems, t)
            doneItems.append("완료 시각: ").append(t.completedAt!!.atZone(zone).format(time)).append('\n')
                .append("완료 내용: ").append(t.completionNote ?: "(적지 않음)").append('\n')
        }
        val heldItems = StringBuilder()
        for (t in held) {
            header(heldItems, t)
            heldItems.append("보류 사유: ").append(t.holdReason).append('\n')
        }
        val prompt = template.replace("{{TODAY}}", today.toString())
            .replace("{{DONE}}", if (done.isEmpty()) "\n(오늘 완료한 할 일이 없다.)\n" else doneItems.toString())
            .replace("{{HELD}}", if (held.isEmpty()) "\n(보류 중인 할 일이 없다.)\n" else heldItems.toString())
        return FeedbackPromptResult(prompt, done.size, held.size)
    }

    /** 항목 머리: 구분선, todoId, 제목, (있으면) 마감일과 메모. */
    private fun header(out: StringBuilder, t: Todo) {
        out.append("\n---\n\"todoId\": ").append(t.id).append('\n')
            .append("할 일: ").append(t.title).append('\n')
        t.dueDate?.let { out.append("마감일: ").append(it).append('\n') }
        if (!t.memo.isNullOrBlank()) out.append("메모: ").append(t.memo).append('\n')
    }
}
