package com.seulgae.odyssey.app.ai

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class JsonBlockTest {
    @Test
    fun 설명_문장과_json_블록이_섞여_있으면_블록_안을_읽는다() {
        val raw = "알겠어요. 결과예요.\n```json\n{\"a\": 1}\n```\n도움이 되었길 바라요 {끝}"
        assertEquals("{\"a\": 1}", JsonBlock.extract(raw))
    }

    @Test
    fun 언어_표시_없는_블록도_읽는다() {
        assertEquals("{\"a\": 1}", JsonBlock.extract("```\n{\"a\": 1}\n```"))
    }

    @Test
    fun 블록_없이_앞뒤_문장이_있으면_가장_바깥_중괄호를_읽는다() {
        val raw = "결과: {\"a\": {\"b\": 2}} 입니다."
        assertEquals("{\"a\": {\"b\": 2}}", JsonBlock.extract(raw))
    }

    @Test
    fun CRLF_입력도_처리한다() {
        val raw = "설명\r\n```json\r\n{\"a\": 1}\r\n```\r\n"
        assertEquals("{\"a\": 1}", JsonBlock.extract(raw))
    }

    @Test
    fun 중괄호가_없으면_null() {
        assertNull(JsonBlock.extract("그냥 말만 있어요"))
        assertNull(JsonBlock.extract(""))
        assertNull(JsonBlock.extract("} 거꾸로 {"))
    }
}
