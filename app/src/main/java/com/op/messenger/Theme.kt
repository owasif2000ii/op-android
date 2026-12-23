package com.op.messenger

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

val Accent = Color(0xFFC96442)
val AccentLight = Color(0xFFE8A05C)

private val Light = lightColorScheme(
    primary = Accent, onPrimary = Color.White,
    background = Color(0xFFFBF7F0), onBackground = Color(0xFF2B2620),
    surface = Color(0xFFFBF7F0), onSurface = Color(0xFF2B2620),
    onSurfaceVariant = Color(0xFF746B60), outline = Color(0xFFD9CFC0)
)

private val Dark = darkColorScheme(
    primary = Color(0xFFD97757), onPrimary = Color.White,
    background = Color(0xFF1F1E1C), onBackground = Color(0xFFF1ECE3),
    surface = Color(0xFF1F1E1C), onSurface = Color(0xFFF1ECE3),
    onSurfaceVariant = Color(0xFFADA59A), outline = Color(0xFF4A4640)
)

@Composable
fun OPTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = if (isSystemInDarkTheme()) Dark else Light, content = content)
}
