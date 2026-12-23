package com.op.messenger

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject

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
        Row(Modifier.fillMaxWidth().padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = back) { Text("←", fontSize = 24.sp) }
            Avatar("OP", 42)
            Text("⭐ One Peice Official ✔", Modifier.padding(start = 10.dp), fontWeight = FontWeight.Bold)
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.outline)
        Wallpaper(Modifier.weight(1f).fillMaxWidth()) {
            LazyColumn(Modifier.fillMaxSize(), reverseLayout = true) {
                items(notices.asReversed(), key = { it.id }) { n ->
                    val tr = translations[n.id]
                    Column(
                        Modifier.fillMaxWidth().padding(12.dp, 6.dp)
                            .background(
                                Accent.copy(alpha = 0.1f).compositeOver(MaterialTheme.colorScheme.background),
                                RoundedCornerShape(18.dp)
                            )
                            .clickable { selected = n }.padding(14.dp)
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
