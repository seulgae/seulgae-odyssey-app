package com.seulgae.odyssey.app.ui.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.seulgae.odyssey.app.R

/** 앱에 내장한 Pretendard 글꼴 */
val Pretendard = FontFamily(
    Font(R.font.pretendard_regular, FontWeight.Normal),
    Font(R.font.pretendard_medium, FontWeight.Medium),
    Font(R.font.pretendard_semi_bold, FontWeight.SemiBold),
    Font(R.font.pretendard_bold, FontWeight.Bold),
)

private fun style(size: Int, weight: FontWeight, line: Int) = TextStyle(
    fontFamily = Pretendard,
    fontWeight = weight,
    fontSize = size.sp,
    lineHeight = line.sp,
)

private val base = Typography()

/**
 * 기본 Material3 글자 스타일 전부에 Pretendard를 입힌다. 아래에서 고른 8개는 크기·굵기도 직접 정한다.
 * 글자색은 정하지 않는다: 바탕(스낵바·버튼 등)에 맞는 색이 colorScheme 에서 오도록.
 */
val OdysseyTypography = Typography(
    displayLarge = base.displayLarge.copy(fontFamily = Pretendard),
    displayMedium = base.displayMedium.copy(fontFamily = Pretendard),
    displaySmall = base.displaySmall.copy(fontFamily = Pretendard),
    headlineLarge = base.headlineLarge.copy(fontFamily = Pretendard),
    headlineMedium = style(24, FontWeight.Bold, 32),
    headlineSmall = base.headlineSmall.copy(fontFamily = Pretendard),
    titleLarge = style(20, FontWeight.Bold, 28),
    titleMedium = style(16, FontWeight.SemiBold, 24),
    titleSmall = base.titleSmall.copy(fontFamily = Pretendard),
    bodyLarge = style(16, FontWeight.Normal, 24),
    bodyMedium = style(14, FontWeight.Normal, 20),
    bodySmall = style(12, FontWeight.Normal, 16),
    labelLarge = style(14, FontWeight.Medium, 20),
    labelMedium = style(12, FontWeight.Medium, 16),
    labelSmall = base.labelSmall.copy(fontFamily = Pretendard),
)
