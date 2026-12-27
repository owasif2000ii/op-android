package com.op.messenger

import android.graphics.Paint
import android.net.Uri
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupPositionProvider
import androidx.compose.ui.window.PopupProperties
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

private data class Msg(
    val id: Long, val mine: Boolean, val text: String, val replyTo: Long, val time: Long,
    val delivered: Long, val seen: Long, val reactions: List<String>,
    val edited: Boolean = false, val cid: String? = null
)

private fun emojis(a: JSONArray) = List(a.length()) { a.getJSONObject(it).getString("emoji") }

private fun JSONObject.toMsg() = Msg(
    getLong("id"), getBoolean("mine"), getString("text"), optLong("replyTo"), getLong("time"),
    optLong("delivered"), optLong("seen"), emojis(getJSONArray("reactions")), optBoolean("edited")
)

private fun isMedia(text: String) = photoId(text) != null || voiceId(text) != null

@Composable
fun ChatScreen(token: String, peer: Peer, openProfile: (Int) -> Unit, back: () -> Unit) {
    val messages = remember { mutableStateListOf<Msg>() }
    val translations = remember { mutableStateMapOf<Long, Translated>() }
    val revealed = remember { mutableStateListOf<Long>() }
    var ver by remember { mutableLongStateOf(0L) }
    var ask by remember { mutableStateOf<Ask?>(null) }
    var choosingQuick by remember { mutableStateOf(false) }
    var friendHere by remember { mutableStateOf(false) }
    var tool by remember { mutableStateOf("") }
    var notice by remember { mutableStateOf("") }
    var secret by remember { mutableStateOf(false) }
    var sending by remember { mutableIntStateOf(0) }
    var draft by remember { mutableStateOf("") }
    var reply by remember { mutableStateOf<Msg?>(null) }
    var editing by remember { mutableStateOf<Msg?>(null) }
    var forwarding by remember { mutableStateOf<Msg?>(null) }
    var friends by remember { mutableStateOf(listOf<Person>()) }
    var selected by remember { mutableStateOf<Msg?>(null) }
    var details by remember { mutableStateOf<Msg?>(null) }
    var translating by remember { mutableStateOf<Msg?>(null) }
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
    fun here(on: Boolean, asks: Boolean) =
        Realtime.send(event("here").put("to", peer.id).put("on", on).put("ask", asks))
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
    fun sureRelation(label: String, field: String, value: Boolean) {
        ask = Ask("$label?", "$label ${peer.name}?", label) { relation(field, value) }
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
        messages.add(Msg(-System.nanoTime(), true, text, replyId, System.currentTimeMillis(), 0, 0, emptyList(), cid = cid))
        reply = null
        return true
    }

    // Pictures and voice go over HTTP, which also works while the socket is reconnecting.
    suspend fun post(to: Int, text: String, replyTo: Long = 0L) {
        Api.post("send", JSONObject().put("to", to).put("text", text).put("replyTo", replyTo), token)
    }

    fun sendPhotos(uris: List<Uri>) {
        scope.launch {
            var replyId = reply?.id ?: 0L
            reply = null
            sending += uris.size
            uris.forEach { uri ->
                runCatching { post(peer.id, uploadPhoto(context, uri, token), replyId) }
                    .onFailure { error = it.message ?: "Could not send the picture" }
                replyId = 0L
                sending--
            }
        }
    }

    fun sendVoice(file: File) {
        scope.launch {
            val replyId = reply?.id ?: 0L
            reply = null
            sending++
            runCatching { post(peer.id, uploadVoice(file, token), replyId) }
                .onFailure { error = it.message ?: "Could not send the voice message" }
            sending--
        }
    }

    fun saveEdit(edit: Msg, text: String) {
        scope.launch {
            runCatching { Api.post("edit", JSONObject().put("id", edit.id).put("text", text), token) }
                .onSuccess {
                    val i = messages.indexOfFirst { it.id == edit.id }
                    if (i >= 0) messages[i] = messages[i].copy(
                        text = (if (edit.text.startsWith(SNOW)) SNOW else "") + text, edited = true
                    )
                    translations.remove(edit.id)
                    editing = null
                    draft = ""
                }
                .onFailure { error = it.message ?: "" }
        }
    }

    fun send() {
        val edit = editing
        if (draft.isBlank()) return
        if (edit != null) {
            val text = draft.trim()
            ask = Ask("Save changes?", "The message will be updated for both of you.", "Save") { saveEdit(edit, text) }
        } else if (deliver((if (secret) SNOW else "") + draft.trim().take(3990))) {
            draft = ""
            secret = false
        }
    }

    DisposableEffect(Unit) {
        onDispose { here(false, false) }
    }

    LaunchedEffect(Unit) {
        relation()
        launch {
            runCatching { ver = JSONObject(Api.get("profile/full?id=${peer.id}", token)).optLong("ver") }
        }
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
                "edited" -> {
                    val id = e.getLong("id")
                    val i = messages.indexOfFirst { it.id == id }
                    if (i >= 0) messages[i] = messages[i].copy(text = e.getString("text"), edited = true)
                    translations.remove(id)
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

    LaunchedEffect(forwarding) {
        if (forwarding != null) runCatching {
            people(JSONObject(Api.get("friend/list", token)).getJSONArray("friends"))
        }.onSuccess { found -> friends = found.filter { !it.private } }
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
    }

    fun touch() {
        val now = System.currentTimeMillis()
        if (now - lastTouch < 2000) return
        lastTouch = now
        notice = if (friendHere && Realtime.send(event("touch").put("to", peer.id))) "💓 Touch sent"
        else "Your friend must be in this chat"
    }

    fun sureDelete(m: Msg, all: Boolean) {
        selected = null
        ask = Ask(
            "Delete message?",
            if (all) "It will be removed for both of you." else "It will be removed for you only.",
            "Delete"
        ) {
            if (!Realtime.send(event("delete").put("id", m.id).put("all", all))) error = "Not connected. Try again."
        }
    }

    val popup: @Composable (Msg) -> Unit = { m ->
        val hidden = !m.mine && m.text.startsWith(SNOW) && m.id !in revealed
        val media = isMedia(m.text)
        MessageMenu(m.mine, { selected = null }, { react(m, it) }) {
            Text(clock(m.time), Modifier.padding(18.dp, 8.dp), fontSize = 12.sp)
            Option("↩️", "Reply") { editing = null; reply = m; selected = null }
            if (!hidden) Option("➦", "Forward") { forwarding = m; selected = null }
            if (!hidden && !media) {
                if (m.mine) Option("✏️", "Edit") {
                    editing = m; reply = null; secret = false; draft = plain(m.text); selected = null
                }
                Option("📋", "Copy") { clipboard.setText(AnnotatedString(plain(m.text))); selected = null }
                Option("🌐", "Translate") { translating = m; selected = null }
                Option("🫙", "Save to memory jar") {
                    selected = null
                    scope.launch {
                        runCatching { Api.post("jar/add", JSONObject().put("id", m.id), token) }
                            .onSuccess { notice = "🫙 Saved to memory jar" }
                            .onFailure { error = it.message ?: "" }
                    }
                }
            }
            Option("ℹ️", "Details") { details = m; selected = null }
            Option("✖️", "Remove my reaction") { react(m, "") }
            Option("🗑️", "Delete for me") { sureDelete(m, false) }
            if (m.mine) Option("🗑️", "Delete for everyone") { sureDelete(m, true) }
        }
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
            Row(
                Modifier.weight(1f).clickable { openProfile(peer.id) },
                verticalAlignment = Alignment.CenterVertically
            ) {
                PhotoAvatar(token, peer.id, ver, peer.name, 44)
                Column(Modifier.padding(start = 10.dp)) {
                    Text(peer.name + if (muted) " 🔇" else "", fontWeight = FontWeight.Bold, maxLines = 1)
                    Text(
                        when {
                            showTyping -> "typing…"
                            online -> "● online"
                            lastSeen > 0 -> "last seen ${fullTime(lastSeen)}"
                            else -> "@${peer.username}"
                        },
                        fontSize = 12.sp, maxLines = 1,
                        color = if (showTyping || online) Accent else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            Text("💓", Modifier.bounce { touch() }.padding(8.dp), fontSize = 20.sp)
            Box {
                Icon({ menu = true }) {
                    listOf(.2f, .5f, .8f).forEach {
                        drawCircle(ink, 2.2.dp.toPx(), Offset(size.width / 2, size.height * it))
                    }
                }
                DropdownMenu(menu, { menu = false }) {
                    DropdownMenuItem(text = { Text("👤 View profile") }, onClick = { menu = false; openProfile(peer.id) })
                    DropdownMenuItem(
                        text = { Text("${Quick.emoji} Change quick emoji") },
                        onClick = { menu = false; choosingQuick = true })
                    listOf("later" to "⏰ Send later / Time capsule", "jar" to "🫙 Memory jar", "tree" to "🌳 Friendship tree")
                        .forEach { (key, label) ->
                            DropdownMenuItem(text = { Text(label) }, onClick = { menu = false; tool = key })
                        }
                    DropdownMenuItem(
                        text = { Text(if (muted) "Unmute" else "Mute") },
                        onClick = { menu = false; sureRelation(if (muted) "Unmute" else "Mute", "muted", !muted) })
                    DropdownMenuItem(
                        text = { Text(if (restricted) "Unrestrict" else "Restrict") },
                        onClick = {
                            menu = false
                            sureRelation(if (restricted) "Unrestrict" else "Restrict", "restricted", !restricted)
                        })
                    DropdownMenuItem(
                        text = { Text(if (blocked) "Unblock" else "Block") },
                        onClick = { menu = false; sureRelation(if (blocked) "Unblock" else "Block", "blocked", !blocked) })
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
                    val before = shown.getOrNull(i + 1)
                    Column(Modifier.fillMaxWidth()) {
                        if (before == null || day(before.time) != day(m.time)) Text(
                            day(m.time),
                            Modifier.align(Alignment.CenterHorizontally).padding(8.dp)
                                .glass(CircleShape).padding(14.dp, 4.dp),
                            fontSize = 12.sp
                        )
                        Box(Modifier.fillMaxWidth()) {
                            Bubble(
                                token, m, quoted, translations[m.id],
                                frozen = !m.mine && m.text.startsWith(SNOW) && m.id !in revealed,
                                reveal = { if (m.id !in revealed) revealed.add(m.id) },
                                toggle = {
                                    translations[m.id]?.let { translations[m.id] = it.copy(showing = !it.showing) }
                                }
                            ) { if (m.id > 0) selected = m }
                            if (selected?.id == m.id) popup(m)
                        }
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
        if (sending > 0) {
            Text("Sending $sending…", Modifier.padding(horizontal = 16.dp), fontSize = 12.sp)
            LinearProgressIndicator(Modifier.fillMaxWidth())
        }

        if (blocked) {
            TextButton(
                onClick = { sureRelation("Unblock", "blocked", false) },
                modifier = Modifier.fillMaxWidth().padding(12.dp)
            ) { Text("You blocked this user. Tap to unblock") }
        } else {
            val target = editing ?: reply
            if (target != null) Row(
                Modifier.fillMaxWidth().padding(14.dp, 0.dp).glass(RoundedCornerShape(18.dp)).padding(start = 14.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    (if (editing != null) "✏️ Editing: " else "↩ ") + preview(target.text),
                    Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis, color = Accent
                )
                TextButton(onClick = {
                    if (editing != null) draft = ""
                    editing = null
                    reply = null
                }) { Text("✕") }
            }
            Composer(
                draft = draft,
                onDraft = {
                    draft = it.take(3990)
                    val now = System.currentTimeMillis()
                    if (now - lastTyping > 2000) {
                        lastTyping = now
                        Realtime.send(event("typing").put("to", peer.id))
                    }
                },
                secret = secret, onSecret = { secret = !secret }, editing = editing != null,
                onSend = { send() }, onQuick = { deliver(it) },
                onPhotos = { sendPhotos(it) }, onVoice = { sendVoice(it) }
            )
        }
    }

    when (tool) {
        "later" -> ScheduleDialog(token, peer) { tool = "" }
        "jar" -> JarDialog(token, peer) { tool = "" }
        "tree" -> TreeDialog(token, peer) { tool = "" }
    }
    if (choosingQuick) QuickEmojiDialog { choosingQuick = false }

    forwarding?.let { m ->
        AlertDialog(
            onDismissRequest = { forwarding = null },
            confirmButton = { TextButton(onClick = { forwarding = null }) { Text("Cancel") } },
            title = { Text("Forward to") },
            text = {
                Column(Modifier.heightIn(max = 360.dp).verticalScroll(rememberScrollState())) {
                    if (friends.isEmpty()) Text("No friends found.")
                    friends.forEach { p ->
                        Row(
                            Modifier.fillMaxWidth().clickable {
                                forwarding = null
                                ask = Ask("Forward message?", "Send it to ${p.peer.name}?", "Forward") {
                                    scope.launch {
                                        runCatching { post(p.peer.id, plain(m.text)) }
                                            .onSuccess { notice = "Forwarded to ${p.peer.name}" }
                                            .onFailure { error = it.message ?: "" }
                                    }
                                }
                            }.padding(vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            PhotoAvatar(token, p.peer.id, p.ver, p.peer.name, 40)
                            Text(p.peer.name, Modifier.padding(start = 12.dp))
                        }
                    }
                }
            }
        )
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
    ConfirmDialog(ask) { ask = null }
}

/** Instagram style menu that opens beside the pressed message. */
@Composable
private fun MessageMenu(
    mine: Boolean, close: () -> Unit, react: (String) -> Unit, options: @Composable ColumnScope.() -> Unit
) {
    var all by remember { mutableStateOf(false) }
    val position = remember(mine) {
        object : PopupPositionProvider {
            override fun calculatePosition(
                anchorBounds: IntRect, windowSize: IntSize,
                layoutDirection: LayoutDirection, popupContentSize: IntSize
            ): IntOffset {
                val x = if (mine) windowSize.width - popupContentSize.width - 24 else 24
                val lowest = maxOf(0, windowSize.height - popupContentSize.height - 60)
                return IntOffset(maxOf(0, x), (anchorBounds.top - 160).coerceIn(0, lowest))
            }
        }
    }
    val solid = MaterialTheme.colorScheme.surfaceContainerHigh
    Popup(position, onDismissRequest = close, properties = PopupProperties(focusable = true)) {
        Column(horizontalAlignment = if (mine) Alignment.End else Alignment.Start) {
            Row(Modifier.background(solid, CircleShape).padding(12.dp, 8.dp)) {
                listOf("❤️", "😂", "😮", "😢", "😡", "👍").forEach {
                    Text(it, Modifier.bounce { react(it) }.padding(horizontal = 4.dp), fontSize = 26.sp)
                }
                Text(
                    "➕", Modifier.clickable { all = !all }.padding(horizontal = 4.dp),
                    fontSize = 22.sp, color = MaterialTheme.colorScheme.onSurface
                )
            }
            Spacer(Modifier.height(8.dp))
            Surface(shape = RoundedCornerShape(24.dp), color = solid, shadowElevation = 12.dp) {
                if (all) EmojiGrid(Modifier.width(300.dp)) { react(it) }
                else Column(
                    Modifier.width(230.dp).heightIn(max = 380.dp).verticalScroll(rememberScrollState()),
                    content = options
                )
            }
        }
    }
}

@Composable
private fun Icon(onClick: () -> Unit, draw: DrawScope.() -> Unit) {
    Box(Modifier.size(40.dp).bounce(onClick), contentAlignment = Alignment.Center) {
        Canvas(Modifier.size(20.dp), draw)
    }
}

@Composable
private fun Option(icon: String, text: String, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(18.dp, 11.dp)) {
        Text(icon, Modifier.width(34.dp), fontSize = 16.sp)
        Text(text, fontSize = 16.sp)
    }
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

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun Bubble(
    token: String, m: Msg, quoted: Msg?, translated: Translated?, frozen: Boolean,
    reveal: () -> Unit, toggle: () -> Unit, onLong: () -> Unit
) {
    val scheme = MaterialTheme.colorScheme
    val snow = m.text.startsWith(SNOW)
    val image = photoId(m.text)
    val audio = voiceId(m.text)
    val big = !snow && m.replyTo == 0L && translated == null && isEmojiOnly(m.text)
    val ink = if (m.mine && !big) Color.White else scheme.onSurface
    val soft = if (m.mine && !big) Color.White.copy(alpha = 0.8f) else scheme.onSurfaceVariant
    val shape = if (m.mine) RoundedCornerShape(22.dp, 22.dp, 6.dp, 22.dp)
    else RoundedCornerShape(22.dp, 22.dp, 22.dp, 6.dp)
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
                .then(if (big) Modifier else Modifier.bubble(m.mine, shape))
                .combinedClickable(onClick = {}, onLongClick = onLong)
                .padding(14.dp, 8.dp)
        ) {
            if (m.replyTo > 0) Text(
                "┃ " + (quoted?.let { preview(it.text) } ?: "Original message"),
                maxLines = 1, overflow = TextOverflow.Ellipsis, color = soft, fontSize = 13.sp
            )
            CompositionLocalProvider(LocalContentColor provides ink) {
                when {
                    image != null -> ChatImage(token, image, onLong)
                    audio != null -> VoicePlayer(token, audio)
                    big -> Text(m.text, fontSize = 42.sp)
                    else -> Box {
                        Text(
                            (if (snow && !frozen) "❄️ " else "") +
                                if (translated?.showing == true) translated.text else plain(m.text),
                            if (snow) Modifier.widthIn(min = 170.dp).padding(vertical = 8.dp) else Modifier,
                            color = ink, fontSize = 16.sp
                        )
                        if (frozen) Frost(Modifier.matchParentSize(), reveal)
                    }
                }
            }
            if (translated != null) Text(
                if (translated.showing) "Show original · Translated by Google" else "Show translation",
                Modifier.clickable(onClick = toggle).padding(vertical = 4.dp),
                color = ink, fontSize = 12.sp, fontWeight = FontWeight.Bold
            )
            Row(Modifier.align(Alignment.End), verticalAlignment = Alignment.CenterVertically) {
                Text((if (m.edited) "edited · " else "") + clock(m.time), fontSize = 10.sp, color = soft)
                if (m.mine) Text(
                    when {
                        m.id < 0 -> "  🕓"
                        m.delivered > 0 || m.seen > 0 -> "  ✓✓"
                        else -> "  ✓"
                    },
                    fontSize = 12.sp, fontWeight = FontWeight.Bold,
                    color = if (m.seen > 0) Color(0xFF4FC3FF) else soft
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
