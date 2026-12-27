package com.op.messenger

import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/** The open group is drawn by MainActivity so the keyboard and system bars fit. */
object GroupNav {
    var open by mutableStateOf<Pair<Long, String>?>(null)
}

private fun rows(a: JSONArray) = List(a.length()) { a.getJSONObject(it) }

@Composable
fun GroupList(token: String) {
    var groups by remember { mutableStateOf(listOf<JSONObject>()) }
    var creating by remember { mutableStateOf(false) }
    var reload by remember { mutableIntStateOf(0) }
    var error by remember { mutableStateOf("") }

    LaunchedEffect(Unit) {
        Realtime.events.collect { if (it.optString("t") == "group") reload++ }
    }
    LaunchedEffect(reload, GroupNav.open, Realtime.connected) {
        runCatching { rows(JSONArray(Api.get("group/list", token))) }
            .onSuccess { groups = it; error = "" }.onFailure { error = it.message ?: "" }
    }

    Column(Modifier.fillMaxWidth().padding(14.dp, 0.dp)) {
        Button(onClick = { creating = true }, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(10.dp)) {
            Text("➕ New group")
        }
        if (error.isNotEmpty()) Text(error, color = MaterialTheme.colorScheme.error)
        if (groups.isEmpty()) Text("No groups yet.", Modifier.padding(24.dp))
        groups.forEach { g ->
            Row(
                Modifier.fillMaxWidth().padding(vertical = 5.dp).glass(RoundedCornerShape(24.dp))
                    .clickable { GroupNav.open = g.getLong("id") to g.getString("name") }.padding(12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Avatar(g.getString("name").take(1).uppercase(), 54)
                Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                    Text(g.getString("name"), fontWeight = FontWeight.Bold, maxLines = 1)
                    Text(preview(g.getString("last")), maxLines = 1, overflow = TextOverflow.Ellipsis, fontSize = 14.sp)
                }
                Column(horizontalAlignment = Alignment.End) {
                    Text(clock(g.getLong("time")), fontSize = 11.sp)
                    if (g.getInt("unread") > 0) Badge { Text("${g.getInt("unread")}") }
                }
            }
        }
    }

    if (creating) CreateGroup(token) { creating = false; reload++ }
}

