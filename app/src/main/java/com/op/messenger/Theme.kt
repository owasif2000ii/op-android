package com.op.messenger

import androidx.compose.animation.core.*
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import java.util.Calendar
import kotlin.math.cos
import kotlin.math.sin

val Accent = Color(0xFF7C5CFF)
val AccentLight = Color(0xFF2EC5FF)
val Pink = Color(0xFFFF5FA8)

private val Light = lightColorScheme(
    primary = Accent, onPrimary = Color.White,
    background = Color(0xFFF4F2FF), onBackground = Color(0xFF17142B),
    surface = Color.Transparent, onSurface = Color(0xFF17142B),
    onSurfaceVariant = Color(0xFF615C80), outline = Color(0x337C5CFF),
    surfaceContainerLowest = Color.White, surfaceContainerLow = Color(0xFFFBFAFF),
    surfaceContainer = Color(0xFFF7F5FF), surfaceContainerHigh = Color(0xFFF1EEFF),
    surfaceContainerHighest = Color(0xFFEAE6FF)
)

private val Dark = darkColorScheme(
    primary = Color(0xFF9B83FF), onPrimary = Color.White,
    background = Color(0xFF0B0A18), onBackground = Color(0xFFF2F0FF),
    surface = Color.Transparent, onSurface = Color(0xFFF2F0FF),
    onSurfaceVariant = Color(0xFFA9A4C8), outline = Color(0x33FFFFFF),
    surfaceContainerLowest = Color(0xFF100E20), surfaceContainerLow = Color(0xFF151328),
    surfaceContainer = Color(0xFF1A1731), surfaceContainerHigh = Color(0xFF211D3C),
    surfaceContainerHighest = Color(0xFF292448)
)

/** The glow colours follow the time of day and the season. */
private fun glows(): List<Color> {
    val time = when (Calendar.getInstance().get(Calendar.HOUR_OF_DAY)) {
        in 5..10 -> Color(0xFFFF9E6D)
        in 11..16 -> Color(0xFF2EC5FF)
        in 17..18 -> Color(0xFFFF5FA8)
        else -> Color(0xFF4A5BFF)
    }
    val season = when (Ui.activeSeason()) {
        "spring" -> Color(0xFFFF7EB6)
        "rain" -> Color(0xFF17C3B2)
        "eid" -> Color(0xFF2FD67A)
        else -> Color(0xFF2EC5FF)
    }
    return listOf(Accent, time, season)
}

@Composable
fun OPTheme(dark: Boolean, content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = if (dark) Dark else Light,
        shapes = Shapes(
            extraSmall = RoundedCornerShape(12.dp), small = RoundedCornerShape(16.dp),
            medium = RoundedCornerShape(22.dp), large = RoundedCornerShape(28.dp),
            extraLarge = RoundedCornerShape(32.dp)
        )
    ) {
        val drift by rememberInfiniteTransition(label = "aurora").animateFloat(
            0f, 6.2832f, infiniteRepeatable(tween(18000, easing = LinearEasing), RepeatMode.Restart),
            label = "drift"
        )
        val base = MaterialTheme.colorScheme.background
        val strength = if (dark) 0.38f else 0.28f
        Box(Modifier.fillMaxSize().drawBehind {
            drawRect(base)
            val w = size.width
            val h = size.height
            val spots = listOf(
                Offset(w * (0.15f + 0.15f * cos(drift)), h * (0.1f + 0.06f * sin(drift))),
                Offset(w * (0.9f + 0.12f * sin(drift)), h * (0.42f + 0.1f * cos(drift))),
                Offset(w * (0.3f + 0.2f * sin(drift + 2f)), h * (0.92f + 0.05f * cos(drift)))
            )
            glows().zip(spots).forEach { (color, center) ->
                drawCircle(
                    Brush.radialGradient(
                        listOf(color.copy(alpha = strength), Color.Transparent), center, w * 0.85f
                    ), w * 0.85f, center
                )
            }
        }) { content() }
    }
}
