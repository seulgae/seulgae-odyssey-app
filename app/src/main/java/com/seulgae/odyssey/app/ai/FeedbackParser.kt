package com.seulgae.odyssey.app.ai

import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.longOrNull

/** 붙여넣은 AI 피드백 답변을 읽고 검증한다. */
object FeedbackParser {
    private const val MAX_FEEDBACK = 4000

    /**
     * [raw]에서 `feedbacks`를 읽어 todoId → 피드백 맵으로 돌려준다.
     * [existingIds]에 없는 id·중복·빈 피드백·길이 초과 등 오류가 하나라도 있으면 모두 모아 [PasteException]을 던진다.
     */
    fun parse(raw: String, existingIds: Set<Long>): Map<Long, String> {
        val body = JsonBlock.extract(raw)
            ?: throw PasteException(listOf("JSON을 찾을 수 없습니다. AI 답변의 ```json 블록을 그대로 붙여넣어 주세요"))
        val root = try {
            Json.parseToJsonElement(body)
        } catch (e: SerializationException) {
            throw PasteException(listOf("JSON 형식 오류 (쉼표·따옴표·괄호를 확인하세요)"))
        }
        val feedbacks = (root as? JsonObject)?.get("feedbacks") as? JsonArray
            ?: throw PasteException(listOf("feedbacks 배열이 필요합니다"))
        if (feedbacks.isEmpty()) throw PasteException(listOf("feedbacks가 비어 있습니다"))

        val errors = mutableListOf<String>()
        val result = LinkedHashMap<Long, String>()
        val seen = HashSet<Long>()
        feedbacks.forEachIndexed { i, item ->
            val where = "피드백 #${i + 1}"
            val obj = item as? JsonObject
            // 정수로 읽히지 않는 todoId(문자열 "abc", 1.5 등)는 없는 것으로 본다
            val todoId = (obj?.get("todoId") as? JsonPrimitive)?.longOrNull
            if (todoId == null) {
                errors += "$where: todoId가 필요합니다"
                return@forEachIndexed
            }
            if (todoId !in existingIds) {
                errors += "$where: todoId ${todoId}는 앱에 없는 할 일입니다"
                return@forEachIndexed
            }
            if (!seen.add(todoId)) {
                errors += "$where: todoId ${todoId}가 두 번 나옵니다"
                return@forEachIndexed
            }
            val node = obj["feedback"]
            val text = when {
                node == null || node is JsonNull -> null
                node is JsonPrimitive && node.isString -> node.content.trim()
                else -> node.toString()
            }
            when {
                text.isNullOrEmpty() -> errors += "$where: feedback이 필요합니다"
                text.length > MAX_FEEDBACK -> errors += "$where: feedback은 4000자 이하여야 합니다"
                else -> result[todoId] = text
            }
        }
        if (errors.isNotEmpty()) throw PasteException(errors)
        return result
    }
}