@Composable
private fun CreateGroup(token: String, close: () -> Unit) {
    var name by remember { mutableStateOf("") }
    var friends by remember { mutableStateOf(listOf<Person>()) }
    val chosen = remember { mutableStateListOf<Int>() }
    var error by remember { mutableStateOf("") }
    val scope = rememberCoroutineScope()

    LaunchedEffect(Unit) {
        runCatching { people(JSONObject(Api.get("friend/list", token)).getJSONArray("friends")) }
            .onSuccess { list -> friends = list.filter { !it.private } }
    }
    AlertDialog(
        onDismissRequest = close,
        dismissButton = { TextButton(onClick = close) { Text("Cancel") } },
        confirmButton = {
            TextButton(enabled = name.isNotBlank() && chosen.isNotEmpty(), onClick = {
                scope.launch {
                    runCatching {
                        Api.post(
                            "group/create",
                            JSONObject().put("name", name).put("members", JSONArray(chosen.toList())), token
                        )
                    }.onSuccess { close() }.onFailure { error = it.message ?: "" }
                }
            }) { Text("Create") }
        },
        title = { Text("New group") },
        text = {
            Column(Modifier.heightIn(max = 380.dp).verticalScroll(rememberScrollState())) {
                Box4(name, { name = it.take(40) }, "Group name")
                if (friends.isEmpty()) Text("Follow some people first.")
                friends.forEach { p ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(p.peer.id in chosen, {
                            if (it) chosen.add(p.peer.id) else chosen.remove(p.peer.id)
                        })
                        Text(p.peer.name)
                    }
                }
                if (error.isNotEmpty()) Text(error, color = MaterialTheme.colorScheme.error)
            }
        }
    )
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun GroupChat(token: String, gid: Long, name: String, openProfile: (Int) -> Unit, close: () -> Unit) {
    var messages by remember { mutableStateOf(listOf<JSONObject>()) }
    val translations = remember { mutableStateMapOf<Long, Translated>() }
    var draft by remember { mutableStateOf("") }
    var selected by remember { mutableStateOf<JSONObject?>(null) }
    var reply by remember { mutableStateOf<JSONObject?>(null) }
    var editing by remember { mutableStateOf<JSONObject?>(null) }
    var forwarding by remember { mutableStateOf<JSONObject?>(null) }
    var translating by remember { mutableStateOf<JSONObject?>(null) }
    var friends by remember { mutableStateOf(listOf<Person>()) }
    var ask by remember { mutableStateOf<Ask?>(null) }
    var choosingQuick by remember { mutableStateOf(false) }
    var menu by remember { mutableStateOf(false) }
    var owner by remember { mutableStateOf(false) }
    var info by remember { mutableStateOf(false) }
    var reload by remember { mutableIntStateOf(0) }
    var sending by remember { mutableIntStateOf(0) }
    var error by remember { mutableStateOf("") }
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current

    BackHandler(onBack = close)
    LaunchedEffect(Unit) {
        Notify.clear(context, -gid.toInt())
        Badges.refresh(token)
        runCatching { owner = JSONObject(Api.get("group/info?gid=$gid", token)).getBoolean("owner") }
        Realtime.events.collect {
            if (it.optString("t") == "group" && it.optLong("gid") == gid) reload++
        }
    }
    LaunchedEffect(reload, Realtime.connected) {
        runCatching { rows(JSONArray(Api.get("group/messages?gid=$gid", token))) }
            .onSuccess { messages = it }.onFailure { error = it.message ?: "" }
    }
    LaunchedEffect(forwarding) {
        if (forwarding != null) runCatching {
            people(JSONObject(Api.get("friend/list", token)).getJSONArray("friends"))
        }.onSuccess { found -> friends = found.filter { !it.private } }
    }

    fun post(block: suspend () -> Unit) {
        scope.launch {
            sending++
            runCatching { block() }.onSuccess { error = ""; reload++ }.onFailure { error = it.message ?: "" }
            sending--
        }
    }
    suspend fun send(text: String, replyTo: Long) {
        Api.post("group/send", JSONObject().put("gid", gid).put("text", text).put("replyTo", replyTo), token)
    }
    fun takeReply(): Long {
        val id = reply?.getLong("id") ?: 0L
        reply = null
        return id
    }
    fun sendText(text: String) {
        val replyTo = takeReply()
        post { send(text, replyTo) }
    }
    fun sendPhotos(uris: List<Uri>) {
        var replyTo = takeReply()
        post {
            uris.forEach {
                send(uploadPhoto(context, it, token), replyTo)
                replyTo = 0L
            }
        }
    }
    fun sendVoice(file: File) {
        val replyTo = takeReply()
        post { send(uploadVoice(file, token), replyTo) }
    }
    fun submit() {
        val text = draft.trim()
        if (text.isEmpty()) return
        val edit = editing
        if (edit != null) ask = Ask("Save changes?", "Everyone in the group will see the new text.", "Save") {
            draft = ""
            editing = null
            translations.remove(edit.getLong("id"))
            post { Api.post("group/edit", JSONObject().put("id", edit.getLong("id")).put("text", text), token) }
        } else {
            draft = ""
            sendText(text)
        }
    }
    fun react(m: JSONObject, emoji: String) {
        selected = null
        post { Api.post("group/react", JSONObject().put("id", m.getLong("id")).put("emoji", emoji), token) }
    }

    Column(Modifier.fillMaxSize()) {
        Row(
            Modifier.fillMaxWidth().padding(10.dp, 6.dp).glass(RoundedCornerShape(30.dp)).padding(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            TextButton(onClick = close) { Text("←", fontSize = 24.sp) }
            Row(Modifier.weight(1f).clickable { info = true }, verticalAlignment = Alignment.CenterVertically) {
                Avatar(name.take(1).uppercase(), 44)
                Text(name, Modifier.padding(start = 10.dp), fontWeight = FontWeight.Bold, maxLines = 1)
            }
            Box {
                TextButton(onClick = { menu = true }) { Text("⋮", fontSize = 24.sp) }
                DropdownMenu(menu, { menu = false }) {
                    DropdownMenuItem(text = { Text("👥 Members") }, onClick = { menu = false; info = true })
                    DropdownMenuItem(
                        text = { Text("${Quick.emoji} Change quick emoji") },
                        onClick = { menu = false; choosingQuick = true })
                }
            }
        }
        LazyColumn(Modifier.weight(1f).fillMaxWidth(), reverseLayout = true) {
            items(messages.asReversed(), key = { it.getLong("id") }) { m ->
                val mine = m.getBoolean("mine")
                val text = m.getString("text")
                val sender = m.optInt("uid")
                val image = photoId(text)
                val audio = voiceId(text)
                val translated = translations[m.getLong("id")]
                val quote = m.optString("quote")
                val big = quote.isEmpty() && translated == null && isEmojiOnly(text)
                val ink = if (mine && !big) Color.White else MaterialTheme.colorScheme.onSurface
                val shape = if (mine) RoundedCornerShape(22.dp, 22.dp, 6.dp, 22.dp)
                else RoundedCornerShape(22.dp, 22.dp, 22.dp, 6.dp)
                Column(
                    Modifier.fillMaxWidth().padding(12.dp, 3.dp),
                    horizontalAlignment = if (mine) Alignment.End else Alignment.Start
                ) {
                    Column(
                        Modifier.widthIn(max = 300.dp)
                            .then(if (big) Modifier else Modifier.bubble(mine, shape))
                            .combinedClickable(onClick = {}, onLongClick = { selected = m })
                            .padding(14.dp, 8.dp)
                    ) {
                        if (!mine) Row(
                            Modifier.clickable { if (sender > 0) openProfile(sender) },
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(m.getString("sender"), color = Accent, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                            if (sender in Badges.ids) Verified(13)
                        }
                        if (quote.isNotEmpty()) Text(
                            "┃ ${preview(quote)}", color = ink.copy(alpha = 0.75f), fontSize = 13.sp,
                            maxLines = 1, overflow = TextOverflow.Ellipsis
                        )
                        CompositionLocalProvider(LocalContentColor provides ink) {
                            when {
                                image != null -> ChatImage(token, image) { selected = m }
                                audio != null -> VoicePlayer(token, audio)
                                big -> Text(text, fontSize = 42.sp)
                                else -> Text(
                                    if (translated?.showing == true) translated.text else plain(text),
                                    color = ink, fontSize = 16.sp
                                )
                            }
                        }
                        if (translated != null) Text(
                            if (translated.showing) "Show original · Translated by Google" else "Show translation",
                            Modifier.clickable {
                                translations[m.getLong("id")] = translated.copy(showing = !translated.showing)
                            }.padding(vertical = 4.dp),
                            color = ink, fontSize = 12.sp, fontWeight = FontWeight.Bold
                        )
                        Text(
                            (if (m.optBoolean("edited")) "edited · " else "") + clock(m.getLong("time")),
                            Modifier.align(Alignment.End), color = ink.copy(alpha = .8f), fontSize = 10.sp
                        )
                    }
                    val reactions = m.optString("reactions")
                    if (reactions.isNotEmpty()) Text(
                        reactions, Modifier.padding(horizontal = 8.dp).glass(CircleShape).padding(8.dp, 2.dp)
                    )
                }
            }
        }
        if (error.isNotEmpty()) Text(error, Modifier.padding(horizontal = 16.dp), color = MaterialTheme.colorScheme.error)
        if (sending > 0) LinearProgressIndicator(Modifier.fillMaxWidth())
        val target = editing ?: reply
        if (target != null) Row(Modifier.padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(
                (if (editing != null) "✏️ Editing: " else "↩ ${target.getString("sender")}: ") +
                    preview(target.getString("text")),
                Modifier.weight(1f), color = Accent, maxLines = 1, overflow = TextOverflow.Ellipsis
            )
            TextButton(onClick = {
                if (editing != null) draft = ""
                editing = null
                reply = null
            }) { Text("✕") }
        }
        Composer(
            draft = draft, onDraft = { draft = it.take(4000) },
            secret = false, onSecret = { error = "Secret messages work in personal chats only" },
            editing = editing != null,
            onSend = { submit() }, onQuick = { sendText(it) },
            onPhotos = { sendPhotos(it) }, onVoice = { sendVoice(it) }
        )
    }

    selected?.let { m ->
        val text = m.getString("text")
        val media = photoId(text) != null || voiceId(text) != null
        val mine = m.getBoolean("mine")
        Dialog(onDismissRequest = { selected = null }) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Surface(shape = CircleShape, color = MaterialTheme.colorScheme.surfaceContainerHigh) {
                    Row(Modifier.padding(12.dp, 8.dp)) {
                        listOf("❤️", "😂", "😮", "😢", "😡", "👍").forEach {
                            Text(it, Modifier.bounce { react(m, it) }.padding(horizontal = 4.dp), fontSize = 26.sp)
                        }
                    }
                }
                Spacer(Modifier.height(8.dp))
                Surface(shape = RoundedCornerShape(24.dp), color = MaterialTheme.colorScheme.surfaceContainerHigh) {
                    Column(Modifier.width(240.dp).heightIn(max = 420.dp).verticalScroll(rememberScrollState())) {
                        Text("${m.getString("sender")} · ${fullTime(m.getLong("time"))}", Modifier.padding(18.dp, 10.dp), fontSize = 12.sp)
                        GroupOption("↩️  Reply") { editing = null; reply = m; selected = null }
                        GroupOption("➦  Forward") { forwarding = m; selected = null }
                        if (!media) {
                            if (mine) GroupOption("✏️  Edit") {
                                editing = m; reply = null; draft = plain(text); selected = null
                            }
                            GroupOption("📋  Copy") { clipboard.setText(AnnotatedString(plain(text))); selected = null }
                            GroupOption("🌐  Translate") { translating = m; selected = null }
                        }
                        GroupOption("✖️  Remove my reaction") { react(m, "") }
                        if (mine || owner) GroupOption("🗑️  Delete for everyone") {
                            selected = null
                            ask = Ask("Delete message?", "It will be removed for everyone.", "Delete") {
                                post { Api.post("group/delete", JSONObject().put("id", m.getLong("id")), token) }
                            }
                        }
                    }
                }
            }
        }
    }

    forwarding?.let { m ->
        AlertDialog(
            onDismissRequest = { forwarding = null },
            confirmButton = { TextButton(onClick = { forwarding = null }) { Text("Cancel") } },
            title = { Text("Forward to") },
            text = {
                Column(Modifier.heightIn(max = 360.dp).verticalScroll(rememberScrollState())) {
                    if (friends.isEmpty()) Text("No friends found.")
                    friends.forEach { p ->
                        GroupOption(p.peer.name) {
                            forwarding = null
                            ask = Ask("Forward message?", "Send it to ${p.peer.name}?", "Forward") {
                                post {
                                    Api.post("send", JSONObject().put("to", p.peer.id).put("text", plain(m.getString("text"))), token)
                                }
                            }
                        }
                    }
                }
            }
        )
    }

    translating?.let { m ->
        LanguageDialog(close = { translating = null }) { language ->
            translating = null
            val id = m.getLong("id")
            translations[id] = Translated("Translating…")
            scope.launch {
                runCatching { translate(plain(m.getString("text")), language) }
                    .onSuccess { translations[id] = Translated(it) }
                    .onFailure { translations.remove(id); error = it.message ?: "Translation failed" }
            }
        }
    }

    if (choosingQuick) QuickEmojiDialog { choosingQuick = false }
    if (info) GroupInfo(token, gid, { info = false }, { info = false; openProfile(it) }) { info = false; close() }
    ConfirmDialog(ask) { ask = null }
}

