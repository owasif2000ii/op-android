package com.op.messenger

import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/** Blue scalloped badge with a white tick and a moving shine. */
@Composable
fun Verified(size: Int = 17) {
    val shine by rememberInfiniteTransition(label = "tick").animateFloat(
        -1f, 3f, infiniteRepeatable(tween(2600, easing = LinearEasing)), label = "shine"
    )
    Canvas(Modifier.padding(start = 4.dp).size(size.dp)) {
        val w = this.size.width
        val c = Offset(w / 2, w / 2)
        val badge = Path().apply {
            repeat(8) {
                val a = it * PI / 4
                val spot = Offset(c.x + w * 0.31f * cos(a).toFloat(), c.y + w * 0.31f * sin(a).toFloat())
                addOval(Rect(spot, w * 0.18f))
            }
            addOval(Rect(c, w * 0.38f))
        }
        clipPath(badge) {
            drawRect(Brush.linearGradient(listOf(Color(0xFF47B5FF), Color(0xFF0A7CFF)), Offset.Zero, Offset(w, w)))
            drawRect(
                Brush.linearGradient(
                    listOf(Color.Transparent, Color.White.copy(alpha = 0.75f), Color.Transparent),
                    Offset(shine * w, 0f), Offset(shine * w + w * 0.6f, w)
                )
            )
        }
        val tick = Path().apply {
            moveTo(w * 0.29f, w * 0.52f)
            lineTo(w * 0.44f, w * 0.66f)
            lineTo(w * 0.72f, w * 0.37f)
        }
        drawPath(tick, Color.White, style = Stroke(w * 0.11f, cap = StrokeCap.Round, join = StrokeJoin.Round))
    }
}

private data class Notice(
    val id: Long, val text: String, val time: Long, val reactions: String
)

@Composable
fun ChannelScreen(token: String, back: () -> Unit) {
    var notices by remember { mutableStateOf(listOf<Notice>()) }
    var selected by remember { mutableStateOf<Notice?>(null) }
    var translating by remember { mutableStateOf<Notice?>(null) }
    var refresh by remember { mutableIntStateOf(0) }
    val translations = remember { mutableStateMapOf<Long, Translated>() }
    val scope = rememberCoroutineScope()

    LaunchedEffect(Unit) {
        Realtime.events.collect { if (it.optString("t") == "channel") refresh++ }
    }
    LaunchedEffect(refresh, Realtime.connected) {
        runCatching {
            val a = JSONArray(Api.get("channel", token))
            List(a.length()) { i ->
                val n = a.getJSONObject(i)
                val r = n.getJSONArray("reactions")
                Notice(
                    n.getLong("id"), n.getString("text"), n.getLong("created"),
                    List(r.length()) { r.getJSONObject(it) }
                        .joinToString("  ") { "${it.getString("emoji")} ${it.getInt("n")}" }
                )
            }
        }.onSuccess { notices = it }
    }

    Column(Modifier.fillMaxSize()) {
        Row(
            Modifier.fillMaxWidth().padding(10.dp, 6.dp).glass(RoundedCornerShape(30.dp)).padding(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            TextButton(onClick = back) { Text("←", fontSize = 24.sp) }
            Avatar("OP", 44)
            Column(Modifier.padding(start = 10.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("One Peice Official", fontWeight = FontWeight.Bold)
                    Verified()
                }
                Text("Official channel", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }

        val body: @Composable BoxScope.() -> Unit = {
            LazyColumn(Modifier.fillMaxSize(), reverseLayout = true) {
                items(notices.asReversed(), key = { it.id }) { n ->
                    val tr = translations[n.id]
                    Column(
                        Modifier.fillMaxWidth().padding(12.dp, 6.dp)
                            .glass(RoundedCornerShape(22.dp))
                            .clickable { selected = n }.padding(16.dp)
                    ) {
                        Text(if (tr?.showing == true) tr.text else n.text)
                        if (tr != null) Text(
                            if (tr.showing) "Show original · Translated by Google" else "Show translation",
                            Modifier.clickable { translations[n.id] = tr.copy(showing = !tr.showing) }
                                .padding(vertical = 4.dp),
                            color = Accent, fontSize = 12.sp
                        )
                        if (n.reactions.isNotEmpty()) Text(n.reactions, Modifier.padding(top = 6.dp))
                        Text(fullTime(n.time), Modifier.align(Alignment.End), fontSize = 11.sp)
                    }
                }
            }
        }
        val area = Modifier.weight(1f).fillMaxWidth()
        if (Ui.wall == "Auto") Box(area, content = body) else Wallpaper(area, body)

        Text("Only the admin can post here.", Modifier.align(Alignment.CenterHorizontally).padding(14.dp), fontSize = 13.sp)
    }

    selected?.let { n ->
        fun react(emoji: String) {
            Realtime.send(JSONObject().put("t", "chreact").put("id", n.id).put("emoji", emoji))
            selected = null
        }
        AlertDialog(
            onDismissRequest = { selected = null },
            confirmButton = { TextButton(onClick = { react("") }) { Text("Remove mine") } },
            dismissButton = {
                TextButton(onClick = { translating = n; selected = null }) { Text("🌐 Translate") }
            },
            title = { Text("React") },
            text = { EmojiGrid { react(it) } }
        )
    }

    translating?.let { n ->
        LanguageDialog(close = { translating = null }) { language ->
            translating = null
            translations[n.id] = Translated("Translating…")
            scope.launch {
                runCatching { translate(n.text, language) }
                    .onSuccess { translations[n.id] = Translated(it) }
                    .onFailure { translations[n.id] = Translated(it.message ?: "Translation failed") }
            }
        }
    }
}
