package com.seulgae.odyssey.app.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable

private val OdysseyColorScheme = lightColorScheme(
    primary = OdysseyTokens.accent,
    onPrimary = OdysseyTokens.surface,
    primaryContainer = OdysseyTokens.accentSoft,
    onPrimaryContainer = OdysseyTokens.accentInk,
    secondary = OdysseyTokens.accentInk,
    onSecondary = OdysseyTokens.surface,
    background = OdysseyTokens.bg,
    onBackground = OdysseyTokens.text,
    surface = OdysseyTokens.surface,
    onSurface = OdysseyTokens.text,
    surfaceVariant = OdysseyTokens.surfaceSoft,
    onSurfaceVariant = OdysseyTokens.muted,
    surfaceContainer = OdysseyTokens.surface,
    surfaceContainerLow = OdysseyTokens.surfaceSoft,
    surfaceContainerHigh = OdysseyTokens.surface,
    inverseSurface = OdysseyTokens.text,
    inverseOnSurface = OdysseyTokens.surface,
    inversePrimary = OdysseyTokens.accentSoft,
    outline = OdysseyTokens.line,
    outlineVariant = OdysseyTokens.line,
    error = OdysseyTokens.danger,
    onError = OdysseyTokens.surface,
    errorContainer = OdysseyTokens.dangerSoft,
    onErrorContainer = OdysseyTokens.danger,
)

private val OdysseyShapes = Shapes(
    small = RoundedCornerShape(OdysseyTokens.blockRadius),
    medium = RoundedCornerShape(OdysseyTokens.blockRadius),
    large = RoundedCornerShape(OdysseyTokens.cardRadius),
)

/** 오디세이 공용 테마(라이트 전용). */
@Composable
fun OdysseyTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = OdysseyColorScheme,
        typography = OdysseyTypography,
        shapes = OdysseyShapes,
        content = content,
    )
}
