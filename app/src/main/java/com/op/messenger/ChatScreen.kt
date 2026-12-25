package com.op.messenger

import android.graphics.Paint
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject

private data class Msg(
    val id: Long, val mine: Boolean, val text: String, val replyTo: Long, val time: Long,
    val delivered: Long, val seen: Long, val reactions: List<String>, val cid: String? = null
)

private fun emojis(a: JSONArray) = List(a.length()) { a.getJSONObject(it).getString("emoji") }

private fun JSONObject.toMsg() = Msg(
    getLong("id"), getBoolean("mine"), getString("text"), optLong("replyTo"), getLong("time"),
    optLong("delivered"), optLong("seen"), emojis(getJSONArray("reactions"))
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChatScreen(token: String, peer: Peer, back: () -> Unit) {
    val messages = remember { mutableStateListOf<Msg>() }
    val translations = remember { mutableStateMapOf<Long, Translated>() }
    val revealed = remember { mutableStateListOf<Long>() }
    var secret by remember { mutableStateOf(false) }
    var draft by remember { mutableStateOf("") }
    var reply by remember { mutableStateOf<Msg?>(null) }
    var selected by remember { mutableStateOf<Msg?>(null) }
    var details by remember { mutableStateOf<Msg?>(null) }
    var translating by remember { mutableStateOf<Msg?>(null) }
    var emojiOpen by remember { mutableStateOf(false) }
    var reactMore by remember { mutableStateOf(false) }
    var menu by remember { mutableStateOf(false) }
    var blocked by remember { mutableStateOf(false) }
    var muted by remember { mutableStateOf(false) }
    var restricted by remember { mutableStateOf(false) }
    var online by remember { mutableStateOf(false) }
    var lastSeen by remember { mutableLongStateOf(0L) }
    var typing by remember { mutableIntStateOf(0) }
    var showTyping by remember { mutableStateOf(false) }
    var lastTyping by remember { mutableLongStateOf(0L) }
    var more by remember { mutableStateOf(false) }
    var older by remember { mutableIntStateOf(0) }
    var error by remember { mutableStateOf("") }
    val list = rememberLazyListState()
    val clipboard = LocalClipboardManager.current
    val scope = rememberCoroutineScope()

    fun event(t: String) = JSONObject().put("t", t)
    fun markSeen() = Realtime.send(event("seen").put("peer", peer.id))
    suspend fun page(before: Long?): List<Msg> {
        val a = JSONArray(Api.get("messages?peer=${peer.id}" + (before?.let { "&before=$it" } ?: ""), token))
        return List(a.length()) { a.getJSONObject(it).toMsg() }
    }

    fun relation(field: String? = null, value: Boolean = false) {
        scope.launch {
            runCatching {
                val body = JSONObject().put("peer", peer.id)
                if (field != null) body.put(field, value)
                Api.post("relation", body, token)
            }.onSuccess {
                blocked = it.optInt("blocked") == 1
                muted = it.optInt("muted") == 1
                restricted = it.optInt("restricted") == 1
            }.onFailure { error = it.message ?: "" }
        }
    }

    fun runTranslate(m: Msg, language: String) {
        translations[m.id] = Translated("Translating…")
        scope.launch {
            runCatching { translate(plain(m.text), language) }
                .onSuccess { translations[m.id] = Translated(it) }
                .onFailure {
                    translations.remove(m.id)
                    error = it.message ?: "Translation failed"
                }
        }
    }

    LaunchedEffect(Unit) {
        relation()
        Realtime.events.collect { e ->
            when (e.optString("t")) {
                "msg" -> {
                    val json = e.getJSONObject("message")
                    val other = if (json.getBoolean("mine")) json.getInt("to") else json.getInt("from")
                    if (other == peer.id) {
                        val m = json.toMsg()
                        val cid = e.optString("cid")
                        if (cid.isNotEmpty()) messages.removeAll { it.cid == cid }
                        if (messages.none { it.id == m.id }) messages.add(m)
                        if (!m.mine) { typing = 0; showTyping = false; markSeen() }
                        list.scrollToItem(0)
                    }
                }
                "status" -> {
                    val ids = e.getJSONArray("ids")
                    val set = List(ids.length()) { ids.getLong(it) }.toSet()
                    messages.indices.forEach { i ->
                        val m = messages[i]
                        if (m.id in set) messages[i] = m.copy(
                            delivered = e.optLong("delivered", m.delivered),
                            seen = e.optLong("seen", m.seen)
                        )
                    }
                }
                "reaction" -> {
                    val i = messages.indexOfFirst { it.id == e.getLong("id") }
                    if (i >= 0) messages[i] = messages[i].copy(reactions = emojis(e.getJSONArray("reactions")))
                }
                "deleted" -> messages.removeAll { it.id == e.getLong("id") }
                "typing" -> if (e.getInt("from") == peer.id) typing++
                "presence" -> if (e.getInt("user") == peer.id) {
                    online = e.getBoolean("online")
                    lastSeen = e.optLong("lastSeen")
                }
                "error" -> {
                    messages.removeAll { it.cid == e.optString("cid") }
                    error = e.optString("error")
                }
            }
        }
    }

    LaunchedEffect(Realtime.connected) {
        runCatching {
            val latest = page(null)
            messages.clear()
            messages.addAll(latest)
            more = latest.size == 50
            markSeen()
            val chats = JSONArray(Api.get("chats", token))
            for (i in 0 until chats.length()) {
                val c = chats.getJSONObject(i)
                if (c.getJSONObject("user").getInt("id") == peer.id) {
                    online = c.optBoolean("online")
                    lastSeen = c.optLong("lastSeen")
                }
            }
        }.onFailure { error = it.message ?: "" }
    }

    LaunchedEffect(older) {
        if (older > 0) messages.firstOrNull()?.let { first ->
            runCatching { page(first.id) }.onSuccess {
                messages.addAll(0, it)
                more = it.size == 50
            }
        }
    }

    LaunchedEffect(typing) {
        showTyping = typing > 0
        if (showTyping) { delay(3000); showTyping = false }
    }

    fun send() {
        if (draft.isBlank()) return
        val text = (if (secret) SNOW else "") + draft.trim().take(3990)
        val cid = "c" + System.nanoTime()
        val replyId = reply?.id ?: 0L
        val ok = Realtime.send(
            event("send").put("to", peer.id).put("text", text).put("replyTo", replyId).put("cid", cid)
        )
        if (!ok) { error = "Not connected. Try again."; return }
        error = ""
        messages.add(Msg(-System.nanoTime(), true, text, replyId, System.currentTimeMillis(), 0, 0, emptyList(), cid))
        draft = ""
        reply = null
        secret = false
    }

    fun react(m: Msg, emoji: String) {
        Realtime.send(event("react").put("id", m.id).put("emoji", emoji))
        selected = null
        reactMore = false
    }

    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = back) { Text("←", fontSize = 24.sp) }
            Avatar(peer.name.take(1).uppercase(), 42)
            Column(Modifier.weight(1f).padding(start = 10.dp)) {
                Text(peer.name + if (muted) " 🔇" else "", fontWeight = FontWeight.Bold, maxLines = 1)
                Text(
                    when {
                        showTyping -> "typing…"
                        online -> "online"
                        lastSeen > 0 -> "last seen ${fullTime(lastSeen)}"
                        else -> "@${peer.username}"
                    },
                    fontSize = 12.sp,
                    color = if (showTyping || online) Accent else MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Box {
                TextButton(onClick = { menu = true }) { Text("⋮", fontSize = 24.sp) }
                DropdownMenu(menu, { menu = false }) {
                    DropdownMenuItem(
                        text = { Text(if (muted) "Unmute" else "Mute") },
                        onClick = { menu = false; relation("muted", !muted) })
                    DropdownMenuItem(
                        text = { Text(if (restricted) "Unrestrict" else "Restrict") },
                        onClick = { menu = false; relation("restricted", !restricted) })
                    DropdownMenuItem(
                        text = { Text(if (blocked) "Unblock" else "Block") },
                        onClick = { menu = false; relation("blocked", !blocked) })
                }
            }
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.outline)

        Wallpaper(Modifier.weight(1f).fillMaxWidth()) {
            LazyColumn(Modifier.fillMaxSize(), state = list, reverseLayout = true) {
                items(messages.asReversed().toList(), key = { it.id }) { m ->
                    val quoted = if (m.replyTo > 0) messages.firstOrNull { it.id == m.replyTo } else null
                    Bubble(
                        m, quoted, translations[m.id],
                        frozen = !m.mine && m.text.startsWith(SNOW) && m.id !in revealed,
                        reveal = { if (m.id !in revealed) revealed.add(m.id) },
                        toggle = {
                            translations[m.id]?.let { translations[m.id] = it.copy(showing = !it.showing) }
                        }
                    ) { if (m.id > 0) selected = m }
                }
                if (more) item {
                    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                        TextButton(onClick = { older++ }) { Text("Load older messages") }
                    }
                }
            }
        }

        if (error.isNotEmpty()) Text(error, Modifier.padding(horizontal = 16.dp), color = MaterialTheme.colorScheme.error)

        if (blocked) {
            TextButton(
                onClick = { relation("blocked", false) },
                modifier = Modifier.fillMaxWidth().padding(12.dp)
            ) { Text("You blocked this user. Tap to unblock") }
        } else {
            reply?.let { r ->
                Row(Modifier.fillMaxWidth().padding(16.dp, 0.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("↩ ${preview(r.text)}", Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis, color = Accent)
                    TextButton(onClick = { reply = null }) { Text("✕") }
                }
            }
            if (secret) Text(
                "❄️ Secret message: your friend rubs the ice to read it",
                Modifier.padding(horizontal = 16.dp), fontSize = 12.sp, color = Accent
            )
            Row(
                Modifier.fillMaxWidth().padding(10.dp)
                    .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(28.dp))
                    .padding(6.dp),
                verticalAlignment = Alignment.Bottom
            ) {
                Box(Modifier.size(42.dp).clickable { emojiOpen = !emojiOpen }, contentAlignment = Alignment.Center) {
                    Text("😊", fontSize = 24.sp)
                }
                Box(
                    Modifier.size(38.dp, 42.dp)
                        .background(if (secret) Color(0x553B9BE0) else Color.Transparent, CircleShape)
                        .clickable { secret = !secret },
                    contentAlignment = Alignment.Center
                ) { Text("❄️", fontSize = 20.sp) }
                BasicTextField(
                    value = draft,
                    onValueChange = {
                        draft = it.take(3990)
                        val now = System.currentTimeMillis()
                        if (now - lastTyping > 2000) {
                            lastTyping = now
                            Realtime.send(event("typing").put("to", peer.id))
                        }
                    },
                    modifier = Modifier.weight(1f).padding(8.dp, 10.dp),
                    textStyle = TextStyle(color = MaterialTheme.colorScheme.onSurface, fontSize = 17.sp),
                    cursorBrush = SolidColor(Accent),
                    maxLines = 5,
                    decorationBox = { field ->
                        if (draft.isEmpty()) Text("Write a message…", color = MaterialTheme.colorScheme.onSurfaceVariant)
                        field()
                    }
                )
                Box(
                    Modifier.size(42.dp)
                        .background(if (draft.isBlank()) MaterialTheme.colorScheme.outline else Accent, CircleShape)
                        .clickable { send() },
                    contentAlignment = Alignment.Center
                ) { Text("↑", color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.Bold) }
            }
            if (emojiOpen) EmojiGrid { draft += it }
        }
    }

    selected?.let { m ->
        val hidden = !m.mine && m.text.startsWith(SNOW) && m.id !in revealed
        ModalBottomSheet(onDismissRequest = { selected = null; reactMore = false }) {
            Row(Modifier.fillMaxWidth().padding(12.dp), horizontalArrangement = Arrangement.SpaceEvenly) {
                listOf("👍", "❤️", "😂", "😮", "😢", "🔥").forEach {
                    Text(it, Modifier.clickable { react(m, it) }, fontSize = 30.sp)
                }
                Text("➕", Modifier.clickable { reactMore = !reactMore }, fontSize = 26.sp)
            }
            if (reactMore) EmojiGrid { react(m, it) }
            else {
                Option("↩  Reply") { reply = m; selected = null }
                if (!hidden) {
                    Option("🌐  Translate") { translating = m; selected = null }
                    Option("📋  Copy") { clipboard.setText(AnnotatedString(plain(m.text))); selected = null }
                }
                Option("ℹ️  Details") { details = m; selected = null }
                Option("✖  Remove my reaction") { react(m, "") }
                Option("🗑  Delete for me") {
                    Realtime.send(event("delete").put("id", m.id)); selected = null
                }
                if (m.mine) Option("🗑  Delete for everyone") {
                    Realtime.send(event("delete").put("id", m.id).put("all", true)); selected = null
                }
            }
            Spacer(Modifier.height(24.dp))
        }
    }

    translating?.let { m ->
        LanguageDialog(close = { translating = null }) {
            translating = null
            runTranslate(m, it)
        }
    }

    details?.let { m ->
        AlertDialog(
            onDismissRequest = { details = null },
            confirmButton = { TextButton(onClick = { details = null }) { Text("OK") } },
            title = { Text("Message details") },
            text = {
                Text(
                    if (m.mine) "Sent: ${fullTime(m.time)}\nDelivered: ${fullTime(m.delivered)}\nSeen: ${fullTime(m.seen)}"
                    else "Received: ${fullTime(m.time)}"
                )
            }
        )
    }
}

