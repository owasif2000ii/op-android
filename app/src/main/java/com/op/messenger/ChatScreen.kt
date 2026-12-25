package com.op.messenger

import android.graphics.Paint
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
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
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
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
    var friendHere by remember { mutableStateOf(false) }
    var tool by remember { mutableStateOf("") }
    var notice by remember { mutableStateOf("") }
    var secret by remember { mutableStateOf(false) }
    var uploading by remember { mutableStateOf(false) }
    var draft by remember { mutableStateOf("") }
    var reply by remember { mutableStateOf<Msg?>(null) }
    var selected by remember { mutableStateOf<Msg?>(null) }
    var details by remember { mutableStateOf<Msg?>(null) }
    var translating by remember { mutableStateOf<Msg?>(null) }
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
    var lastTouch by remember { mutableLongStateOf(0L) }
    var more by remember { mutableStateOf(false) }
    var older by remember { mutableIntStateOf(0) }
    var error by remember { mutableStateOf("") }
    val list = rememberLazyListState()
    val clipboard = LocalClipboardManager.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    fun event(t: String) = JSONObject().put("t", t)
    fun markSeen() = Realtime.send(event("seen").put("peer", peer.id))
    fun here(on: Boolean, ask: Boolean) =
        Realtime.send(event("here").put("to", peer.id).put("on", on).put("ask", ask))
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

    fun deliver(text: String): Boolean {
        val cid = "c" + System.nanoTime()
        val replyId = reply?.id ?: 0L
        val ok = Realtime.send(
            event("send").put("to", peer.id).put("text", text).put("replyTo", replyId).put("cid", cid)
        )
        if (!ok) { error = "Not connected. Try again."; return false }
        error = ""
        messages.add(Msg(-System.nanoTime(), true, text, replyId, System.currentTimeMillis(), 0, 0, emptyList(), cid))
        reply = null
        return true
    }

    fun send() {
        if (draft.isBlank()) return
        if (deliver((if (secret) SNOW else "") + draft.trim().take(3990))) {
            draft = ""
            secret = false
        }
    }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) scope.launch {
            uploading = true
            runCatching { uploadPhoto(context, uri, token) }
                .onSuccess { deliver(it) }
                .onFailure { error = it.message ?: "Could not send the picture" }
            uploading = false
        }
    }

    DisposableEffect(Unit) {
        onDispose { here(false, false) }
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
                "touch" -> if (e.getInt("from") == peer.id) {
                    buzz(context)
                    notice = "💓 ${peer.name} touched you"
                }
                "here" -> if (e.getInt("from") == peer.id) {
                    friendHere = e.optBoolean("on")
                    if (friendHere && e.optBoolean("ask")) here(true, false)
                }
                "presence" -> if (e.getInt("user") == peer.id) {
                    online = e.getBoolean("online")
                    lastSeen = e.optLong("lastSeen")
                    if (!online) friendHere = false
                }
                "error" -> {
                    messages.removeAll { it.cid == e.optString("cid") }
                    error = e.optString("error")
                }
            }
        }
    }

    LaunchedEffect(Realtime.connected) {
        if (Realtime.connected) here(true, true) else friendHere = false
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
    LaunchedEffect(notice) {
        if (notice.isNotEmpty()) { delay(2500); notice = "" }
    }

    fun react(m: Msg, emoji: String) {
        Realtime.send(event("react").put("id", m.id).put("emoji", emoji))
        selected = null
        reactMore = false
    }

    fun touch() {
        val now = System.currentTimeMillis()
        if (now - lastTouch < 2000) return
        lastTouch = now
        notice = if (friendHere && Realtime.send(event("touch").put("to", peer.id))) "💓 Touch sent"
        else "Your friend must be in this chat"
    }

    Column(Modifier.fillMaxSize()) {
        Row(
            Modifier.fillMaxWidth().padding(10.dp, 6.dp).glass(RoundedCornerShape(30.dp)).padding(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            val ink = MaterialTheme.colorScheme.onSurface
            Icon(back) {
                val s = 2.5.dp.toPx()
                drawLine(ink, Offset(size.width * .65f, size.height * .15f), Offset(size.width * .3f, size.height * .5f), s, StrokeCap.Round)
                drawLine(ink, Offset(size.width * .3f, size.height * .5f), Offset(size.width * .65f, size.height * .85f), s, StrokeCap.Round)
            }
            Avatar(peer.name.take(1).uppercase(), 44)
            Column(Modifier.weight(1f).padding(start = 10.dp)) {
                Text(peer.name + if (muted) " 🔇" else "", fontWeight = FontWeight.Bold, maxLines = 1)
                Text(
                    when {
                        showTyping -> "typing…"
                        online -> "● online"
                        lastSeen > 0 -> "last seen ${fullTime(lastSeen)}"
                        else -> "@${peer.username}"
                    },
                    fontSize = 12.sp,
                    color = if (showTyping || online) Accent else MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Text("💓", Modifier.bounce { touch() }.padding(8.dp), fontSize = 20.sp)
            Box {
                Icon({ menu = true }) {
                    listOf(.2f, .5f, .8f).forEach {
                        drawCircle(ink, 2.2.dp.toPx(), Offset(size.width / 2, size.height * it))
                    }
                }
                DropdownMenu(menu, { menu = false }) {
                    listOf("later" to "⏰ Send later / Time capsule", "jar" to "🫙 Memory jar", "tree" to "🌳 Friendship tree")
                        .forEach { (key, label) ->
                            DropdownMenuItem(text = { Text(label) }, onClick = { menu = false; tool = key })
                        }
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
        if (friendHere) Text(
            "⛄ ⛄  You are both here", Modifier.align(Alignment.CenterHorizontally), fontSize = 13.sp
        )
        if (notice.isNotEmpty()) Text(notice, Modifier.align(Alignment.CenterHorizontally), color = Accent)

        val body: @Composable BoxScope.() -> Unit = {
            LazyColumn(Modifier.fillMaxSize(), state = list, reverseLayout = true) {
                val shown = messages.asReversed().toList()
                itemsIndexed(shown, key = { _, m -> m.id }) { i, m ->
                    val quoted = if (m.replyTo > 0) messages.firstOrNull { it.id == m.replyTo } else null
                    val older2 = shown.getOrNull(i + 1)
                    Column(Modifier.fillMaxWidth()) {
                        if (older2 == null || day(older2.time) != day(m.time)) Text(
                            day(m.time),
                            Modifier.align(Alignment.CenterHorizontally).padding(8.dp)
                                .glass(CircleShape).padding(14.dp, 4.dp),
                            fontSize = 12.sp
                        )
                        Bubble(
                            token, m, quoted, translations[m.id],
                            frozen = !m.mine && m.text.startsWith(SNOW) && m.id !in revealed,
                            reveal = { if (m.id !in revealed) revealed.add(m.id) },
                            toggle = {
                                translations[m.id]?.let { translations[m.id] = it.copy(showing = !it.showing) }
                            }
                        ) { if (m.id > 0) selected = m }
                    }
                }
                if (more) item {
                    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                        TextButton(onClick = { older++ }) { Text("Load older messages") }
                    }
                }
            }
        }
        // "Auto" lets the aurora show through; other choices paint a wallpaper over it.
        val area = Modifier.weight(1f).fillMaxWidth()
        if (Ui.wall == "Auto") Box(area, content = body) else Wallpaper(area, body)

        if (error.isNotEmpty()) Text(error, Modifier.padding(horizontal = 16.dp), color = MaterialTheme.colorScheme.error)
        if (uploading) LinearProgressIndicator(Modifier.fillMaxWidth())

        if (blocked) {
            TextButton(
                onClick = { relation("blocked", false) },
                modifier = Modifier.fillMaxWidth().padding(12.dp)
            ) { Text("You blocked this user. Tap to unblock") }
        } else {
            reply?.let { r ->
                Row(
                    Modifier.fillMaxWidth().padding(14.dp, 0.dp).glass(RoundedCornerShape(18.dp)).padding(start = 14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("↩ ${preview(r.text)}", Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis, color = Accent)
                    TextButton(onClick = { reply = null }) { Text("✕") }
                }
            }
            if (secret) Text(
                "❄️ Secret message: your friend rubs the ice to read it",
                Modifier.padding(horizontal = 18.dp), fontSize = 12.sp, color = Accent
            )
            Row(Modifier.fillMaxWidth().padding(10.dp), verticalAlignment = Alignment.Bottom) {
                Row(
                    Modifier.weight(1f).glass(RoundedCornerShape(28.dp)).padding(6.dp),
                    verticalAlignment = Alignment.Bottom
                ) {
                    Box(
                        Modifier.size(40.dp)
                            .background(if (secret) AccentLight.copy(alpha = 0.4f) else Color.Transparent, CircleShape)
                            .bounce { secret = !secret },
                        contentAlignment = Alignment.Center
                    ) { Text("❄️", fontSize = 19.sp) }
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
                        modifier = Modifier.weight(1f).padding(8.dp, 9.dp),
                        textStyle = TextStyle(color = MaterialTheme.colorScheme.onSurface, fontSize = 17.sp),
                        cursorBrush = SolidColor(Accent),
                        maxLines = 5,
                        decorationBox = { field ->
                            if (draft.isEmpty()) Text("Message…", color = MaterialTheme.colorScheme.onSurfaceVariant)
                            field()
                        }
                    )
                    Box(
                        Modifier.size(40.dp).bounce {
                            if (!uploading) picker.launch(
                                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                            )
                        },
                        contentAlignment = Alignment.Center
                    ) { Text("📷", fontSize = 20.sp) }
                }
                AnimatedVisibility(draft.isNotBlank(), enter = scaleIn(), exit = scaleOut()) {
                    Box(
                        Modifier.padding(start = 8.dp).size(52.dp).bounce { send() }
                            .background(Brush.linearGradient(listOf(Accent, Pink)), CircleShape),
                        contentAlignment = Alignment.Center
                    ) {
                        Canvas(Modifier.size(22.dp)) {
                            val plane = Path().apply {
                                moveTo(0f, 0f)
                                lineTo(size.width, size.height / 2)
                                lineTo(0f, size.height)
                                lineTo(size.width * .22f, size.height / 2)
                                close()
                            }
                            drawPath(plane, Color.White)
                        }
                    }
                }
            }
        }
    }

    when (tool) {
        "later" -> ScheduleDialog(token, peer) { tool = "" }
        "jar" -> JarDialog(token, peer) { tool = "" }
        "tree" -> TreeDialog(token, peer) { tool = "" }
    }

    selected?.let { m ->
        val hidden = !m.mine && m.text.startsWith(SNOW) && m.id !in revealed
        val picture = photoId(m.text) != null
        ModalBottomSheet(onDismissRequest = { selected = null; reactMore = false }) {
            Row(Modifier.fillMaxWidth().padding(12.dp), horizontalArrangement = Arrangement.SpaceEvenly) {
                listOf("👍", "❤️", "😂", "😮", "😢", "🔥").forEach {
                    Text(it, Modifier.bounce { react(m, it) }, fontSize = 30.sp)
                }
                Text("➕", Modifier.clickable { reactMore = !reactMore }, fontSize = 26.sp)
            }
            if (reactMore) EmojiGrid { react(m, it) }
            else {
                Option("↩  Reply") { reply = m; selected = null }
                if (!hidden && !picture) {
                    Option("🌐  Translate") { translating = m; selected = null }
                    Option("📋  Copy") { clipboard.setText(AnnotatedString(plain(m.text))); selected = null }
                    Option("🫙  Save to memory jar") {
                        selected = null
                        scope.launch {
                            runCatching { Api.post("jar/add", JSONObject().put("id", m.id), token) }
                                .onSuccess { notice = "🫙 Saved to memory jar" }
                                .onFailure { error = it.message ?: "" }
                        }
                    }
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
private fun Icon(onClick: () -> Unit, draw: DrawScope.() -> Unit) {
    Box(Modifier.size(40.dp).bounce(onClick), contentAlignment = Alignment.Center) {
        Canvas(Modifier.size(20.dp), draw)
    }
}

@Composable
private fun Option(text: String, onClick: () -> Unit) {
    Text(text, Modifier.fillMaxWidth().clickable(onClick = onClick).padding(24.dp, 12.dp), fontSize = 17.sp)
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
    token: String, m: Msg, quoted: Msg?, translated: Translated?, frozen: Boolean,
    reveal: () -> Unit, toggle: () -> Unit, onClick: () -> Unit
) {
    val scheme = MaterialTheme.colorScheme
    val ink = if (m.mine) Color.White else scheme.onSurface
    val soft = if (m.mine) Color.White.copy(alpha = 0.75f) else scheme.onSurfaceVariant
    val link = if (m.mine) Color.White else Accent
    val shape = if (m.mine) RoundedCornerShape(22.dp, 22.dp, 6.dp, 22.dp)
    else RoundedCornerShape(22.dp, 22.dp, 22.dp, 6.dp)
    val fill = if (m.mine) Brush.linearGradient(listOf(Accent, Color(0xFFB04CE8), Pink))
    else SolidColor(if (isDark()) Color(0xE6221F3D) else Color(0xF2FFFFFF))
    val snow = m.text.startsWith(SNOW)
    val image = photoId(m.text)
    val warning = if (m.mine || frozen) null else scamWarning(plain(m.text))
    val fresh = System.currentTimeMillis() - m.time < 3000
    val pop = remember(m.id) { Animatable(if (fresh) 0.6f else 1f) }
    LaunchedEffect(m.id) { pop.animateTo(1f, spring(dampingRatio = 0.55f, stiffness = 380f)) }

    Column(
        Modifier.fillMaxWidth().padding(12.dp, 3.dp),
        horizontalAlignment = if (m.mine) Alignment.End else Alignment.Start
    ) {
        Column(
            Modifier.widthIn(max = 300.dp)
                .graphicsLayer(scaleX = pop.value, scaleY = pop.value)
                .background(fill, shape)
                .clickable(onClick = onClick)
                .padding(15.dp, 9.dp)
        ) {
            if (m.replyTo > 0) Text(
                "┃ " + (quoted?.let { preview(it.text) } ?: "Original message"),
                maxLines = 1, overflow = TextOverflow.Ellipsis, color = soft, fontSize = 13.sp
            )
            if (image != null) CompositionLocalProvider(LocalContentColor provides ink) {
                ChatImage(token, image, onClick)
            } else Box {
                Text(
                    (if (snow && !frozen) "❄️ " else "") +
                        if (translated?.showing == true) translated.text else plain(m.text),
                    if (snow) Modifier.widthIn(min = 170.dp).padding(vertical = 8.dp) else Modifier,
                    color = ink, fontSize = 16.sp
                )
                if (frozen) Frost(Modifier.matchParentSize(), reveal)
            }
            if (translated != null) Text(
                if (translated.showing) "Show original · Translated by Google" else "Show translation",
                Modifier.clickable(onClick = toggle).padding(vertical = 4.dp),
                color = link, fontSize = 12.sp, fontWeight = FontWeight.Bold
            )
            Row(Modifier.align(Alignment.End), verticalAlignment = Alignment.CenterVertically) {
                Text(clock(m.time), fontSize = 11.sp, color = soft)
                if (m.mine) Text(
                    when {
                        m.id < 0 -> "  🕓"
                        m.delivered > 0 || m.seen > 0 -> "  ✓✓"
                        else -> "  ✓"
                    },
                    fontSize = 12.sp, fontWeight = FontWeight.Bold,
                    color = if (m.seen > 0) Color(0xFF6FE3FF) else soft
                )
            }
        }
        if (warning != null) Text(
            warning, Modifier.widthIn(max = 300.dp).padding(8.dp, 2.dp),
            color = scheme.error, fontSize = 12.sp
        )
        if (m.reactions.isNotEmpty()) Text(
            m.reactions.joinToString(" "),
            Modifier.padding(horizontal = 8.dp).glass(CircleShape).padding(8.dp, 2.dp), fontSize = 15.sp
        )
    }
}
