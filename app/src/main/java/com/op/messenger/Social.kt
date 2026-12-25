package com.op.messenger

import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.util.Base64
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class Person(val peer: Peer, val ver: Long, val state: String, val private: Boolean)

fun JSONObject.toPerson() =
    Person(toPeer(), optLong("ver"), optString("state"), optBoolean("private"))

fun people(a: JSONArray) = List(a.length()) { a.getJSONObject(it).toPerson() }

private val photos = mutableStateMapOf<String, ImageBitmap>()

@Composable
fun PhotoAvatar(token: String, id: Int, ver: Long, name: String, size: Int = 54) {
    val key = "$id:$ver"
    LaunchedEffect(key) {
        if (ver > 0 && key !in photos) runCatching {
            val bytes = Base64.decode(JSONObject(Api.get("avatar?id=$id", token)).getString("data"), Base64.DEFAULT)
            android.graphics.BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.let { photos[key] = it.asImageBitmap() }
        }
    }
    val image = photos[key]
    if (image != null) Image(image, null, Modifier.size(size.dp).clip(CircleShape), contentScale = ContentScale.Crop)
    else Avatar(name.take(1).uppercase(), size)
}

@Composable
fun Box4(value: String, onChange: (String) -> Unit, label: String, number: Boolean = false, secret: Boolean = false) {
    OutlinedTextField(
        value, onChange, Modifier.fillMaxWidth().padding(vertical = 6.dp), label = { Text(label) },
        singleLine = true, shape = RoundedCornerShape(20.dp),
        keyboardOptions = KeyboardOptions(keyboardType = if (number) KeyboardType.Number else KeyboardType.Text),
        visualTransformation = if (secret) PasswordVisualTransformation() else VisualTransformation.None
    )
}

/** Asks for the 4-digit PIN before showing private chats. */
@Composable
fun PrivateGate(token: String, open: () -> Unit) {
    var hasPin by remember { mutableStateOf<Boolean?>(null) }
    var forgot by remember { mutableStateOf(false) }
    var pin by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var error by remember { mutableStateOf("") }
    val scope = rememberCoroutineScope()

    LaunchedEffect(Unit) {
        runCatching { JSONObject(Api.get("private/status", token)).getBoolean("hasPin") }
            .onSuccess { hasPin = it }.onFailure { error = it.message ?: "" }
    }

    Column(
        Modifier.fillMaxWidth().padding(20.dp).glass(RoundedCornerShape(28.dp)).padding(22.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text("🔒", fontSize = 44.sp)
        val setting = hasPin == false || forgot
        Text(
            if (setting) "Set a 4-digit PIN" else "Enter your PIN",
            fontWeight = FontWeight.Bold, fontSize = 20.sp
        )
        Box4(pin, { pin = it.filter(Char::isDigit).take(4) }, "PIN", number = true, secret = true)
        if (forgot) Box4(password, { password = it }, "Account password", secret = true)
        Button(
            enabled = pin.length == 4 && hasPin != null,
            onClick = {
                scope.launch {
                    runCatching {
                        val body = JSONObject().put("pin", pin).put("password", password)
                        Api.post(if (setting) "private/pin" else "private/open", body, token)
                    }.onSuccess { open() }.onFailure { error = it.message ?: ""; pin = "" }
                }
            }, modifier = Modifier.fillMaxWidth()
        ) { Text(if (setting) "Save and open" else "Unlock") }
        if (hasPin == true && !forgot) TextButton(onClick = { forgot = true }) { Text("Forgot PIN?") }
        if (error.isNotEmpty()) Text(error, color = MaterialTheme.colorScheme.error)
    }
}

@Composable
fun RequestsScreen(token: String, openPeer: (Peer) -> Unit) {
    var data by remember { mutableStateOf<JSONObject?>(null) }
    var reload by remember { mutableIntStateOf(0) }
    var error by remember { mutableStateOf("") }
    val scope = rememberCoroutineScope()

    LaunchedEffect(Unit) {
        Realtime.events.collect { if (it.optString("t") == "friend") reload++ }
    }
    LaunchedEffect(reload, Realtime.connected) {
        runCatching { JSONObject(Api.get("friend/list", token)) }
            .onSuccess { data = it }.onFailure { error = it.message ?: "" }
    }
    fun act(path: String, body: JSONObject) {
        scope.launch {
            runCatching { Api.post(path, body, token) }
                .onSuccess { error = ""; reload++ }.onFailure { error = it.message ?: "" }
        }
    }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp)) {
        Text("Friends", fontSize = 30.sp, fontWeight = FontWeight.ExtraBold)
        if (error.isNotEmpty()) Text(error, color = MaterialTheme.colorScheme.error)
        listOf("incoming" to "Requests for you", "outgoing" to "Sent by you", "friends" to "My friends")
            .forEach { (key, title) ->
                val list = data?.optJSONArray(key)?.let { people(it) }.orEmpty()
                Text("$title (${list.size})", Modifier.padding(top = 16.dp, bottom = 6.dp), color = Accent)
                list.forEach { p ->
                    Column(
                        Modifier.fillMaxWidth().padding(vertical = 5.dp)
                            .glass(RoundedCornerShape(22.dp)).padding(12.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            PhotoAvatar(token, p.peer.id, p.ver, p.peer.name, 48)
                            Column(Modifier.padding(start = 12.dp)) {
                                Text(p.peer.name, fontWeight = FontWeight.Bold)
                                Text("@${p.peer.username}", fontSize = 13.sp)
                            }
                        }
                        Row(Modifier.align(Alignment.End)) {
                            val id = JSONObject().put("peer", p.peer.id)
                            when (key) {
                                "incoming" -> {
                                    TextButton(onClick = { act("friend/respond", id.put("accept", false)) }) { Text("Decline") }
                                    Button(onClick = { act("friend/respond", id.put("accept", true)) }) { Text("Accept") }
                                }
                                "outgoing" -> TextButton(onClick = { act("friend/remove", id) }) { Text("Cancel") }
                                else -> {
                                    TextButton(onClick = { act("friend/remove", id) }) { Text("Unfriend") }
                                    if (!p.private) Button(onClick = { openPeer(p.peer) }) { Text("Message") }
                                }
                            }
                        }
                    }
                }
            }
    }
}

