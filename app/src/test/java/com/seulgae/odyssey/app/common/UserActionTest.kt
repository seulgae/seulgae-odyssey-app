package com.seulgae.odyssey.app.common

import com.seulgae.odyssey.app.ai.PasteException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.fail
import org.junit.Test

class UserActionTest {
    private fun run(block: suspend () -> Int): Pair<Int?, List<String>> = runBlocking {
        val errors = mutableListOf<String>()
        userAction({ errors += it }, block) to errors
    }

    @Test
    fun `성공하면 값을 돌려주고 오류는 없다`() {
        assertEquals(7 to emptyList<String>(), run { 7 })
    }

    @Test
    fun `규칙 위반은 메시지를 그대로 넘긴다`() {
        assertEquals(null to listOf("안 돼요"), run { throw IllegalStateException("안 돼요") })
        assertEquals(null to listOf("틀렸어요"), run { throw IllegalArgumentException("틀렸어요") })
        assertEquals(null to listOf("a\nb"), run { throw PasteException(listOf("a", "b")) })
    }

    @Test
    fun `그 밖의 예외는 공통 문구로 바꾼다`() {
        assertEquals(null to listOf(GENERIC_ERROR), run { throw java.io.IOException("디스크") })
        assertEquals(null to listOf(GENERIC_ERROR), run { throw UnsupportedOperationException("db") })
        assertEquals(null to listOf(GENERIC_ERROR), run { throw IllegalStateException() })
    }

    @Test
    fun `취소는 삼키지 않고 다시 던진다`() {
        try {
            run { throw CancellationException("취소") }
            fail("취소가 전달돼야 해요")
        } catch (e: CancellationException) {
            assertNull(e.cause)
        }
    }
}
