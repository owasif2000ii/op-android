package com.op.messenger

import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject

private val TITLES = mapOf(
    "blocked" to "Blocked", "restricted" to "Restricted", "muted" to "Muted",
    "notify" to "Notifications", "help" to "Help", "problem" to "Report a problem",
    "about" to "About", "deactivate" to "Deactivate account", "delete" to "Delete account"
)

@Composable
fun MoreSettings(
    token: String, setToken: (String) -> Unit, signOut: () -> Unit,
    openProfile: () -> Unit, back: () -> Unit
) {
    var page by remember { mutableStateOf("main") }
    var input by remember { mutableStateOf("") }
    var note by remember { mutableStateOf("") }
    var people by remember { mutableStateOf(listOf<Peer>()) }
    var reload by remember { mutableIntStateOf(0) }
    var ask by remember { mutableStateOf<Ask?>(null) }
    val scope = rememberCoroutineScope()
    val context = LocalContext.current

    fun open(p: String) { page = p; input = ""; note = ""; people = emptyList() }
    fun act(done: String, block: suspend () -> Unit) {
        scope.launch {
            runCatching { block() }
                .onSuccess { note = done; reload++ }
                .onFailure { note = it.message ?: "Something went wrong" }
        }
    }

    BackHandler(page != "main") { open("main") }
    if (page == "classic") {
        SettingsScreen(token, setToken, signOut) { open("main") }
        return
    }
    if (page == "terms" || page == "privacy") {
        LegalScreen(page) { open("main") }
        return
    }
    LaunchedEffect(page, reload) {
        if (page in listOf("blocked", "restricted", "muted")) runCatching {
            val a = JSONArray(Api.get(page, token))
            List(a.length()) { a.getJSONObject(it).toPeer() }
        }.onSuccess { people = it }.onFailure { note = it.message ?: "" }
    }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        if (page != "main") TextButton(onClick = { open("main") }) { Text("← Back") }
        Text(
            TITLES[page] ?: "Settings and activity", Modifier.padding(22.dp, 14.dp),
            fontSize = 24.sp, fontWeight = FontWeight.Bold
        )
        when (page) {
            "main" -> {
                Title("Your account")
                OpBox {
                    OpRow("👤", "Profile", "Photo, name, bio and who can see them", click = openProfile)
                    OpRow("🔑", "Password, security & appearance", "Password, 2-step, chat PIN, theme") { open("classic") }
                }
                Title("Who can reach you")
                OpBox {
                    OpRow("🚫", "Blocked") { open("blocked") }
                    OpRow("🙈", "Restricted") { open("restricted") }
                    OpRow("🔕", "Muted") { open("muted") }
                }
                Title("Your app")
                OpBox {
                    OpRow("🔔", "Notifications") { open("notify") }
                    OpRow("📱", "Device permissions", "Opens phone settings") {
                        context.startActivity(
                            Intent(
                                Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                                Uri.parse("package:${context.packageName}")
                            )
                        )
                    }
                }
                Title("Support")
                OpBox {
                    OpRow("🛟", "Help") { open("help") }
                    OpRow("⚠️", "Report a problem") { open("problem") }
                    OpRow("🛡️", "Privacy Policy") { open("privacy") }
                    OpRow("📄", "Terms of Service") { open("terms") }
                    OpRow("ℹ️", "About") { open("about") }
                }
                Title("Login")
                OpBox {
                    OpRow("⏸️", "Deactivate account") { open("deactivate") }
                    OpRow("🗑️", "Delete account", color = MaterialTheme.colorScheme.error) { open("delete") }
                    OpRow("↪️", "Log out", color = MaterialTheme.colorScheme.error) {
                        ask = Ask("Log out?", "You will need your password to come back.", "Log out") {
                            act("") {
                                Api.post("logout", JSONObject(), token)
                                signOut()
                            }
                        }
                    }
                }
                Spacer(Modifier.height(16.dp))
            }
            "blocked", "restricted", "muted" -> {
                if (people.isEmpty()) Text("Nobody here.", Modifier.padding(horizontal = 22.dp))
                else OpBox {
                    people.forEach { p ->
                        OpRow("👤", p.name, "Tap to remove") {
                            ask = Ask("Remove?", p.name, "Remove") {
                                act("Removed") {
                                    Api.post("relation", JSONObject().put("peer", p.id).put(page, false), token)
                                }
                            }
                        }
                    }
                }
            }
            "notify" -> OpBox {
                Toggle("Notifications", Ui.notify) { Ui.saveNotify(it) }
                Toggle("Sound", Ui.sound) { Ui.saveSound(it) }
            }
            "help" -> OpBox {
                Text(
                    "• Find friends: search a username on the Chats screen.\n\n" +
                        "• Long-press a chat to pin, mute, delete or move it.\n\n" +
                        "• Tap a name inside a chat for theme, nickname and safety options.\n\n" +
                        "• Still stuck? Use Report a problem, or Telegram @silentowasif.",
                    Modifier.padding(18.dp)
                )
            }
            "about" -> {
                val version = remember {
                    context.packageManager.getPackageInfo(context.packageName, 0).versionName
                }
                OpBox {
                    Text(
                        "One Peice $version\nCreated by MD BAITUL OWASIF\nTelegram: @silentowasif",
                        Modifier.padding(18.dp)
                    )
                }
            }
            "problem" -> Column(Modifier.padding(horizontal = 18.dp)) {
                Box4(input, { input = it.take(500) }, "What went wrong?")
                Button(enabled = input.isNotBlank(), onClick = {
                    act("Report sent") {
                        Api.post("report", JSONObject().put("reason", input), token)
                        input = ""
                    }
                }) { Text("Send") }
            }
            "deactivate", "delete" -> Column(Modifier.padding(horizontal = 18.dp)) {
                val delete = page == "delete"
                Text(
                    if (delete) "Your account and messages will be removed permanently."
                    else "You are hidden from search and nobody can message you. Log in again to come back."
                )
                Box4(input, { input = it }, "Your password", secret = true)
                Button(enabled = input.isNotEmpty(), onClick = {
                    ask = Ask(
                        if (delete) "Delete account?" else "Deactivate?",
                        if (delete) "This cannot be undone." else "You will be logged out.",
                        if (delete) "Delete" else "Deactivate"
                    ) {
                        act("") {
                            Realtime.stop()
                            try {
                                Api.post(
                                    if (delete) "account/delete" else "deactivate",
                                    JSONObject().put("password", input), token
                                )
                            } catch (e: Exception) {
                                Realtime.start(token, signOut)
                                throw e
                            }
                            signOut()
                        }
                    }
                }) { Text(if (delete) "Delete forever" else "Deactivate") }
            }
        }
        if (note.isNotEmpty()) Text(note, Modifier.padding(22.dp), color = Accent)
    }
    ConfirmDialog(ask) { ask = null }
}

@Composable
private fun Title(text: String) {
    Text(text, Modifier.padding(22.dp, 14.dp, 22.dp, 2.dp), color = Accent, fontSize = 13.sp, fontWeight = FontWeight.Bold)
}

@Composable
private fun Toggle(text: String, on: Boolean, change: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().padding(18.dp, 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(text, Modifier.weight(1f))
        Switch(on, change)
    }
}
