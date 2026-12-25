package com.op.messenger

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import org.json.JSONArray
import java.net.URLEncoder

private data class ChatItem(
    val peer: Peer, val online: Boolean, val last: String, val time: Long, val unread: Int
)

@Composable
fun ChatList(
    token: String, openPeer: (Peer) -> Unit, openChannel: () -> Unit,
    openSettings: () -> Unit, openExtras: () -> Unit
) {
    var chats by remember { mutableStateOf(listOf<ChatItem>()) }
    var found by remember { mutableStateOf(listOf<Peer>()) }
    var query by remember { mutableStateOf("") }
    var refresh by remember { mutableIntStateOf(0) }
    var error by remember { mutableStateOf("") }

    LaunchedEffect(Unit) {
        Realtime.events.collect {
            if (it.optString("t") in listOf("msg", "status", "deleted", "presence")) refresh++
        }
    }

    LaunchedEffect(refresh, Realtime.connected) {
        delay(150)
        runCatching {
            val a = JSONArray(Api.get("chats", token))
            List(a.length()) { i ->
                val c = a.getJSONObject(i)
                val m = c.getJSONObject("message")
                ChatItem(
                    c.getJSONObject("user").toPeer(), c.optBoolean("online"),
                    (if (m.optBoolean("mine")) "You: " else "") + preview(m.optString("text")),
                    m.getLong("time"), c.optInt("unread")
                )
            }
        }.onSuccess { chats = it; error = "" }.onFailure { error = it.message ?: "" }
    }

    LaunchedEffect(query) {
        found = emptyList()
        if (query.trim().length < 3) return@LaunchedEffect
        delay(400)
        runCatching {
            val a = JSONArray(Api.get("users?q=" + URLEncoder.encode(query.trim(), "UTF-8"), token))
            List(a.length()) { a.getJSONObject(it).toPeer() }
        }.onSuccess { found = it }
    }

    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(16.dp, 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("One Peice", fontSize = 26.sp, fontFamily = FontFamily.Serif, fontWeight = FontWeight.Bold)
                if (!Realtime.connected) Text("Connecting…", fontSize = 12.sp, color = Accent)
            }
            TextButton(onClick = openExtras) { Text("✨", fontSize = 22.sp) }
            TextButton(onClick = openSettings) { Text("⚙", fontSize = 26.sp) }
        }
        OutlinedTextField(
            query, { query = it }, Modifier.fillMaxWidth().padding(horizontal = 16.dp),
            placeholder = { Text("Search username or phone") },
            singleLine = true, shape = RoundedCornerShape(24.dp)
        )
        if (error.isNotEmpty()) Text(error, Modifier.padding(16.dp), color = MaterialTheme.colorScheme.error)

        LazyColumn(Modifier.weight(1f).padding(top = 8.dp)) {
            if (query.isNotBlank()) {
                items(found, key = { it.id }) { p ->
                    Line(p.name.take(1).uppercase(), p.name, "@${p.username}") { openPeer(p) }
                }
                if (query.trim().length >= 3 && found.isEmpty()) item {
                    Text("No user found", Modifier.padding(20.dp))
                }
            } else {
                item { Line("OP", "⭐ One Peice Official ✔", "📌 Official notices", onClick = openChannel) }
                items(chats, key = { it.peer.id }) { c ->
                    Line(
                        c.peer.name.take(1).uppercase(), c.peer.name + if (c.online) "  🟢" else "",
                        c.last, clock(c.time), c.unread
                    ) { openPeer(c.peer) }
                }
                if (chats.isEmpty()) item {
                    Text(
                        "Search a friend's username to start chatting.", Modifier.padding(24.dp),
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}

@Composable
private fun Line(
    avatar: String, title: String, sub: String, time: String = "", unread: Int = 0, onClick: () -> Unit
) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(16.dp, 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Avatar(avatar)
        Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
            Text(title, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                sub, maxLines = 1, overflow = TextOverflow.Ellipsis,
                color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 14.sp
            )
        }
        Column(horizontalAlignment = Alignment.End) {
            Text(time, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (unread > 0) Surface(color = Accent, shape = CircleShape) {
                Text("$unread", Modifier.padding(8.dp, 2.dp), color = Color.White, fontSize = 12.sp)
            }
        }
    }
}
