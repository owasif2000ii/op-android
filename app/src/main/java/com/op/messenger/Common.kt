package com.op.messenger

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class Peer(val id: Int, val name: String, val username: String)

fun JSONObject.toPeer() = Peer(
    getInt("id"), "${optString("first")} ${optString("last")}".trim(), optString("username")
)

fun clock(t: Long): String = SimpleDateFormat("h:mm a", Locale.US).format(Date(t))
fun fullTime(t: Long): String =
    if (t == 0L) "Not yet" else SimpleDateFormat("d MMM, h:mm a", Locale.US).format(Date(t))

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

@Composable
fun Avatar(text: String, size: Int = 50) {
    Box(
        Modifier.size(size.dp).background(Brush.linearGradient(listOf(Accent, AccentLight)), CircleShape),
        contentAlignment = Alignment.Center
    ) {
        Text(text, color = Color.White, fontWeight = FontWeight.Bold, fontSize = (size / 2.7).sp)
    }
}
