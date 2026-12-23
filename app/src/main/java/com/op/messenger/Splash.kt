package com.op.messenger

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlin.math.*
import kotlin.random.Random

/** Original stadium-style intro: rising sweep, deep hit, bright chord. */
private fun introSound(): ShortArray {
    val rate = 44100
    val rnd = Random(7)
    var phase = 0.0
    return ShortArray((rate * 2.4).toInt()) { i ->
        val t = i.toDouble() / rate
        var v = 0.0
        if (t < 0.8) {
            phase += 2 * PI * (150 + 900 * (t / 0.8).pow(2)) / rate
            v += (sin(phase) * 0.18 + (rnd.nextDouble() - 0.5) * 0.25) * (t / 0.8).pow(2)
        } else {
            val u = t - 0.8
            v += sin(2 * PI * 62 * u) * exp(-u * 5) * 0.55
            listOf(523.25, 659.25, 783.99, 1046.5).forEachIndexed { n, f ->
                val s = u - n * 0.07
                if (s > 0) v += sin(2 * PI * f * s) * exp(-s * 2.6) * min(1.0, s * 200) * 0.13
            }
        }
        val fade = min(1.0, (2.4 - t) * 4)
        (v.coerceIn(-1.0, 1.0) * fade * 32000).toInt().toShort()
    }
}

@Composable
fun Splash(onDone: () -> Unit) {
    val draw = remember { Animatable(0f) }
    val pop = remember { Animatable(0.85f) }
    val title = remember { Animatable(0f) }

    LaunchedEffect(Unit) {
        val pcm = withContext(Dispatchers.Default) { introSound() }
        val track = runCatching {
            AudioTrack.Builder()
                .setAudioAttributes(
                    AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_GAME)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build()
                )
                .setAudioFormat(
                    AudioFormat.Builder().setSampleRate(44100)
                        .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                        .setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build()
                )
                .setTransferMode(AudioTrack.MODE_STATIC)
                .setBufferSizeInBytes(pcm.size * 2)
                .build().apply { write(pcm, 0, pcm.size); play() }
        }.getOrNull()
        try {
            draw.animateTo(1f, tween(850, easing = FastOutSlowInEasing))
            pop.animateTo(1f, spring(dampingRatio = 0.35f, stiffness = 300f))
            title.animateTo(1f, tween(500))
            delay(800)
            onDone()
        } finally {
            track?.release()
        }
    }

    Column(
        Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Canvas(Modifier.size(220.dp)) {
            val u = size.width / 100f
            val brush = Brush.linearGradient(listOf(Accent, AccentLight))
            val stroke = Stroke(9 * u * pop.value, cap = StrokeCap.Round, join = StrokeJoin.Round)
            drawCircle(
                Brush.radialGradient(listOf(AccentLight.copy(alpha = 0.3f * draw.value), Color.Transparent)),
                radius = size.width / 2 * pop.value
            )
            drawArc(
                brush, -90f, 360f * draw.value, false,
                Offset(13 * u, 32 * u), Size(36 * u, 36 * u), style = stroke
            )
            val p = Path().apply {
                moveTo(60 * u, 68 * u)
                lineTo(60 * u, 32 * u)
                lineTo(70 * u, 32 * u)
                cubicTo(87 * u, 32 * u, 87 * u, 54 * u, 70 * u, 54 * u)
                lineTo(60 * u, 54 * u)
            }
            val measure = PathMeasure().apply { setPath(p, false) }
            val part = Path()
            measure.getSegment(0f, measure.length * draw.value, part, true)
            drawPath(part, brush, style = stroke)
        }
        Text(
            "One Peice", Modifier.alpha(title.value), color = MaterialTheme.colorScheme.onBackground,
            fontSize = 32.sp, fontFamily = FontFamily.Serif, fontWeight = FontWeight.Bold
        )
    }
}
