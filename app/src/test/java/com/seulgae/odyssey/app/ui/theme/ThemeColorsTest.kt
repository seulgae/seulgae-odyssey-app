package com.seulgae.odyssey.app.ui.theme

import androidx.compose.ui.graphics.Color
import org.junit.Assert.assertEquals
import org.junit.Test

class ThemeColorsTest {

    /** 글자 스타일에 색을 박아 두면 스낵바처럼 어두운 바탕에서도 어두운 글자가 나온다. */
    @Test
    fun typographyLeavesTextColorToTheSurface() {
        val styles = listOf(
            OdysseyTypography.headlineMedium,
            OdysseyTypography.titleLarge,
            OdysseyTypography.titleMedium,
            OdysseyTypography.bodyLarge,
            OdysseyTypography.bodyMedium,
            OdysseyTypography.bodySmall,
            OdysseyTypography.labelLarge,
            OdysseyTypography.labelMedium,
        )
        styles.forEach { assertEquals(Color.Unspecified, it.color) }
    }
}
