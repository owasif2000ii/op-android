package com.op.messenger

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject

private fun rows(a: JSONArray) = List(a.length()) { a.getJSONObject(it) }

@Composable
fun GroupList(token: String) {
    var groups by remember { mutableStateOf(listOf<JSONObject>()) }
    var open by remember { mutableStateOf<Pair<Long, String>?>(null) }
    var creating by remember { mutableStateOf(false) }
    var reload by remember { mutableIntStateOf(0) }
    var error by remember { mutableStateOf("") }

    LaunchedEffect(Unit) {
        Realtime.events.collect { if (it.optString("t") == "group") reload++ }
    }
    LaunchedEffect(reload, open, Realtime.connected) {
        runCatching { rows(JSONArray(Api.get("group/list", token))) }
            .onSuccess { groups = it; error = "" }.onFailure { error = it.message ?: "" }
    }

    Column(Modifier.fillMaxWidth().padding(14.dp, 0.dp)) {
        Button(onClick = { creating = true }, modifier = Modifier.fillMaxWidth()) { Text("➕ New group") }
        if (error.isNotEmpty()) Text(error, color = MaterialTheme.colorScheme.error)
        if (groups.isEmpty()) Text("No groups yet.", Modifier.padding(24.dp))
        groups.forEach { g ->
            Row(
                Modifier.fillMaxWidth().padding(vertical = 5.dp).glass(RoundedCornerShape(24.dp))
                    .clickable { open = g.getLong("id") to g.getString("name") }.padding(12.dp),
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
    open?.let { (id, name) -> GroupChat(token, id, name) { open = null } }
}

@Composable
private fun CreateGroup(token: String, close: () -> Unit) {
    var name by remember { mutableStateOf("") }
    var friends by remember { mutableStateOf(listOf<com.op.messenger.Person>()) }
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
                if (friends.isEmpty()) Text("Add some friends first.")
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

@Composable
private fun GroupChat(token: String, gid: Long, name: String, close: () -> Unit) {
    var messages by remember { mutableStateOf(listOf<JSONObject>()) }
    var draft by remember { mutableStateOf("") }
    var selected by remember { mutableStateOf<JSONObject?>(null) }
    var reply by remember { mutableStateOf<JSONObject?>(null) }
    var owner by remember { mutableStateOf(false) }
    var info by remember { mutableStateOf(false) }
    var reload by remember { mutableIntStateOf(0) }
    var sending by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf("") }
    val scope = rememberCoroutineScope()
    val context = LocalContext.current

    LaunchedEffect(Unit) {
        Notify.clear(context, -gid.toInt())
        runCatching { owner = JSONObject(Api.get("group/info?gid=$gid", token)).getBoolean("owner") }
        Realtime.events.collect {
            if (it.optString("t") == "group" && it.optLong("gid") == gid) reload++
        }
    }
    LaunchedEffect(reload, Realtime.connected) {
        runCatching { rows(JSONArray(Api.get("group/messages?gid=$gid", token))) }
            .onSuccess { messages = it }.onFailure { error = it.message ?: "" }
    }

    fun post(block: suspend () -> Unit) {
        scope.launch {
            sending = true
            runCatching { block() }.onSuccess { error = ""; reload++ }.onFailure { error = it.message ?: "" }
            sending = false
        }
    }
    suspend fun send(text: String) {
        Api.post(
            "group/send",
            JSONObject().put("gid", gid).put("text", text).put("replyTo", reply?.getLong("id") ?: 0L), token
        )
        reply = null
    }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) post { send(uploadPhoto(context, uri, token)) }
    }

    Dialog(
        onDismissRequest = close,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)
    ) {
        Column(
            Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).safeDrawingPadding()
        ) {
            CompositionLocalProvider(LocalContentColor provides MaterialTheme.colorScheme.onBackground) {
                Row(
                    Modifier.fillMaxWidth().padding(10.dp, 6.dp).glass(RoundedCornerShape(30.dp)).padding(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TextButton(onClick = close) { Text("←", fontSize = 24.sp) }
                    Avatar(name.take(1).uppercase(), 44)
                    Text(name, Modifier.weight(1f).padding(start = 10.dp), fontWeight = FontWeight.Bold)
                    TextButton(onClick = { info = true }) { Text("👥") }
                }
                LazyColumn(Modifier.weight(1f).fillMaxWidth(), reverseLayout = true) {
                    items(messages.asReversed(), key = { it.getLong("id") }) { m ->
                        val mine = m.getBoolean("mine")
                        val text = m.getString("text")
                        val ink = if (mine) Color.White else MaterialTheme.colorScheme.onBackground
                        Column(
                            Modifier.fillMaxWidth().padding(12.dp, 3.dp),
                            horizontalAlignment = if (mine) Alignment.End else Alignment.Start
                        ) {
                            Column(
                                Modifier.widthIn(max = 300.dp)
                                    .background(
                                        if (mine) Brush.linearGradient(listOf(Accent, Pink))
                                        else SolidColor(Accent.copy(alpha = 0.16f)),
                                        RoundedCornerShape(22.dp)
                                    )
                                    .clickable { selected = m }.padding(15.dp, 9.dp)
                            ) {
                                if (!mine) Text(m.getString("sender"), color = Accent, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                                val quote = m.optString("quote")
                                if (quote.isNotEmpty()) Text(
                                    "┃ ${preview(quote)}", color = ink.copy(alpha = 0.75f), fontSize = 13.sp,
                                    maxLines = 1, overflow = TextOverflow.Ellipsis
                                )
                                val image = photoId(text)
                                if (image != null) ChatImage(token, image) { selected = m }
                                else Text(plain(text), color = ink)
                                Text(clock(m.getLong("time")), Modifier.align(Alignment.End), color = ink, fontSize = 11.sp)
                            }
                            val reactions = m.optString("reactions")
                            if (reactions.isNotEmpty()) Text(
                                reactions, Modifier.padding(horizontal = 8.dp).glass(CircleShape).padding(8.dp, 2.dp)
                            )
                        }
                    }
                }
                if (error.isNotEmpty()) Text(error, Modifier.padding(horizontal = 16.dp), color = MaterialTheme.colorScheme.error)
                if (sending) LinearProgressIndicator(Modifier.fillMaxWidth())
                reply?.let { r ->
                    Row(Modifier.padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            "↩ ${r.getString("sender")}: ${preview(r.getString("text"))}",
                            Modifier.weight(1f), color = Accent, maxLines = 1, overflow = TextOverflow.Ellipsis
                        )
                        TextButton(onClick = { reply = null }) { Text("✕") }
                    }
                }
                Row(Modifier.padding(10.dp), verticalAlignment = Alignment.Bottom) {
                    Row(
                        Modifier.weight(1f).glass(RoundedCornerShape(28.dp)).padding(6.dp),
                        verticalAlignment = Alignment.Bottom
                    ) {
                        Box(
                            Modifier.size(40.dp).clickable {
                                picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                            }, contentAlignment = Alignment.Center
                        ) { Text("📷", fontSize = 20.sp) }
                        BasicTextField(
                            draft, { draft = it.take(4000) }, Modifier.weight(1f).padding(8.dp, 9.dp),
                            textStyle = TextStyle(color = MaterialTheme.colorScheme.onBackground, fontSize = 17.sp),
                            cursorBrush = SolidColor(Accent), maxLines = 5,
                            decorationBox = { field ->
                                if (draft.isEmpty()) Text("Message…")
                                field()
                            }
                        )
                    }
                    Button(
                        enabled = draft.isNotBlank() && !sending, shape = CircleShape,
                        modifier = Modifier.padding(start = 8.dp).height(52.dp),
                        onClick = {
                            val text = draft
                            post { send(text); draft = "" }
                        }
                    ) { Text("➤") }
                }
            }
        }
    }

    selected?.let { m ->
        fun react(emoji: String) {
            selected = null
            post { Api.post("group/react", JSONObject().put("id", m.getLong("id")).put("emoji", emoji), token) }
        }
        AlertDialog(
            onDismissRequest = { selected = null },
            title = { Text("${m.getString("sender")} · ${clock(m.getLong("time"))}") },
            text = {
                Column {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        listOf("👍", "❤️", "😂", "😮", "😢", "🔥").forEach {
                            Text(it, Modifier.clickable { react(it) }, fontSize = 26.sp)
                        }
                    }
                    TextButton(onClick = { react("") }) { Text("Remove my reaction") }
                    TextButton(onClick = { reply = m; selected = null }) { Text("↩ Reply") }
                    if (m.getBoolean("mine") || owner) TextButton(onClick = {
                        selected = null
                        post { Api.post("group/delete", JSONObject().put("id", m.getLong("id")), token) }
                    }) { Text("🗑 Delete") }
                }
            },
            confirmButton = { TextButton(onClick = { selected = null }) { Text("Close") } }
        )
    }
    if (info) GroupInfo(token, gid, { info = false }) { info = false; close() }
}

