package com.seulgae.odyssey.app.ui.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

/** 웹 `frontend/src/app/theme.js` 의 디자인 토큰. 다크 모드는 없다. */
object OdysseyTokens {
    val bg = Color(0xFFF3F6F9)
    val surface = Color(0xFFFFFFFF)
    val surfaceSoft = Color(0xFFF5F8FB)
    val line = Color(0xFFDDE6EE)
    val text = Color(0xFF1B2B3A)
    val muted = Color(0xFF5F7282)
    val accent = Color(0xFF2B6CB0)
    val accentInk = Color(0xFF1F4E80)
    val accentSoft = Color(0xFFE8F0F9)
    val danger = Color(0xFFC2453D)
    val dangerSoft = Color(0xFFFBEFEE)
    val dangerLine = Color(0xFFF1D6D3)
    val success = Color(0xFF2F8A5B)
    val successSoft = Color(0xFFEAF5EE)
    val warning = Color(0xFFB7791F)
    val warningSoft = Color(0xFFFBF3E4)

    /** 카드 모서리 */
    val cardRadius = 16.dp

    /** 블록(카드 안 영역) 모서리 */
    val blockRadius = 12.dp

    /** 카드 테두리 두께 */
    val cardBorder = 1.dp
}
