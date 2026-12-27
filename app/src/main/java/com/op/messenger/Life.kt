package com.op.messenger

import android.app.DatePickerDialog
import android.app.TimePickerDialog
import android.content.Context
import android.os.VibrationEffect
import android.os.Vibrator
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import java.util.Calendar

fun buzz(context: Context) {
    context.getSystemService(Vibrator::class.java)
        .vibrate(VibrationEffect.createWaveform(longArrayOf(0, 70, 120, 90), -1))
}

private val LINK = Regex("""(https?://|www\.)\S+|\b[\w-]+\.(com|net|org|xyz|top|info|link|ly|cc)\b\S*""", RegexOption.IGNORE_CASE)
private val BAIT = listOf(
    "otp", "password", "pin", "bkash", "nagad", "prize", "lottery", "winner", "free", "verify",
    "বিকাশ", "নগদ", "পুরস্কার", "লটারি", "পাসওয়ার্ড", "ফ্রি"
)
private val SHORT = listOf("bit.ly", "tinyurl", "cutt.ly", "t.co/", "rb.gy", "is.gd", ".apk", "xn--", "http://")

fun scamWarning(text: String): String? {
    val t = text.lowercase()
    val bait = BAIT.any { Regex("(?<![a-z])" + Regex.escape(it) + "(?![a-z])").containsMatchIn(t) }
    val link = LINK.containsMatchIn(t)
    return when {
        link && (bait || SHORT.any { it in t }) -> "⚠️ Suspicious link. Do not open it or enter any password."
        Regex("(send|give|share|দাও|দিন).*\\botp\\b|\\botp\\b.*(send|give|share|দাও|দিন)").containsMatchIn(t) ->
            "⚠️ Never share your OTP or PIN with anyone."
        else -> null
    }
}

@Composable
fun ScheduleDialog(token: String, peer: Peer, close: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var text by remember { mutableStateOf("") }
    var capsule by remember { mutableStateOf(false) }
    var at by remember { mutableLongStateOf(0L) }
    var error by remember { mutableStateOf("") }
    var ask by remember { mutableStateOf<Ask?>(null) }
    var reload by remember { mutableIntStateOf(0) }
    var pending by remember { mutableStateOf(listOf<JSONObject>()) }

    LaunchedEffect(reload) {
        runCatching {
            val a = JSONArray(Api.get("schedule/list?peer=${peer.id}", token))
            List(a.length()) { a.getJSONObject(it) }
        }.onSuccess { pending = it }
    }

    fun pickTime() {
        val now = Calendar.getInstance()
        DatePickerDialog(context, { _, y, m, d ->
            TimePickerDialog(context, { _, h, min ->
                at = Calendar.getInstance().apply { set(y, m, d, h, min, 0) }.timeInMillis
            }, now.get(Calendar.HOUR_OF_DAY), now.get(Calendar.MINUTE), false).show()
        }, now.get(Calendar.YEAR), now.get(Calendar.MONTH), now.get(Calendar.DAY_OF_MONTH)).show()
    }

    AlertDialog(
        onDismissRequest = close,
        dismissButton = { TextButton(onClick = close) { Text("Close") } },
        confirmButton = {
            TextButton(enabled = text.isNotBlank() && at > 0, onClick = {
                ask = Ask("Schedule message?", "It will be sent on ${fullTime(at)}.", "Schedule") {
                    scope.launch {
                        runCatching {
                            Api.post(
                                "schedule/add", JSONObject().put("to", peer.id).put("text", text)
                                    .put("at", at).put("capsule", capsule), token
                            )
                        }.onSuccess { text = ""; at = 0; error = ""; reload++ }
                            .onFailure { error = it.message ?: "" }
                    }
                }
            }) { Text("Save") }
        },
        title = { Text("⏰ Send later") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                OutlinedTextField(text, { text = it }, label = { Text("Message") }, maxLines = 4)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(capsule, { capsule = it })
                    Text("⏳ Time capsule")
                }
                OutlinedButton(onClick = { pickTime() }) {
                    Text(if (at == 0L) "Choose date and time" else fullTime(at))
                }
                if (error.isNotEmpty()) Text(error, color = MaterialTheme.colorScheme.error)
                pending.forEach { p ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            "${fullTime(p.getLong("at"))}: ${preview(p.getString("text"))}",
                            Modifier.weight(1f), fontSize = 13.sp, maxLines = 3
                        )
                        TextButton(onClick = {
                            ask = Ask("Delete scheduled message?", "It will not be sent.", "Delete") {
                                scope.launch {
                                    runCatching {
                                        Api.post("schedule/delete", JSONObject().put("id", p.getLong("id")), token)
                                    }.onSuccess { reload++ }
                                }
                            }
                        }) { Text("✕") }
                    }
                }
            }
        }
    )
    ConfirmDialog(ask) { ask = null }
}

