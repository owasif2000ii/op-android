package com.op.messenger

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject

@Composable
fun SettingsScreen(token: String, setToken: (String) -> Unit, signOut: () -> Unit, back: () -> Unit) {
    var page by remember { mutableStateOf("main") }
    var me by remember { mutableStateOf<JSONObject?>(null) }
    var people by remember { mutableStateOf(listOf<Peer>()) }
    var a by remember { mutableStateOf("") }
    var b by remember { mutableStateOf("") }
    var c by remember { mutableStateOf("") }
    var message by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var reload by remember { mutableIntStateOf(0) }
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) {
        if (it != null) Ui.savePhoto(context, it)
    }

    fun open(p: String) {
        page = p; message = ""; a = ""; b = ""; c = ""
        if (p == "profile") me?.let {
            a = it.optString("first"); b = it.optString("last"); c = it.optString("username")
        }
    }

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

    LaunchedEffect(reload) {
        runCatching { JSONObject(Api.get("me", token)) }.onSuccess { me = it }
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

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp)) {
        TextButton(onClick = { if (page == "main") back() else open("main") }) { Text("← Back") }

        when (page) {
            "main" -> {
                Head("Settings")
                me?.let {
                    Row(Modifier.padding(vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Avatar(it.optString("first").take(1).uppercase(), 64)
                        Column(Modifier.padding(start = 14.dp)) {
                            Text("${it.optString("first")} ${it.optString("last")}", fontWeight = FontWeight.Bold)
                            Text("@${it.optString("username")}", color = Accent)
                            Text("${it.optString("phone")}\n${it.optString("email")}", fontSize = 13.sp)
                        }
                    }
                }
                Item("👤  Edit profile") { open("profile") }
                Item("🔑  Change password") { open("password") }
                Item("🛟  Backup password") { open("backup") }
                Item("🔐  2-step verification") { open("twostep") }
                Item("🚫  Blocked users") { open("blocked") }
                Item("🎨  Theme and wallpaper") { open("appearance") }
                Item("⭐  Creator") { open("creator") }
                Item("📄  Terms of Service") { open("terms") }
                Item("🔒  Privacy Policy") { open("privacy") }
                Item("↪  Log out") {
                    act("") {
                        Api.post("logout", JSONObject(), token)
                        signOut()
                    }
                }
                Item("🗑  Delete account") { open("delete") }
            }

            "profile" -> {
                Head("Edit profile")
                Input(a, { a = it }, "First name")
                Input(b, { b = it }, "Last name")
                Input(c, { c = it.lowercase().trim() }, "Username")
                Act("Save", busy) {
                    act("Saved") {
                        Api.post("profile", JSONObject().put("first", a).put("last", b).put("username", c), token)
                    }
                }
            }

            "password" -> {
                Head("Change password")
                Input(a, { a = it }, "Old password", true)
                Input(b, { b = it }, "New password", true)
                Act("Change", busy) {
                    act("Password changed") {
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
                Text("It also works for log in if you forget your main password. Gmail verification is required.")
                Act("Send code to Gmail", busy) {
                    act("Code sent") { Api.post("backup/code", JSONObject(), token) }
                }
                Input(a, { a = it.filter(Char::isDigit).take(6) }, "6-digit code")
                Input(b, { b = it }, "Backup password", true)
                Act("Save", busy || a.length < 6 || b.length < 6) {
                    act("Backup password saved") {
                        Api.post("backup/set", JSONObject().put("code", a).put("backup", b), token)
                    }
                }
                TextButton(enabled = !busy && a.length == 6, onClick = {
                    act("Backup password removed") {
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
                    act("2-step verification is on") {
                        Api.post("2step", JSONObject().put("password", a).put("pin", b), token)
                    }
                }
                if (on) TextButton(enabled = !busy, onClick = {
                    act("2-step verification is off") {
                        Api.post("2step", JSONObject().put("password", a).put("pin", ""), token)
                    }
                }) { Text("Turn off") }
            }

            "blocked" -> {
                Head("Blocked users")
                if (people.isEmpty()) Text("Nobody is blocked.")
                people.forEach { p ->
                    Item("${p.name} (@${p.username})  ·  Unblock") {
                        act("Unblocked") {
                            Api.post("relation", JSONObject().put("peer", p.id).put("blocked", false), token)
                        }
                    }
                }
            }

            "appearance" -> {
                Head("Theme")
                listOf("system" to "Follow phone", "light" to "Light", "dark" to "Dark").forEach { (key, name) ->
                    Choice(name, Ui.theme == key) { Ui.saveTheme(key) }
                }
                Head("Wallpaper")
                Ui.walls.forEach { name ->
                    Choice(if (name == "Photo") "My photo…" else name, Ui.wall == name) {
                        if (name == "Photo") picker.launch(
                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                        ) else Ui.saveWall(name)
                    }
                }
                Wallpaper(Modifier.fillMaxWidth().height(180.dp)) {
                    Text("Preview", Modifier.align(Alignment.Center))
                }
            }

            "creator" -> {
                Head("Creator")
                Avatar("OP", 90)
                Text("MD BAITUL OWASIF", fontSize = 24.sp, fontFamily = FontFamily.Serif, fontWeight = FontWeight.Bold)
                Text("Creator of One Peice")
                Text("Telegram: @silentowasif", color = Accent)
                Text("\n✨ Built with the help of Claude by Anthropic ✨")
            }

            "delete" -> {
                Head("Delete account")
                Text("Your account and messages will be removed permanently.")
                Input(a, { a = it }, "Your password", true)
                Act("Delete forever", busy || a.isEmpty()) {
                    act("") {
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
}

@Composable
private fun Head(text: String) {
    Text(
        text, Modifier.padding(vertical = 12.dp), fontSize = 26.sp,
        fontFamily = FontFamily.Serif, fontWeight = FontWeight.Bold
    )
}

@Composable
private fun Item(text: String, onClick: () -> Unit) {
    Text(text, Modifier.fillMaxWidth().clickable(onClick = onClick).padding(vertical = 14.dp), fontSize = 17.sp)
    HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.5f))
}

@Composable
private fun Choice(text: String, selected: Boolean, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick), verticalAlignment = Alignment.CenterVertically) {
        RadioButton(selected, onClick)
        Text(text)
    }
}

@Composable
private fun Input(value: String, onChange: (String) -> Unit, label: String, secret: Boolean = false) {
    OutlinedTextField(
        value, onChange, Modifier.fillMaxWidth().padding(top = 10.dp),
        label = { Text(label) }, singleLine = true, shape = RoundedCornerShape(18.dp),
        visualTransformation = if (secret) PasswordVisualTransformation() else VisualTransformation.None
    )
}

@Composable
private fun Act(text: String, disabled: Boolean, onClick: () -> Unit) {
    Button(
        onClick, Modifier.fillMaxWidth().padding(top = 14.dp).height(52.dp),
        enabled = !disabled, shape = RoundedCornerShape(18.dp)
    ) { Text(text) }
}
