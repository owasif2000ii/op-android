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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.json.JSONArray
import org.json.JSONObject

private data class Notice(
    val id: Long, val text: String, val time: Long, val reactions: String, val my: String
)

@Composable
fun ChannelScreen(token: String, back: () -> Unit) {
    var notices by remember { mutableStateOf(listOf<Notice>()) }
    var selected by remember { mutableStateOf<Notice?>(null) }
    var refresh by remember { mutableIntStateOf(0) }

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
                        .joinToString("  ") { "${it.getString("emoji")} ${it.getInt("n")}" },
                    if (n.isNull("my")) "" else n.getString("my")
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
        LazyColumn(Modifier.weight(1f), reverseLayout = true) {
            items(notices.asReversed(), key = { it.id }) { n ->
                Column(
                    Modifier.fillMaxWidth().padding(12.dp, 6.dp)
                        .background(Accent.copy(alpha = 0.1f), RoundedCornerShape(18.dp))
                        .clickable { selected = n }.padding(14.dp)
                ) {
                    Text(n.text)
                    if (n.reactions.isNotEmpty()) Text(n.reactions, Modifier.padding(top = 6.dp))
                    Text(fullTime(n.time), Modifier.align(Alignment.End), fontSize = 11.sp)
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
            title = { Text("React") },
            text = { EmojiGrid { react(it) } }
        )
    }
}
