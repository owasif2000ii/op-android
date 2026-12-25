package com.op.messenger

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

    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize()) {
            Column(Modifier.padding(20.dp, 12.dp)) {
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
            if (error.isNotEmpty()) Text(error, Modifier.padding(16.dp), color = MaterialTheme.colorScheme.error)

            LazyColumn(Modifier.weight(1f).padding(top = 10.dp), contentPadding = PaddingValues(bottom = 96.dp)) {
                if (query.isNotBlank()) {
                    items(found, key = { it.id }) { p ->
                        Line(p.name.take(1).uppercase(), p.name, "@${p.username}") { openPeer(p) }
                    }
                    if (query.trim().length >= 3 && found.isEmpty()) item {
                        Text("No user found", Modifier.padding(24.dp))
                    }
                } else {
                    item {
                        Line("OP", "One Peice Official", "📌 Official notices", verified = true, onClick = openChannel)
                    }
                    items(chats, key = { it.peer.id }) { c ->
                        Line(
                            c.peer.name.take(1).uppercase(), c.peer.name, c.last,
                            clock(c.time), c.unread, c.online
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

        Row(
            Modifier.align(Alignment.BottomCenter).padding(40.dp, 14.dp).fillMaxWidth()
                .glass(RoundedCornerShape(32.dp)).padding(6.dp),
            horizontalArrangement = Arrangement.SpaceEvenly
        ) {
            Tab("💬", "Chats", true) { query = "" }
            Tab("✨", "Magic", false, openExtras)
            Tab("⚙️", "Settings", false, openSettings)
        }
    }
}

@Composable
private fun Tab(icon: String, label: String, active: Boolean, onClick: () -> Unit) {
    Column(Modifier.bounce(onClick).padding(16.dp, 4.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Text(icon, fontSize = 22.sp)
        Text(
            label, fontSize = 11.sp, fontWeight = if (active) FontWeight.Bold else FontWeight.Normal,
            color = if (active) Accent else MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun Line(
    avatar: String, title: String, sub: String, time: String = "", unread: Int = 0,
    online: Boolean = false, verified: Boolean = false, onClick: () -> Unit
) {
    Row(
        Modifier.fillMaxWidth().padding(14.dp, 5.dp).bounce(onClick)
            .glass(RoundedCornerShape(24.dp)).padding(12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box {
            Avatar(avatar, 54)
            if (online) Surface(
                Modifier.align(Alignment.BottomEnd).size(14.dp), CircleShape, color = Color(0xFF2FD67A)
            ) {}
        }
        Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    title, Modifier.weight(1f, fill = false), fontWeight = FontWeight.Bold,
                    maxLines = 1, overflow = TextOverflow.Ellipsis
                )
                if (verified) Verified()
            }
            Text(
                sub, maxLines = 1, overflow = TextOverflow.Ellipsis,
                color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 14.sp
            )
        }
        Column(horizontalAlignment = Alignment.End) {
            Text(time, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (unread > 0) Surface(color = Pink, shape = CircleShape) {
                Text("$unread", Modifier.padding(8.dp, 2.dp), color = Color.White, fontSize = 12.sp)
            }
        }
    }
}