@Composable
fun ProfileScreen(token: String) {
    var me by remember { mutableStateOf<JSONObject?>(null) }
    var reload by remember { mutableIntStateOf(0) }
    var editing by remember { mutableStateOf(false) }
    var first by remember { mutableStateOf("") }
    var last by remember { mutableStateOf("") }
    var phone by remember { mutableStateOf("") }
    var email by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var code by remember { mutableStateOf("") }
    var waiting by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf("") }
    var step by remember { mutableIntStateOf(0) }
    val scope = rememberCoroutineScope()
    val context = LocalContext.current

    LaunchedEffect(reload) {
        runCatching { JSONObject(Api.get("profile/view", token)) }
            .onSuccess { me = it }.onFailure { message = it.message ?: "" }
    }
    LaunchedEffect(Unit) { repeat(6) { delay(110); step++ } }

    fun act(done: String, block: suspend () -> Unit) {
        scope.launch {
            runCatching { block() }
                .onSuccess { message = done; reload++ }.onFailure { message = it.message ?: "" }
        }
    }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) act("Picture updated") {
            val source = ImageDecoder.createSource(context.contentResolver, uri)
            val full = ImageDecoder.decodeBitmap(source) { d, info, _ ->
                d.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                var sample = 1
                while (minOf(info.size.width, info.size.height) / (sample * 2) >= 320) sample *= 2
                d.setTargetSampleSize(sample)
            }
            val side = minOf(full.width, full.height)
            val square = Bitmap.createBitmap(full, (full.width - side) / 2, (full.height - side) / 2, side, side)
            val out = ByteArrayOutputStream()
            Bitmap.createScaledBitmap(square, 320, 320, true).compress(Bitmap.CompressFormat.JPEG, 80, out)
            Api.post("avatar/set", JSONObject().put("data", Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP)), token)
        }
    }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        val user = me ?: run {
            CircularProgressIndicator()
            Text(message)
            return@Column
        }
        val name = "${user.optString("first")} ${user.optString("last")}"
        PhotoAvatar(token, user.getInt("id"), user.optLong("ver"), name, 132)
        TextButton(onClick = {
            picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
        }) { Text("📷 Change picture") }
        if (user.optLong("ver") > 0) TextButton(onClick = {
            act("Picture removed") { Api.post("avatar/set", JSONObject().put("data", ""), token) }
        }) { Text("Remove picture") }

        if (!editing) {
            val joined = SimpleDateFormat("d MMMM yyyy", Locale.US).format(Date(user.optLong("created")))
            listOf(
                Triple("👤", "Name", name), Triple("✳️", "Username", "@" + user.optString("username")),
                Triple("📅", "Joined", joined), Triple("📱", "Phone", user.optString("phone")),
                Triple("✉️", "Gmail", user.optString("email"))
            ).forEachIndexed { i, (icon, label, value) ->
                AnimatedVisibility(step > i, enter = fadeIn() + slideInVertically { it }) {
                    Row(
                        Modifier.fillMaxWidth().padding(vertical = 5.dp)
                            .glass(RoundedCornerShape(22.dp)).padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(icon, fontSize = 22.sp)
                        Column(Modifier.padding(start = 14.dp)) {
                            Text(label, fontSize = 12.sp, color = Accent)
                            Text(value, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            }
            Button(onClick = {
                first = user.optString("first"); last = user.optString("last")
                phone = user.optString("phone"); email = user.optString("email")
                password = ""; code = ""; waiting = false; message = ""; editing = true
            }, modifier = Modifier.fillMaxWidth().padding(top = 12.dp).height(52.dp)) { Text("✏️ Edit profile") }
        } else {
            Box4(first, { first = it }, "First name")
            Box4(last, { last = it }, "Last name")
            Button(onClick = {
                act("Name saved") {
                    Api.post("profile", JSONObject().put("first", first).put("last", last)
                        .put("username", user.optString("username")), token)
                }
            }, modifier = Modifier.fillMaxWidth()) { Text("Save name") }
            Box4(password, { password = it }, "Password (needed for phone or Gmail)", secret = true)
            Box4(phone, { phone = it }, "Phone", number = true)
            Button(onClick = {
                act("Phone saved") {
                    Api.post("profile/phone", JSONObject().put("phone", phone).put("password", password), token)
                }
            }, modifier = Modifier.fillMaxWidth()) { Text("Save phone") }
            Box4(email, { email = it.trim() }, "Gmail")
            Button(onClick = {
                act("Code sent to the new Gmail") {
                    Api.post("profile/email", JSONObject().put("email", email).put("password", password), token)
                    waiting = true
                }
            }, modifier = Modifier.fillMaxWidth()) { Text("Change Gmail") }
            if (waiting) {
                Box4(code, { code = it.filter(Char::isDigit).take(6) }, "6-digit code", number = true)
                Button(enabled = code.length == 6, onClick = {
                    act("Gmail changed") {
                        Api.post("profile/email/verify", JSONObject().put("email", email).put("code", code), token)
                        waiting = false
                    }
                }) { Text("Verify") }
            }
            TextButton(onClick = { editing = false; message = "" }) { Text("Done") }
        }
        if (message.isNotEmpty()) Text(message, Modifier.padding(10.dp), color = Accent)
    }
}