@Composable
private fun Option(text: String, onClick: () -> Unit) {
    Text(text, Modifier.fillMaxWidth().clickable(onClick = onClick).padding(24.dp, 13.dp), fontSize = 17.sp)
}

@Composable
private fun Frost(modifier: Modifier, reveal: () -> Unit) {
    val points = remember { mutableStateListOf<Offset>() }
    Canvas(
        modifier
            .graphicsLayer(compositingStrategy = CompositingStrategy.Offscreen)
            .pointerInput(Unit) {
                detectDragGestures { change, _ ->
                    change.consume()
                    points.add(change.position)
                    if (points.size > 30) reveal()
                }
            }
    ) {
        drawRoundRect(
            Brush.linearGradient(listOf(Color(0xFFE8F6FF), Color(0xFFB5DAF2), Color(0xFFF4FBFF))),
            cornerRadius = CornerRadius(10.dp.toPx())
        )
        if (points.isEmpty()) {
            val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = 0xFF2D5F80.toInt()
                textSize = 13.sp.toPx()
                textAlign = Paint.Align.CENTER
            }
            drawIntoCanvas { it.nativeCanvas.drawText("❄ Rub to read", size.width / 2, size.height / 2 + 10f, paint) }
        }
        points.forEach { drawCircle(Color.Black, 16.dp.toPx(), it, blendMode = BlendMode.Clear) }
    }
}