@Composable
private fun GroupInfo(token: String, gid: Long, close: () -> Unit, left: () -> Unit) {
    var data by remember { mutableStateOf<JSONObject?>(null) }
    var friends by remember { mutableStateOf(listOf<com.op.messenger.Person>()) }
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
            TextButton(onClick = { post("group/leave", JSONObject(), left) }) { Text("Leave group") }
        },
        title = { Text("${data?.optString("name") ?: ""} (${members.size})") },
        text = {
            Column(Modifier.heightIn(max = 380.dp).verticalScroll(rememberScrollState())) {
                members.forEach { m ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            "${m.getString("first")} ${m.getString("last")}" + if (m.optBoolean("me")) " (You)" else "",
                            Modifier.weight(1f)
                        )
                        if (owner && !m.optBoolean("me")) TextButton(onClick = {
                            post("group/remove", JSONObject().put("uid", m.getInt("id")))
                        }) { Text("Remove") }
                    }
                }
                if (owner) {
                    val ids = members.map { it.getInt("id") }.toSet()
                    friends.filter { it.peer.id !in ids && !it.private }.forEach { p ->
                        TextButton(onClick = { post("group/add", JSONObject().put("uid", p.peer.id)) }) {
                            Text("➕ Add ${p.peer.name}")
                        }
                    }
                }
                if (error.isNotEmpty()) Text(error, color = MaterialTheme.colorScheme.error)
            }
        }
    )
}
