package com.seulgae.odyssey.app.ai

import org.junit.Assert.assertEquals
import org.junit.Assert.fail
import org.junit.Test

class FeedbackParserTest {
    private val ids = setOf(1L, 2L, 7L)

    private fun errorsOf(raw: String): List<String> = try {
        FeedbackParser.parse(raw, ids)
        fail("예외가 나야 해요")
        emptyList()
    } catch (e: PasteException) {
        e.errors
    }

    @Test
    fun 정상_답변은_맵으로_바뀐다() {
        val raw = "설명\n```json\n{\"version\":1,\"feedbacks\":[{\"todoId\":1,\"feedback\":\" 잘했어요 \"},{\"todoId\":7,\"feedback\":\"좋아요\"}]}\n```"
        assertEquals(mapOf(1L to "잘했어요", 7L to "좋아요"), FeedbackParser.parse(raw, ids))
    }

    @Test
    fun 문자열이_아닌_feedback은_JSON_문자열로_저장한다() {
        val raw = """{"feedbacks":[{"todoId":1,"feedback":{"a":1}}]}"""
        assertEquals(mapOf(1L to """{"a":1}"""), FeedbackParser.parse(raw, ids))
    }

    @Test
    fun JSON이_없으면_안내_오류() {
        assertEquals(
            listOf("JSON을 찾을 수 없습니다. AI 답변의 ```json 블록을 그대로 붙여넣어 주세요"),
            errorsOf("그냥 글"),
        )
    }

    @Test
    fun 형식이_깨지면_형식_오류() {
        assertEquals(
            listOf("JSON 형식 오류 (쉼표·따옴표·괄호를 확인하세요)"),
            errorsOf("""{"feedbacks":[{"todoId":1,}"""),
        )
        assertEquals(
            listOf("JSON 형식 오류 (쉼표·따옴표·괄호를 확인하세요)"),
            errorsOf("""{"feedbacks":[{"todoId":1,"feedback":"a",}]}"""),
        )
    }

    @Test
    fun feedbacks가_배열이_아니거나_없으면_오류() {
        assertEquals(listOf("feedbacks 배열이 필요합니다"), errorsOf("""{"x":1}"""))
        assertEquals(listOf("feedbacks 배열이 필요합니다"), errorsOf("""{"feedbacks":"a"}"""))
    }

    @Test
    fun 빈_배열은_오류() {
        assertEquals(listOf("feedbacks가 비어 있습니다"), errorsOf("""{"feedbacks":[]}"""))
    }

    @Test
    fun 항목_오류를_모두_모은다() {
        val raw = """{"feedbacks":[
            {"feedback":"a"},
            {"todoId":99,"feedback":"b"},
            {"todoId":7,"feedback":"c"},
            {"todoId":7,"feedback":"d"},
            {"todoId":1},
            {"todoId":2,"feedback":"  "}
        ]}"""
        assertEquals(
            listOf(
                "피드백 #1: todoId가 필요합니다",
                "피드백 #2: todoId 99는 앱에 없는 할 일입니다",
                "피드백 #4: todoId 7가 두 번 나옵니다",
                "피드백 #5: feedback이 필요합니다",
                "피드백 #6: feedback이 필요합니다",
            ),
            errorsOf(raw),
        )
    }

    @Test
    fun 정수가_아닌_todoId는_없는_것으로_본다() {
        val raw = """{"feedbacks":[{"todoId":"abc","feedback":"a"},{"todoId":1.5,"feedback":"a"},{"todoId":null,"feedback":"a"}]}"""
        assertEquals(
            listOf("피드백 #1: todoId가 필요합니다", "피드백 #2: todoId가 필요합니다", "피드백 #3: todoId가 필요합니다"),
            errorsOf(raw),
        )
    }

    @Test
    fun 숫자_문자열_todoId는_받아들인다() {
        val raw = """{"feedbacks":[{"todoId":"7","feedback":"a"}]}"""
        assertEquals(mapOf(7L to "a"), FeedbackParser.parse(raw, ids))
    }

    @Test
    fun feedback_길이_제한() {
        val ok = "가".repeat(4000)
        val long = "가".repeat(4001)
        assertEquals(mapOf(1L to ok), FeedbackParser.parse("""{"feedbacks":[{"todoId":1,"feedback":"$ok"}]}""", ids))
        assertEquals(
            listOf("피드백 #1: feedback은 4000자 이하여야 합니다"),
            errorsOf("""{"feedbacks":[{"todoId":1,"feedback":"$long"}]}"""),
        )
    }

    @Test
    fun 오류가_하나라도_있으면_정상_항목도_반영하지_않는다() {
        val raw = """{"feedbacks":[{"todoId":1,"feedback":"a"},{"todoId":99,"feedback":"b"}]}"""
        assertEquals(listOf("피드백 #2: todoId 99는 앱에 없는 할 일입니다"), errorsOf(raw))
    }
}
