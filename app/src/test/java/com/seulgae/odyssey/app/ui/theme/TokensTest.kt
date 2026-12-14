package com.seulgae.odyssey.app.ui.theme

import androidx.compose.ui.graphics.Color
import org.junit.Assert.assertEquals
import org.junit.Test

/** 웹 theme.js 의 색 토큰이 그대로 옮겨졌는지 확인한다. */
class TokensTest {
    @Test
    fun 강조색은_웹_토큰과_같다() {
        assertEquals(Color(0xFF2B6CB0), OdysseyTokens.accent)
    }

    @Test
    fun 위험색은_웹_토큰과_같다() {
        assertEquals(Color(0xFFC2453D), OdysseyTokens.danger)
    }

    @Test
    fun 성공색은_웹_토큰과_같다() {
        assertEquals(Color(0xFF2F8A5B), OdysseyTokens.success)
    }

    @Test
    fun 경고색은_웹_토큰과_같다() {
        assertEquals(Color(0xFFB7791F), OdysseyTokens.warning)
    }
}
