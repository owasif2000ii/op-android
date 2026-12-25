package com.op.messenger

import android.app.NotificationManager
import android.content.Context
import android.graphics.Paint
import android.media.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.delay
import kotlin.math.*
import kotlin.random.Random

/** Two soft bell notes. Silent when the phone is on silent or Do Not Disturb. */
fun chime(context: Context) {
    val audio = context.getSystemService(AudioManager::class.java)
    val manager = context.getSystemService(NotificationManager::class.java)
    if (audio.ringerMode != AudioManager.RINGER_MODE_NORMAL) return
    if (manager.currentInterruptionFilter > NotificationManager.INTERRUPTION_FILTER_ALL) return
    val rate = 44100
    val pcm = ShortArray((rate * 0.7).toInt()) { i ->
        val t = i.toDouble() / rate
        var v = sin(2 * PI * 880 * t) * exp(-t * 7)
        val s = t - 0.12
        if (s > 0) v += sin(2 * PI * 1318.5 * s) * exp(-s * 6)
        (v * 0.4 * min(1.0, t * 300) * 32000).toInt().coerceIn(-32000, 32000).toShort()
    }
    runCatching {
        val track = AudioTrack.Builder()
            .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_NOTIFICATION).build())
            .setAudioFormat(
                AudioFormat.Builder().setSampleRate(rate).setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                    .setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build()
            )
            .setTransferMode(AudioTrack.MODE_STATIC).setBufferSizeInBytes(pcm.size * 2).build()
        track.write(pcm, 0, pcm.size)
        track.play()
        android.os.Handler(android.os.Looper.getMainLooper()).postDelayed({ track.release() }, 1500)
    }
}

private fun effectFor(text: String): List<String>? {
    val t = text.lowercase()
    fun has(vararg words: String) = words.any { it in t }
    return when {
        has("happy birthday", "শুভ জন্মদিন") -> listOf("🎉", "🎊", "🎂", "✨")
        has("good night", "শুভ রাত্রি") -> listOf("⭐", "🌟", "✨", "🌙")
        has("eid mubarak", "ঈদ মোবারক") -> listOf("🌙", "⭐", "✨")
        has("love you", "ভালোবাসি") -> listOf("❤️", "💖", "💕")
        else -> null
    }
}

@Composable
private fun Falling(items: List<String>, count: Int, size: Float, speed: Float) {
    var time by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(speed) {
        var last = 0L
        while (true) withFrameNanos {
            if (last != 0L) time += (it - last) / 1e9f * speed
            last = it
        }
    }
    val seeds = remember(count) { List(count) { List(4) { Random.nextFloat() } } }
    val paint = remember { Paint(Paint.ANTI_ALIAS_FLAG) }
    Canvas(Modifier.fillMaxSize()) {
        seeds.forEachIndexed { i, s ->
            val y = ((s[1] + time * (0.06f + s[2] * 0.08f)) % 1f) * this.size.height
            val x = s[0] * this.size.width + sin(time * (0.5f + s[3]) + i) * 20f
            paint.textSize = size * density * (0.6f + s[3] * 0.6f)
            drawIntoCanvas { it.nativeCanvas.drawText(items[i % items.size], x, y, paint) }
        }
    }
}

@Composable
private fun Snow() {
    var time by remember { mutableFloatStateOf(0f) }
    val speed = Ui.speed
    LaunchedEffect(speed) {
        var last = 0L
        while (true) withFrameNanos {
            if (last != 0L) time += (it - last) / 1e9f * speed
            last = it
        }
    }
    val dark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val color = if (dark) Color.White.copy(alpha = 0.6f) else Color(0xFF8FBFE3).copy(alpha = 0.6f)
    val seeds = remember { List(70) { List(4) { Random.nextFloat() } } }
    Canvas(Modifier.fillMaxSize()) {
        seeds.forEachIndexed { i, s ->
            val y = ((s[1] + time * (0.04f + s[2] * 0.07f)) % 1f) * size.height
            val x = s[0] * size.width + sin(time * (0.4f + s[3]) + i) * 18f
            drawCircle(color, (1f + s[3] * 2.2f) * density, Offset(x, y))
        }
    }
}

/** Drawn above the whole app. It never takes touches. */
@Composable
fun Effects(loggedIn: Boolean) {
    var burst by remember { mutableStateOf<List<String>?>(null) }
    var run by remember { mutableIntStateOf(0) }
    val context = LocalContext.current

    LaunchedEffect(loggedIn) {
        if (loggedIn) Realtime.events.collect { e ->
            if (e.optString("t") != "msg") return@collect
            val m = e.getJSONObject("message")
            val text = m.optString("text")
            if (!m.optBoolean("mine") && !e.optBoolean("muted") && Ui.notify && Ui.sound) chime(context)
            if (Ui.wordFx && !text.startsWith(SNOW)) effectFor(text)?.let { burst = it; run++ }
        }
    }
    LaunchedEffect(run) {
        if (run > 0) {
            delay(4000)
            burst = null
        }
    }

    if (Ui.snow) Snow()
    if (Ui.seasonFx) when (Ui.activeSeason()) {
        "rain" -> Falling(listOf("💧"), 25, 10f, 6f)
        "spring" -> Falling(listOf("🌸"), 14, 15f, 0.8f)
        "eid" -> Falling(listOf("🌙", "⭐"), 12, 14f, 0.5f)
    }
    burst?.let { key(run) { Falling(it, 45, 24f, 3f) } }
}
