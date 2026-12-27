package com.op.messenger

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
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

@Composable
fun SettingsScreen(token: String, setToken: (String) -> Unit, signOut: () -> Unit, back: () -> Unit) {
    var page by remember { mutableStateOf("main") }
    var me by remember { mutableStateOf<JSONObject?>(null) }
    var profile by remember { mutableStateOf<JSONObject?>(null) }
    var people by remember { mutableStateOf(listOf<Peer>()) }
    var a by remember { mutableStateOf("") }
    var b by remember { mutableStateOf("") }
    var message by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var ask by remember { mutableStateOf<Ask?>(null) }
    var reload by remember { mutableIntStateOf(0) }
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) {
        if (it != null) Ui.savePhoto(context, it)
    }

    fun open(p: String) { page = p; message = ""; a = ""; b = "" }

    fun act(done: String, block: suspend () -> Unit) {
        if (busy) return
        busy = true
        message = ""
        scope.launch {
            try {
                block()
                message = done
                reload++
            } catch (e: Exception) {
                message = e.message ?: "Something went wrong"
            } finally {
                busy = false
            }
        }
    }
    fun sure(title: String, text: String, button: String, done: String, block: suspend () -> Unit) {
        ask = Ask(title, text, button) { act(done, block) }
    }

    LaunchedEffect(reload) {
        runCatching { me = JSONObject(Api.get("me", token)) }
        runCatching { profile = JSONObject(Api.get("profile/full", token)) }
    }
    LaunchedEffect(page, reload) {
        if (page == "blocked") runCatching {
            val list = JSONArray(Api.get("blocked", token))
            List(list.length()) { list.getJSONObject(it).toPeer() }
        }.onSuccess { people = it }
    }
    BackHandler(page != "main") { open("main") }

    if (page == "terms" || page == "privacy") {
        LegalScreen(page) { open("main") }
        return
    }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(18.dp)) {
        if (page != "main") TextButton(onClick = { open("main") }) { Text("← Back") }

        when (page) {
            "main" -> {
                Head("Settings")
                profile?.let {
                    Card {
                        Row(Modifier.padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                            val name = "${it.optString("first")} ${it.optString("last")}"
                            PhotoAvatar(token, it.getInt("id"), it.optLong("ver"), name, 62)
                            Column(Modifier.padding(start = 14.dp)) {
                                Text(name, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                                Text("@${it.optString("username")}", color = Accent)
                            }
                        }
                    }
                }
                Section("Account & security")
                Card {
                    Item("🔑", "Change password") { open("password") }
                    Item("🛟", "Backup password") { open("backup") }
                    Item("🔐", "2-step verification") { open("twostep") }
                    Item("🔒", "Private chat PIN") { open("private") }
                    Item("🚫", "Blocked users") { open("blocked") }
                }
                Section("Look")
                Card { Item("🎨", "Theme and wallpaper") { open("appearance") } }
                Section("About")
                Card {
                    Item("⭐", "Creator") { open("creator") }
                    Item("📄", "Terms of Service") { open("terms") }
                    Item("🛡️", "Privacy Policy") { open("privacy") }
                }
                Section("Session")
                Card {
                    Item("↪️", "Log out") {
                        sure("Log out?", "You will need your number and password to come back.", "Log out", "") {
                            Api.post("logout", JSONObject(), token)
                            signOut()
                        }
                    }
                    Item("🗑️", "Delete account") { open("delete") }
                }
            }

            "password" -> {
                Head("Change password")
                Input(a, { a = it }, "Old password", true)
                Input(b, { b = it }, "New password", true)
                Act("Change", busy || a.isEmpty() || b.length < 6) {
                    sure("Change password?", "Other sessions will be logged out.", "Change", "Password changed") {
                        // The server ends every session here, so close the socket first.
                        Realtime.stop()
                        var current = token
                        try {
                            current = Api.post("password", JSONObject().put("old", a).put("password", b), token)
                                .getString("token")
                            setToken(current)
                        } finally {
                            Realtime.start(current, signOut)
                        }
                    }
                }
            }

            "backup" -> {
                Head("Backup password")
                Text(if (me?.optBoolean("hasBackup") == true) "A backup password is set." else "Not set yet.")
                Text("It also works for log in if you forget your main password.")
                Act("Send code to Gmail", busy) {
                    act("Code sent") { Api.post("backup/code", JSONObject(), token) }
                }
                Input(a, { a = it.filter(Char::isDigit).take(6) }, "6-digit code")
                Input(b, { b = it }, "Backup password", true)
                Act("Save", busy || a.length < 6 || b.length < 6) {
                    sure("Save backup password?", "It can be used to log in.", "Save", "Backup password saved") {
                        Api.post("backup/set", JSONObject().put("code", a).put("backup", b), token)
                    }
                }
                TextButton(enabled = !busy && a.length == 6, onClick = {
                    sure("Remove backup password?", "Only your main password will work.", "Remove", "Removed") {
                        Api.post("backup/set", JSONObject().put("code", a).put("backup", ""), token)
                    }
                }) { Text("Remove backup password") }
            }

            "twostep" -> {
                val on = me?.optBoolean("twoStep") == true
                Head("2-step verification")
                Text(if (on) "On. A PIN is asked at log in." else "Off.")
                Input(a, { a = it }, "Your password", true)
                Input(b, { b = it.filter(Char::isDigit).take(6) }, "New 6-digit PIN", true)
                Act("Save PIN", busy || b.length < 6) {
                    sure("Turn on 2-step?", "Remember your PIN. It is asked at every log in.", "Save", "2-step is on") {
                        Api.post("2step", JSONObject().put("password", a).put("pin", b), token)
                    }
                }
                if (on) TextButton(enabled = !busy, onClick = {
                    sure("Turn off 2-step?", "Your account will be less protected.", "Turn off", "2-step is off") {
                        Api.post("2step", JSONObject().put("password", a).put("pin", ""), token)
                    }
                }) { Text("Turn off") }
            }

            "private" -> {
                Head("Private chat PIN")
                Input(a, { a = it }, "Account password", true)
                Input(b, { b = it.filter(Char::isDigit).take(4) }, "New 4-digit PIN", true)
                Act("Save PIN", busy || b.length < 4) {
                    sure("Change PIN?", "Use the new PIN to open Private chats.", "Save", "PIN saved") {
                        Api.post("private/pin", JSONObject().put("password", a).put("pin", b), token)
                    }
                }
            }

            "blocked" -> {
                Head("Blocked users")
                if (people.isEmpty()) Text("Nobody is blocked.")
                people.forEach { p ->
                    Card {
                        Item("🚫", "${p.name}  ·  Unblock") {
                            sure("Unblock?", "${p.name} will be able to message you.", "Unblock", "Unblocked") {
                                Api.post("relation", JSONObject().put("peer", p.id).put("blocked", false), token)
                            }
                        }
                    }
                }
            }

            "appearance" -> {
                Head("Theme")
                Card {
                    listOf("system" to "Follow phone", "light" to "Light", "dark" to "Dark").forEach { (key, name) ->
                        Choice(name, Ui.theme == key) { Ui.saveTheme(key) }
                    }
                }
                Head("Wallpaper")
                Card {
                    Ui.walls.forEach { name ->
                        Choice(if (name == "Photo") "My photo…" else name, Ui.wall == name) {
                            if (name == "Photo") picker.launch(
                                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                            ) else Ui.saveWall(name)
                        }
                    }
                }
            }

            "creator" -> {
                Head("Creator")
                Card {
                    Column(Modifier.fillMaxWidth().padding(20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        Avatar("OP", 96)
                        Text("MD BAITUL OWASIF", fontSize = 22.sp, fontWeight = FontWeight.ExtraBold)
                        Text("Creator of One Peice")
                        Text("Telegram: @silentowasif", color = Accent)
                        Text("\n✨ Built with the help of Claude by Anthropic ✨", fontSize = 13.sp)
                    }
                }
            }

            "delete" -> {
                Head("Delete account")
                Text("Your account and messages will be removed permanently.")
                Input(a, { a = it }, "Your password", true)
                Act("Delete forever", busy || a.isEmpty()) {
                    sure("Delete account?", "This cannot be undone.", "Delete", "") {
                        Realtime.stop()
                        try {
                            Api.post("account/delete", JSONObject().put("password", a), token)
                        } catch (e: Exception) {
                            Realtime.start(token, signOut)
                            throw e
                        }
                        signOut()
                    }
                }
            }
        }
        if (message.isNotEmpty()) Text(message, Modifier.padding(top = 12.dp), color = Accent)
    }
    ConfirmDialog(ask) { ask = null }
}

@Composable
private fun Head(text: String) {
    Text(text, Modifier.padding(vertical = 12.dp), fontSize = 24.sp, fontWeight = FontWeight.Bold)
}

@Composable
private fun Section(text: String) {
    Text(text, Modifier.padding(start = 8.dp, top = 14.dp), color = Accent, fontWeight = FontWeight.Bold, fontSize = 13.sp)
}

@Composable
private fun Card(content: @Composable ColumnScope.() -> Unit) {
    Column(
        Modifier.fillMaxWidth().padding(vertical = 6.dp).glass(RoundedCornerShape(16.dp)).padding(6.dp),
        content = content
    )
}

@Composable
private fun Item(icon: String, text: String, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().bounce(onClick).padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(icon, fontSize = 19.sp)
        Text(text, Modifier.weight(1f).padding(start = 14.dp), fontSize = 15.sp)
        Text("›", fontSize = 20.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun Choice(text: String, selected: Boolean, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().bounce(onClick), verticalAlignment = Alignment.CenterVertically) {
        RadioButton(selected, onClick)
        Text(text)
    }
}

@Composable
private fun Input(value: String, onChange: (String) -> Unit, label: String, secret: Boolean = false) {
    Box4(value, onChange, label, secret = secret)
}

@Composable
private fun Act(text: String, disabled: Boolean, onClick: () -> Unit) {
    Button(
        onClick, Modifier.fillMaxWidth().padding(top = 12.dp).height(44.dp),
        enabled = !disabled, shape = RoundedCornerShape(10.dp)
    ) { Text(text) }
}
