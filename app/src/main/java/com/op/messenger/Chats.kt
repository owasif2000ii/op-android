package com.op.messenger

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import java.net.URLEncoder

private data class ChatItem(
    val person: Person, val online: Boolean, val last: String, val time: Long,
    val unread: Int, val muted: Boolean, val pinned: Boolean
)

@Composable
fun ChatList(
    token: String, openPeer: (Peer) -> Unit, openChannel: () -> Unit,
    openExtras: () -> Unit, openProfile: (Int) -> Unit, startPrivate: Boolean
) {
    var chats by remember { mutableStateOf(listOf<ChatItem>()) }
    var found by remember { mutableStateOf(listOf<Person>()) }
    var query by remember { mutableStateOf("") }
    var tab by remember { mutableStateOf(if (startPrivate) "Private" else "Personal") }
    var unlocked by remember { mutableStateOf(false) }
    var chosen by remember { mutableStateOf<ChatItem?>(null) }
    var ask by remember { mutableStateOf<Ask?>(null) }
    var refresh by remember { mutableIntStateOf(0) }
    var error by remember { mutableStateOf("") }
    val scope = rememberCoroutineScope()

    LaunchedEffect(Unit) {
        Realtime.events.collect {
            if (it.optString("t") in listOf("msg", "status", "deleted", "edited", "presence", "friend")) refresh++
        }
    }

    LaunchedEffect(refresh, Realtime.connected) {
        delay(150)
        runCatching {
            val a = JSONArray(Api.get("chats", token))
            List(a.length()) { i ->
                val c = a.getJSONObject(i)
                val m = c.optJSONObject("message")
                val user = c.getJSONObject("user")
                ChatItem(
                    Person(user.toPeer(), user.optLong("ver"), "friend", c.optBoolean("private")),
                    c.optBoolean("online"),
                    if (m == null) "Say hello 👋"
                    else (if (m.optBoolean("mine")) "You: " else "") + preview(m.optString("text")),
                    m?.optLong("time") ?: 0L, c.optInt("unread"), c.optInt("muted") == 1,
                    c.optBoolean("pinned")
                )
            }
        }.onSuccess { chats = it; error = "" }.onFailure { error = it.message ?: "" }
    }

    LaunchedEffect(query, refresh) {
        if (query.trim().length < 3) { found = emptyList(); return@LaunchedEffect }
        delay(400)
        runCatching {
            people(JSONArray(Api.get("users?q=" + URLEncoder.encode(query.trim(), "UTF-8"), token)))
        }.onSuccess { found = it }
    }

    fun post(path: String, body: JSONObject) {
        scope.launch {
            runCatching { Api.post(path, body, token) }
                .onSuccess { refresh++ }.onFailure { error = it.message ?: "" }
        }
    }

    Column(Modifier.fillMaxSize()) {
        Row(Modifier.padding(20.dp, 10.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(
                    "One Peice",
                    style = TextStyle(
                        brush = Brush.linearGradient(listOf(Accent, Pink, AccentLight)),
                        fontSize = 34.sp, fontWeight = FontWeight.ExtraBold
                    )
                )
                Text(
                    if (Realtime.connected) "Your conversations" else "Connecting…",
                    color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.sp
                )
            }
            Box(Modifier.size(46.dp).bounce(openExtras).glass(CircleShape), contentAlignment = Alignment.Center) {
                Text("✨", fontSize = 22.sp)
            }
        }
        BasicTextField(
            query, { query = it },
            Modifier.fillMaxWidth().padding(horizontal = 16.dp).glass(CircleShape).padding(20.dp, 14.dp),
            singleLine = true,
            textStyle = TextStyle(color = MaterialTheme.colorScheme.onSurface, fontSize = 16.sp),
            cursorBrush = SolidColor(Accent),
            decorationBox = { field ->
                if (query.isEmpty()) Text("🔍  Search username or phone", color = MaterialTheme.colorScheme.onSurfaceVariant)
                field()
            }
        )
        Row(Modifier.padding(16.dp, 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf("Group" to "👥", "Personal" to "💬", "Private" to "🔒").forEach { (name, icon) ->
                val on = tab == name
                Box(
                    Modifier.weight(1f).bounce { tab = name; query = ""; if (name != "Private") unlocked = false }
                        .then(
                            if (on) Modifier.background(Brush.linearGradient(listOf(Accent, Pink)), CircleShape)
                            else Modifier.glass(CircleShape)
                        )
                        .padding(vertical = 10.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        "$icon $name", fontSize = 13.sp, fontWeight = FontWeight.Bold,
                        color = if (on) Color.White else MaterialTheme.colorScheme.onSurface
                    )
                }
            }
        }
        if (error.isNotEmpty()) Text(error, Modifier.padding(horizontal = 16.dp), color = MaterialTheme.colorScheme.error)

        LazyColumn(Modifier.weight(1f)) {
            if (query.isNotBlank()) {
                items(found, key = { it.peer.id }) { p ->
                    val label = when (p.state) {
                        "friend" -> if (p.private) "Private" else "Message"
                        "sent" -> "Requested"
                        "received" -> "Accept"
                        else -> "Follow"
                    }
                    Row(
                        Modifier.fillMaxWidth().clickable { openProfile(p.peer.id) }.padding(18.dp, 9.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        PhotoAvatar(token, p.peer.id, p.ver, p.peer.name)
                        Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                            Text(p.peer.name, fontWeight = FontWeight.Bold, maxLines = 1)
                            Text("@${p.peer.username}", fontSize = 13.sp)
                        }
                        Button(enabled = label != "Requested" && label != "Private", onClick = {
                            val body = JSONObject().put("peer", p.peer.id)
                            when (p.state) {
                                "friend" -> openPeer(p.peer)
                                "received" -> ask = Ask("Accept request?", "${p.peer.name} will follow you.", "Accept") {
                                    post("follow/respond", body.put("accept", true))
                                }
                                else -> post("follow", body)
                            }
                        }) { Text(label) }
                    }
                }
                if (query.trim().length >= 3 && found.isEmpty()) item {
                    Text("No user found", Modifier.padding(24.dp))
                }
            } else if (tab == "Group") {
                item { GroupList(token) }
            } else if (tab == "Private" && !unlocked) {
                item { PrivateGate(token) { unlocked = true } }
            } else {
                val shown = chats.filter { it.person.private == (tab == "Private") }
                    .sortedWith(compareByDescending<ChatItem> { it.pinned }.thenByDescending { it.time })
                if (tab == "Personal") item {
                    Line(avatar = { Avatar("OP", 54) }, title = "One Peice Official",
                        sub = "Official notices", verified = true, onClick = openChannel)
                }
                items(shown, key = { it.person.peer.id }) { c ->
                    Line(
                        avatar = { PhotoAvatar(token, c.person.peer.id, c.person.ver, c.person.peer.name) },
                        title = c.person.peer.name, sub = c.last,
                        time = if (c.time > 0) clock(c.time) else "", unread = c.unread, online = c.online,
                        verified = c.person.peer.id in Badges.ids, muted = c.muted, pinned = c.pinned,
                        onLong = { chosen = c }, onClick = { openPeer(c.person.peer) }
                    )
                }
                if (shown.isEmpty()) item {
                    if (tab == "Private") Empty("🔒", "Long-press a personal chat to move it here.")
                    else Empty("🤝", "Search a username and send a follow request.")
                }
            }
        }
    }

    chosen?.let { c ->
        val p = c.person
        val name = p.peer.name
        fun body() = JSONObject().put("peer", p.peer.id)
        fun sure(title: String, text: String, button: String, path: String, data: JSONObject) {
            chosen = null
            ask = Ask(title, text, button) { post(path, data) }
        }
        Dialog(onDismissRequest = { chosen = null }) {
            Surface(
                Modifier.width(260.dp), RoundedCornerShape(22.dp),
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                contentColor = MaterialTheme.colorScheme.onSurface, shadowElevation = 12.dp
            ) {
                Column(Modifier.padding(vertical = 10.dp)) {
                    Text(
                        name, Modifier.padding(20.dp, 8.dp), fontWeight = FontWeight.Bold,
                        maxLines = 1, overflow = TextOverflow.Ellipsis
                    )
                    Choice("📌", if (c.pinned) "Unpin" else "Pin") {
                        chosen = null
                        post("pin", body().put("on", !c.pinned))
                    }
                    Choice("🗑️", "Delete", MaterialTheme.colorScheme.error) {
                        sure("Delete chat history?", "All messages with $name are removed for you only.",
                            "Delete", "history/delete", body())
                    }
                    Choice(if (c.muted) "🔔" else "🔕", if (c.muted) "Unmute messages" else "Mute messages") {
                        sure(if (c.muted) "Unmute?" else "Mute?", "Notifications from $name",
                            if (c.muted) "Unmute" else "Mute", "relation", body().put("muted", !c.muted))
                    }
                    Choice("👤", "View profile") { chosen = null; openProfile(p.peer.id) }
                    Choice(if (p.private) "💬" else "🔒", if (p.private) "Move to Personal" else "Move to Private") {
                        sure("Move chat?", "$name moves to ${if (p.private) "Personal" else "Private"}.", "Move",
                            "private/move", body().put("on", !p.private))
                    }
                }
            }
        }
    }
    ConfirmDialog(ask) { ask = null }
}

@Composable
private fun Choice(icon: String, text: String, color: Color = Color.Unspecified, click: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = click).padding(20.dp, 13.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(icon, Modifier.width(38.dp), fontSize = 19.sp)
        Text(text, fontSize = 16.sp, color = color)
    }
}