@Composable
private fun Bubble(
    m: Msg, quoted: Msg?, translated: Translated?, frozen: Boolean,
    reveal: () -> Unit, toggle: () -> Unit, onClick: () -> Unit
) {
    val scheme = MaterialTheme.colorScheme
    val color = if (m.mine) Accent.copy(alpha = 0.2f).compositeOver(scheme.background)
    else scheme.onSurface.copy(alpha = 0.07f).compositeOver(scheme.background)
    val snow = m.text.startsWith(SNOW)
    Column(
        Modifier.fillMaxWidth().padding(10.dp, 3.dp),
        horizontalAlignment = if (m.mine) Alignment.End else Alignment.Start
    ) {
        Column(
            Modifier.widthIn(max = 300.dp)
                .background(color, RoundedCornerShape(18.dp))
                .clickable(onClick = onClick)
                .padding(14.dp, 8.dp)
        ) {
            if (m.replyTo > 0) Text(
                "┃ " + (quoted?.let { preview(it.text) } ?: "Original message"),
                maxLines = 1, overflow = TextOverflow.Ellipsis, color = Accent, fontSize = 13.sp
            )
            Box {
                Text(
                    (if (snow && !frozen) "❄️ " else "") +
                        if (translated?.showing == true) translated.text else plain(m.text),
                    if (snow) Modifier.widthIn(min = 170.dp).padding(vertical = 8.dp) else Modifier,
                    fontSize = 16.sp
                )
                if (frozen) Frost(Modifier.matchParentSize(), reveal)
            }
            if (translated != null) Text(
                if (translated.showing) "Show original · Translated by Google" else "Show translation",
                Modifier.clickable(onClick = toggle).padding(vertical = 4.dp),
                color = Accent, fontSize = 12.sp
            )
            Row(Modifier.align(Alignment.End), verticalAlignment = Alignment.CenterVertically) {
                Text(clock(m.time), fontSize = 11.sp, color = scheme.onSurfaceVariant)
                if (m.mine) Text(
                    when {
                        m.id < 0 -> "  🕓"
                        m.delivered > 0 || m.seen > 0 -> "  ✓✓"
                        else -> "  ✓"
                    },
                    fontSize = 12.sp,
                    color = if (m.seen > 0) Color(0xFF2F8FE8) else scheme.onSurfaceVariant
                )
            }
        }
        if (m.reactions.isNotEmpty()) Text(m.reactions.joinToString(" "), Modifier.padding(horizontal = 8.dp), fontSize = 16.sp)
    }
}
