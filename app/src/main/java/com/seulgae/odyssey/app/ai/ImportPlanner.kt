package com.seulgae.odyssey.app.ai

import com.seulgae.odyssey.app.todo.Priority
import com.seulgae.odyssey.app.todo.Todo
import com.seulgae.odyssey.app.todo.data.TodoDraft
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import java.time.LocalDate
import java.time.format.DateTimeParseException
import java.util.Locale

/** 미리보기 행의 종류. */
enum class RowKind(val label: String) {
    CREATE("새로 만듦"),
    UPDATE("수정"),
    UNCHANGED("변경 없음"),
}

/** 바뀐 필드 하나. [before]/[after]는 화면에 보일 문자열이며 값이 없으면 null이다. */
data class FieldChange(val field: String, val before: String?, val after: String?)

/**
 * 반영 계획의 한 줄. [draft]와 [completed]는 반영 후의 최종 값이고,
 * UPDATE·UNCHANGED는 [targetId]가 기존 할 일을 가리킨다.
 */
data class ImportRow(
    val kind: RowKind,
    val title: String,
    val draft: TodoDraft,
    val completed: Boolean,
    val targetId: Long?,
    val changes: List<FieldChange>,
)

/** 붙여넣은 AI 답변을 읽어 새로 만들 것·고칠 것을 계획한다. 저장은 [ImportApplier]가 한다. */
object ImportPlanner {
    private const val MAX_TITLE = 200
    private const val MAX_MEMO = 2000

    // 영문 코드 외에 사람이 흔히 쓰는 한글 표현도 받아준다.
    private val priorityAliases = mapOf(
        "낮음" to Priority.LOW, "보통" to Priority.MEDIUM, "중간" to Priority.MEDIUM,
        "높음" to Priority.HIGH, "중요" to Priority.HIGH, "긴급" to Priority.HIGH,
    )

    /** 같은 제목인지 비교하는 키: 앞뒤 공백 제거 + 소문자. */
    private fun key(title: String) = title.trim().lowercase(Locale.ROOT)

    /**
     * [raw]의 `todos`를 [existing]과 견줘 행 목록으로 돌려준다.
     * 같은 제목의 미완료 할 일이 있으면 수정(없는 값은 기존 유지), 없으면 새로 만든다.
     * 오류가 하나라도 있으면 모두 모아 [PasteException]을 던진다.
     */
    fun plan(raw: String, existing: List<Todo>): List<ImportRow> {
        val body = JsonBlock.extract(raw)
            ?: throw PasteException(listOf("JSON을 찾을 수 없습니다. AI 답변의 ```json 블록을 그대로 붙여넣어 주세요"))
        val root = try {
            Json.parseToJsonElement(body)
        } catch (e: SerializationException) {
            throw PasteException(listOf("JSON 형식 오류 (쉼표·따옴표·괄호를 확인하세요)"))
        }
        val items = (root as? JsonObject)?.get("todos") as? JsonArray
            ?: throw PasteException(listOf("todos 배열이 필요합니다"))
        if (items.isEmpty()) throw PasteException(listOf("todos가 비어 있습니다"))

        val openByTitle = LinkedHashMap<String, Todo>()
        existing.filter { !it.completed }.forEach { openByTitle.putIfAbsent(key(it.title), it) }

        val errors = mutableListOf<String>()
        val rows = mutableListOf<ImportRow>()
        val seen = HashSet<String>()
        items.forEachIndexed { i, item ->
            val where = "할 일 #${i + 1}"
            val before = errors.size
            val obj = item as? JsonObject
            val title = text(obj, "title")
            val dueRaw = text(obj, "dueDate")
            val priorityRaw = text(obj, "priority")
            val memo = text(obj, "memo")
            val completedNode = obj?.get("completed")

            if (title == null) errors += "$where: title이 필요합니다"
            else if (title.length > MAX_TITLE) errors += "$where: title은 200자 이하여야 합니다"
            val due = dueRaw?.let {
                try {
                    LocalDate.parse(it)
                } catch (e: DateTimeParseException) {
                    errors += "$where: dueDate는 YYYY-MM-DD 형식이어야 합니다"
                    null
                }
            }
            val priority = priorityRaw?.let {
                priorityOf(it) ?: run {
                    errors += "$where: priority는 LOW, MEDIUM, HIGH 중 하나여야 합니다"
                    null
                }
            }
            if (memo != null && memo.length > MAX_MEMO) errors += "$where: memo는 2000자 이하여야 합니다"
            val completed = when (completedNode) {
                null, is JsonNull -> null
                else -> (completedNode as? JsonPrimitive)?.takeIf { !it.isString }?.booleanOrNull
                    ?: run {
                        errors += "$where: completed는 true 또는 false여야 합니다"
                        null
                    }
            }
            if (title != null && !seen.add(key(title))) errors += "$where: 같은 title 이 두 번 나옵니다: $title"
            if (errors.size > before || title == null) return@forEachIndexed

            val target = openByTitle[key(title)]
            if (target == null) {
                rows += ImportRow(
                    RowKind.CREATE, title,
                    TodoDraft(title, memo, due, priority ?: Priority.MEDIUM),
                    completed ?: false, null, emptyList(),
                )
            } else {
                rows += updateRow(target, due, priority, memo, completed)
            }
        }
        if (errors.isNotEmpty()) throw PasteException(errors)
        return rows
    }

    private fun updateRow(target: Todo, due: LocalDate?, priority: Priority?, memo: String?, completed: Boolean?): ImportRow {
        val newDue = due ?: target.dueDate
        val newPriority = priority ?: target.priority
        val newMemo = memo ?: target.memo
        val newCompleted = completed ?: target.completed
        val changes = buildList {
            diff("dueDate", target.dueDate?.toString(), newDue?.toString())
            diff("priority", target.priority.name, newPriority.name)
            diff("completed", target.completed.toString(), newCompleted.toString())
            diff("memo", target.memo, newMemo)
        }
        return ImportRow(
            if (changes.isEmpty()) RowKind.UNCHANGED else RowKind.UPDATE,
            target.title,
            TodoDraft(target.title, newMemo, newDue, newPriority),
            newCompleted, target.id, changes,
        )
    }

    private fun MutableList<FieldChange>.diff(field: String, before: String?, after: String?) {
        if (before != after) add(FieldChange(field, before, after))
    }

    /** 문자열 값을 trim해서 읽는다. 없거나 null·빈 문자열이면 null(언급 없음). 문자열이 아니면 JSON 표기 그대로 본다. */
    private fun text(obj: JsonObject?, name: String): String? {
        val node: JsonElement = obj?.get(name) ?: return null
        if (node is JsonNull) return null
        val value = if (node is JsonPrimitive) node.content else node.toString()
        return value.trim().ifEmpty { null }
    }

    private fun priorityOf(value: String): Priority? =
        Priority.entries.firstOrNull { it.name == value.uppercase(Locale.ROOT) }
            ?: priorityAliases[value.replace("\\s+".toRegex(), "")]
}