@Composable
private fun Empty(icon: String, text: String) {
    Column(Modifier.fillMaxWidth().padding(36.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Text(icon, fontSize = 48.sp)
        Text(text, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun Line(
    avatar: @Composable () -> Unit, title: String, sub: String, time: String = "", unread: Int = 0,
    online: Boolean = false, verified: Boolean = false, muted: Boolean = false, pinned: Boolean = false,
    onLong: () -> Unit = {}, onClick: () -> Unit
) {
    Row(
        Modifier.fillMaxWidth().combinedClickable(onClick = onClick, onLongClick = onLong).padding(18.dp, 9.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box {
            avatar()
            if (online) Surface(
                Modifier.align(Alignment.BottomEnd).size(14.dp), CircleShape, color = Color(0xFF2FD67A)
            ) {}
        }
        Column(Modifier.weight(1f).padding(horizontal = 14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    title, Modifier.weight(1f, fill = false), fontSize = 16.sp,
                    fontWeight = if (unread > 0) FontWeight.Bold else FontWeight.Medium,
                    maxLines = 1, overflow = TextOverflow.Ellipsis
                )
                if (verified) Verified()
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    sub, Modifier.weight(1f, fill = false), maxLines = 1, overflow = TextOverflow.Ellipsis,
                    color = if (unread > 0) MaterialTheme.colorScheme.onSurface
                    else MaterialTheme.colorScheme.onSurfaceVariant,
                    fontSize = 14.sp
                )
                if (time.isNotEmpty()) Text(
                    " · $time", maxLines = 1, fontSize = 13.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (muted) Text(" 🔕", fontSize = 12.sp)
            }
        }
        if (pinned) Text("📌", fontSize = 13.sp)
        if (unread > 0) Surface(Modifier.padding(start = 8.dp), CircleShape, color = Pink) {
            Text("$unread", Modifier.padding(8.dp, 2.dp), color = Color.White, fontSize = 12.sp)
        }
    }
}