@Composable
private fun GroupOption(text: String, onClick: () -> Unit) {
    Text(text, Modifier.fillMaxWidth().clickable(onClick = onClick).padding(18.dp, 12.dp), fontSize = 16.sp)
}

@Composable
private fun GroupInfo(token: String, gid: Long, close: () -> Unit, openProfile: (Int) -> Unit, left: () -> Unit) {
    var data by remember { mutableStateOf<JSONObject?>(null) }
    var friends by remember { mutableStateOf(listOf<Person>()) }
    var ask by remember { mutableStateOf<Ask?>(null) }
    var reload by remember { mutableIntStateOf(0) }
    var error by remember { mutableStateOf("") }
    val scope = rememberCoroutineScope()

    LaunchedEffect(reload) {
        runCatching {
            data = JSONObject(Api.get("group/info?gid=$gid", token))
            friends = people(JSONObject(Api.get("friend/list", token)).getJSONArray("friends"))
        }.onFailure { error = it.message ?: "" }
    }
    fun post(path: String, body: JSONObject, done: () -> Unit = { reload++ }) {
        scope.launch {
            runCatching { Api.post(path, body.put("gid", gid), token) }
                .onSuccess { done() }.onFailure { error = it.message ?: "" }
        }
    }

    val members = data?.optJSONArray("members")?.let { rows(it) }.orEmpty()
    val owner = data?.optBoolean("owner") == true
    AlertDialog(
        onDismissRequest = close,
        confirmButton = { TextButton(onClick = close) { Text("Close") } },
        dismissButton = {
            TextButton(onClick = {
                ask = Ask("Leave group?", "You will stop receiving its messages.", "Leave") {
                    post("group/leave", JSONObject(), left)
                }
            }) { Text("Leave group") }
        },
        title = { Text("${data?.optString("name") ?: ""} (${members.size})") },
        text = {
            Column(Modifier.heightIn(max = 380.dp).verticalScroll(rememberScrollState())) {
                members.forEach { m ->
                    val full = "${m.getString("first")} ${m.getString("last")}"
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Row(
                            Modifier.weight(1f).clickable { openProfile(m.getInt("id")) }.padding(vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            PhotoAvatar(token, m.getInt("id"), m.optLong("ver"), full, 36)
                            Text(full + if (m.optBoolean("me")) " (You)" else "", Modifier.padding(start = 10.dp))
                        }
                        if (owner && !m.optBoolean("me")) TextButton(onClick = {
                            ask = Ask("Remove member?", "$full will leave the group.", "Remove") {
                                post("group/remove", JSONObject().put("uid", m.getInt("id")))
                            }
                        }) { Text("Remove") }
                    }
                }
                if (owner) {
                    val ids = members.map { it.getInt("id") }.toSet()
                    friends.filter { it.peer.id !in ids && !it.private }.forEach { p ->
                        TextButton(onClick = {
                            ask = Ask("Add member?", "Add ${p.peer.name} to the group?", "Add") {
                                post("group/add", JSONObject().put("uid", p.peer.id))
                            }
                        }) { Text("➕ Add ${p.peer.name}") }
                    }
                }
                if (error.isNotEmpty()) Text(error, color = MaterialTheme.colorScheme.error)
            }
        }
    )
    ConfirmDialog(ask) { ask = null }
}