@Composable
fun JarDialog(token: String, peer: Peer, close: () -> Unit) {
    val scope = rememberCoroutineScope()
    var reload by remember { mutableIntStateOf(0) }
    var items by remember { mutableStateOf(listOf<JSONObject>()) }
    var ask by remember { mutableStateOf<Ask?>(null) }
    LaunchedEffect(reload) {
        runCatching {
            val a = JSONArray(Api.get("jar/list?peer=${peer.id}", token))
            List(a.length()) { a.getJSONObject(it) }
        }.onSuccess { items = it }
    }
    AlertDialog(
        onDismissRequest = close,
        confirmButton = { TextButton(onClick = close) { Text("Close") } },
        title = { Text("🫙 Memory jar (${items.size})") },
        text = {
            Column(Modifier.heightIn(max = 400.dp).verticalScroll(rememberScrollState())) {
                if (items.isEmpty()) Text("Long-press a message and choose Save to memory jar.")
                var year = 0
                items.forEach { m ->
                    val y = Calendar.getInstance().apply { timeInMillis = m.getLong("at") }.get(Calendar.YEAR)
                    if (y != year) {
                        year = y
                        Text("$y", color = Accent, fontSize = 20.sp)
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f).padding(vertical = 6.dp)) {
                            Text(plain(m.getString("text")))
                            Text("${m.getString("sender")} · ${fullTime(m.getLong("at"))}", fontSize = 11.sp)
                        }
                        TextButton(onClick = {
                            ask = Ask("Remove from jar?", "This memory will be removed.", "Remove") {
                                scope.launch {
                                    runCatching {
                                        Api.post("jar/delete", JSONObject().put("id", m.getLong("msg")), token)
                                    }.onSuccess { reload++ }
                                }
                            }
                        }) { Text("✕") }
                    }
                }
            }
        }
    )
    ConfirmDialog(ask) { ask = null }
}

@Composable
fun TreeDialog(token: String, peer: Peer, close: () -> Unit) {
    var data by remember { mutableStateOf<JSONObject?>(null) }
    LaunchedEffect(Unit) {
        runCatching { JSONObject(Api.get("tree?peer=${peer.id}", token)) }.onSuccess { data = it }
    }
    val days = data?.optInt("days") ?: 0
    val (tree, name, next) = when {
        days >= 100 -> Triple("🌳", "Great tree", 0)
        days >= 30 -> Triple("🌲", "Young tree", 100)
        days >= 7 -> Triple("🪴", "Little plant", 30)
        days >= 1 -> Triple("🌱", "Sprout", 7)
        else -> Triple("🌰", "Seed", 1)
    }
    val decor = when (Ui.activeSeason()) {
        "winter" -> "❄️"
        "rain" -> "💧"
        "spring" -> "🌸"
        "eid" -> "🌙"
        else -> "✨"
    }
    AlertDialog(
        onDismissRequest = close,
        confirmButton = { TextButton(onClick = close) { Text("Close") } },
        title = { Text("Friendship tree") },
        text = {
            Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                Text("$decor $decor $decor", fontSize = 22.sp)
                Text(tree, fontSize = 96.sp)
                Text(name, fontSize = 20.sp)
                Text("Chatted on $days days · ${data?.optInt("total") ?: 0} messages")
                if (next > 0) Text("${next - days} more days to grow", color = Accent)
            }
        }
    )
}
