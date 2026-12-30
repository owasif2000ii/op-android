package com.op.messenger

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject

private val TIMES = listOf(0 to "Off", 3600 to "1 hour", 86400 to "24 hours", 604800 to "7 days")
private val LINK = Regex("https?://\\S+")

/** One big rounded box that holds a group of rows. */
@Composable
fun OpBox(content: @Composable ColumnScope.() -> Unit) {
    Column(
        Modifier.fillMaxWidth().padding(14.dp, 6.dp).glass(RoundedCornerShape(18.dp)).padding(vertical = 4.dp),
        content = content
    )
}

@Composable
fun OpRow(
    icon: String, title: String, sub: String = "", color: Color = Color.Unspecified,
    arrow: Boolean = true, click: () -> Unit
) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = click).padding(18.dp, 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(icon, Modifier.width(40.dp), fontSize = 20.sp)
        Column(Modifier.weight(1f)) {
            Text(title, fontSize = 16.sp, fontWeight = FontWeight.Medium, color = color)
            if (sub.isNotEmpty()) Text(sub, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (arrow) Text("›", fontSize = 22.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
fun ChatInfo(
    token: String, peer: Peer, openProfile: () -> Unit, renamed: (Peer) -> Unit,
    openGroup: (Long, String) -> Unit, back: () -> Unit
) {
    var profile by remember { mutableStateOf<JSONObject?>(null) }
    var timer by remember { mutableIntStateOf(0) }
    var nick by remember { mutableStateOf("") }
    var rel by remember { mutableStateOf(JSONObject()) }
    var dialog by remember { mutableStateOf("") }
    var input by remember { mutableStateOf("") }
    var messages by remember { mutableStateOf(listOf<JSONObject>()) }
    var ask by remember { mutableStateOf<Ask?>(null) }
    var note by remember { mutableStateOf("") }
    var reload by remember { mutableIntStateOf(0) }
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val links = LocalUriHandler.current
    val walls = remember { context.getSharedPreferences("chatwall", 0) }
    var wall by remember { mutableStateOf(walls.getString("${peer.id}", null) ?: "Default theme") }

    fun body() = JSONObject().put("peer", peer.id)
    fun act(done: String, block: suspend () -> Unit) {
        scope.launch {
            runCatching { block() }
                .onSuccess { note = done; reload++ }
                .onFailure { note = it.message ?: "Something went wrong" }
        }
    }
    fun open(name: String, start: String = "") { input = start; dialog = name }

    LaunchedEffect(reload) {
        runCatching { profile = JSONObject(Api.get("profile/full?id=${peer.id}", token)) }
        runCatching {
            val info = JSONObject(Api.get("chat/info?peer=${peer.id}", token))
            timer = info.getInt("timer")
            nick = info.getString("nick")
        }
        runCatching { rel = Api.post("relation", body(), token) }
    }
    LaunchedEffect(Unit) {
        runCatching {
            var before = Long.MAX_VALUE / 2
            val all = mutableListOf<JSONObject>()
            for (page in 1..6) {
                val a = JSONArray(Api.get("messages?peer=${peer.id}&before=$before", token))
                if (a.length() == 0) break
                all.addAll(0, List(a.length()) { a.getJSONObject(it) })
                before = a.getJSONObject(0).getLong("id")
                if (a.length() < 50) break
            }
            messages = all
        }
    }

    val muted = rel.optInt("muted") == 1
    val blocked = rel.optInt("blocked") == 1
    val restricted = rel.optInt("restricted") == 1
    fun flag(key: String, on: Boolean, title: String) {
        dialog = ""
        ask = Ask("$title?", peer.name, title) {
            act("Done") { Api.post("relation", body().put(key, on), token) }
        }
    }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        TextButton(onClick = back) { Text("← Back") }
        OpBox {
            Column(Modifier.fillMaxWidth().padding(top = 18.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                PhotoAvatar(token, peer.id, profile?.optLong("ver") ?: 0L, peer.name, 110)
                Row(Modifier.padding(top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(peer.name, fontSize = 24.sp, fontWeight = FontWeight.ExtraBold)
                    if (peer.id in Badges.ids) Verified(20)
                }
                Text("@${peer.username}", color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Row(Modifier.fillMaxWidth().padding(10.dp, 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Quick4(Modifier.weight(1f), "👤", "Profile", openProfile)
                Quick4(Modifier.weight(1f), "🔍", "Search") { open("search") }
                Quick4(Modifier.weight(1f), if (muted) "🔕" else "🔔", if (muted) "Unmute" else "Mute") {
                    flag("muted", !muted, if (muted) "Unmute" else "Mute")
                }
                Quick4(Modifier.weight(1f), "⋯", "Options") { open("options") }
            }
        }
        if (note.isNotEmpty()) Text(note, Modifier.padding(horizontal = 22.dp), color = Accent)
        OpBox {
            OpRow("🎨", "Theme", wall) { open("theme") }
            OpRow("⏳", "Disappearing messages", TIMES.firstOrNull { it.first == timer }?.second ?: "Off") { open("timer") }
            OpRow("✏️", "Nicknames", nick.ifEmpty { "Only you can see it" }) { open("nick", nick) }
        }
        OpBox {
            OpRow("🔒", "Privacy & safety") { open("options") }
            OpRow("👥", "Create a group chat", "with ${peer.name}") { open("group") }
            OpRow("📍", "Request location", "Sends a message asking for it") {
                ask = Ask("Request location?", "A message will be sent to ${peer.name}.", "Send") {
                    act("Request sent") {
                        Api.post("send", JSONObject().put("to", peer.id)
                            .put("text", "📍 Can you share your location with me?"), token)
                    }
                }
            }
        }
        OpBox {
            OpRow("🖼️", "Shared photos", "${messages.count { photoId(it.optString("text")) != null }}") { open("media") }
            OpRow("🔗", "Shared links", "${messages.count { LINK.containsMatchIn(it.optString("text")) }}") { open("links") }
        }
        Spacer(Modifier.height(20.dp))
    }

    if (dialog.isNotEmpty()) AlertDialog(
        onDismissRequest = { dialog = "" },
        confirmButton = { TextButton(onClick = { dialog = "" }) { Text("Close") } },
        title = {
            Text(
                mapOf(
                    "search" to "Search in chat", "options" to "Privacy & safety", "theme" to "Theme",
                    "timer" to "Disappearing messages", "nick" to "Nickname", "group" to "New group",
                    "media" to "Shared photos", "links" to "Shared links", "report" to "Report"
                )[dialog] ?: ""
            )
        },
        text = {
            Column(Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState())) {
                when (dialog) {
                    "search" -> {
                        Box4(input, { input = it }, "Word")
                        if (input.length > 1) messages.asReversed().filter {
                            val t = it.optString("text")
                            photoId(t) == null && voiceId(t) == null && t.contains(input, true)
                        }.take(50).forEach {
                            Text(it.optString("text"), Modifier.padding(top = 10.dp))
                            Text(fullTime(it.optLong("time")), fontSize = 11.sp)
                        }
                    }
                    "options" -> {
                        OpRow("🚫", if (blocked) "Unblock" else "Block") {
                            flag("blocked", !blocked, if (blocked) "Unblock" else "Block")
                        }
                        OpRow("🙈", if (restricted) "Unrestrict" else "Restrict") {
                            flag("restricted", !restricted, if (restricted) "Unrestrict" else "Restrict")
                        }
                        OpRow("⚠️", "Report") { open("report") }
                        OpRow("🗑️", "Delete chat", color = MaterialTheme.colorScheme.error) {
                            dialog = ""
                            ask = Ask("Delete chat?", "Removed for you only.", "Delete") {
                                act("Chat deleted") {
                                    Api.post("history/delete", body(), token)
                                    messages = emptyList()
                                }
                            }
                        }
                    }
                    "report" -> {
                        Box4(input, { input = it.take(500) }, "What happened?")
                        Button(enabled = input.isNotBlank(), onClick = {
                            dialog = ""
                            act("Report sent") { Api.post("report", body().put("reason", input), token) }
                        }) { Text("Send report") }
                    }
                    "theme" -> (listOf("Default theme") + Ui.walls.filter { it != "Photo" }).forEach { name ->
                        OpRow(if (wall == name) "✅" else "⚪", name, arrow = false) {
                            if (name == "Default theme") walls.edit().remove("${peer.id}").apply()
                            else walls.edit().putString("${peer.id}", name).apply()
                            wall = name
                            dialog = ""
                        }
                    }
                    "timer" -> TIMES.forEach { (secs, name) ->
                        OpRow(if (timer == secs) "✅" else "⚪", name, arrow = false) {
                            dialog = ""
                            act("Saved") { Api.post("chat/timer", body().put("secs", secs), token) }
                        }
                    }
                    "nick" -> {
                        Box4(input, { input = it.take(40) }, "Nickname (empty to remove)")
                        Button(onClick = {
                            dialog = ""
                            val name = input.trim()
                            act("Saved") {
                                Api.post("nick", body().put("name", name), token)
                                val real = "${profile?.optString("first")} ${profile?.optString("last")}".trim()
                                renamed(peer.copy(name = name.ifEmpty { real }))
                            }
                        }) { Text("Save") }
                    }
                    "group" -> {
                        Box4(input, { input = it.take(40) }, "Group name")
                        Button(enabled = input.isNotBlank(), onClick = {
                            val name = input.trim()
                            scope.launch {
                                runCatching {
                                    Api.post("group/create", JSONObject().put("name", name)
                                        .put("members", JSONArray().put(peer.id)), token)
                                }.onSuccess { openGroup(it.getLong("id"), name) }
                                    .onFailure { dialog = ""; note = it.message ?: "" }
                            }
                        }) { Text("Create") }
                    }
                    "media" -> {
                        val photos = messages.asReversed().mapNotNull { photoId(it.optString("text")) }.take(30)
                        if (photos.isEmpty()) Text("No photos yet")
                        photos.forEach {
                            Box(Modifier.padding(bottom = 8.dp)) { ChatImage(token, it) {} }
                        }
                    }
                    "links" -> {
                        val found = messages.asReversed()
                            .flatMap { m -> LINK.findAll(m.optString("text")).map { it.value }.toList() }
                        if (found.isEmpty()) Text("No links yet")
                        found.forEach { url ->
                            Text(url, Modifier.clickable { runCatching { links.openUri(url) } }.padding(vertical = 8.dp), color = Accent)
                        }
                    }
                }
            }
        }
    )
    ConfirmDialog(ask) { ask = null }
}

@Composable
private fun Quick4(modifier: Modifier, icon: String, label: String, click: () -> Unit) {
    Column(
        modifier.bounce(click).glass(RoundedCornerShape(14.dp)).padding(vertical = 10.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(icon, fontSize = 22.sp)
        Text(label, fontSize = 12.sp, fontWeight = FontWeight.Medium)
    }
}
