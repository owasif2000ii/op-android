package com.op.messenger

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs

data class Peer(val id: Int, val name: String, val username: String)

fun JSONObject.toPeer() = Peer(
    getInt("id"), "${optString("first")} ${optString("last")}".trim(), optString("username")
)

fun clock(t: Long): String = SimpleDateFormat("h:mm a", Locale.US).format(Date(t))
fun fullTime(t: Long): String =
    if (t == 0L) "Not yet" else SimpleDateFormat("d MMM, h:mm a", Locale.US).format(Date(t))
fun day(t: Long): String {
    val f = SimpleDateFormat("d MMMM yyyy", Locale.US)
    val d = f.format(Date(t))
    return if (d == f.format(Date())) "Today" else d
}

@Composable
fun isDark() = MaterialTheme.colorScheme.background.luminance() < 0.5f

/** Frosted glass look: translucent fill with a light edge. */
@Composable
fun Modifier.glass(shape: Shape): Modifier {
    val dark = isDark()
    return clip(shape)
        .background(Color.White.copy(alpha = if (dark) 0.08f else 0.62f))
        .border(1.dp, Color.White.copy(alpha = if (dark) 0.16f else 0.9f), shape)
}

@Composable
fun Modifier.bounce(onClick: () -> Unit): Modifier {
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val size by animateFloatAsState(if (pressed) 0.94f else 1f, spring(dampingRatio = 0.4f), label = "bounce")
    return scale(size).clickable(source, null, onClick = onClick)
}

val EMOJIS = ("😀 😃 😄 😁 😆 😅 🤣 😂 🙂 🙃 😉 😊 😇 🥰 😍 🤩 😘 😗 😚 😋 😛 😜 🤪 😝 🤑 🤗 🤭 🤫 🤔 🤐 " +
    "🤨 😐 😑 😶 😏 😒 🙄 😬 😌 😔 😪 🤤 😴 😷 🤒 🤕 🤢 🤮 🥵 🥶 🥴 😵 🤯 🤠 🥳 😎 🤓 🧐 😕 😟 " +
    "🙁 😮 😯 😲 😳 🥺 😦 😧 😨 😰 😥 😢 😭 😱 😖 😣 😞 😓 😩 😫 🥱 😤 😡 😠 🤬 😈 👿 💀 💩 🤡 " +
    "👻 👽 🤖 😺 😹 😻 🙈 🙉 🙊 💋 💌 💘 💝 💖 💗 💓 💞 💕 💔 ❤️ 🧡 💛 💚 💙 💜 🖤 🤍 💯 💥 💫 " +
    "💦 💤 👋 🤚 ✋ 👌 🤏 ✌️ 🤞 🤟 🤘 🤙 👈 👉 👆 👇 👍 👎 ✊ 👊 👏 🙌 👐 🤲 🤝 🙏 💪 👀 🔥 ✨ " +
    "🎉 🎊 🎂 🎁 🌹 🌸 🌻 🌙 ⭐ 🌈 ☀️ ⚡ ☕ 🍕 🍔 🍟 🍫 🍭 🍎 🥭 ⚽ 🏏 🎮 🎧 🎵 📚 💡 ✅ ❌ ❓")
    .split(" ")

@Composable
fun EmojiGrid(modifier: Modifier = Modifier, pick: (String) -> Unit) {
    LazyVerticalGrid(GridCells.Adaptive(46.dp), modifier.fillMaxWidth().height(260.dp)) {
        items(EMOJIS) { e ->
            Box(Modifier.size(46.dp).clickable { pick(e) }, contentAlignment = Alignment.Center) {
                Text(e, fontSize = 26.sp)
            }
        }
    }
}

private val PALETTES = listOf(
    listOf(Accent, AccentLight), listOf(Pink, Color(0xFFFFB05F)),
    listOf(Color(0xFF12C2A9), Color(0xFF7BE15A)), listOf(Color(0xFF9C4DFF), Pink)
)

/** Initial inside a gradient ring. */
@Composable
fun Avatar(text: String, size: Int = 50) {
    val colors = PALETTES[abs(text.hashCode()) % PALETTES.size]
    Box(
        Modifier.size(size.dp).border(2.dp, Brush.sweepGradient(colors + colors.first()), CircleShape)
            .padding(4.dp).background(Brush.linearGradient(colors), CircleShape),
        contentAlignment = Alignment.Center
    ) {
        Text(text, color = Color.White, fontWeight = FontWeight.Bold, fontSize = (size / 3).sp)
    }
}
