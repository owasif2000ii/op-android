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
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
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
    if (image != null && ver > 0) Image(
        image, null, Modifier.size(size.dp).clip(CircleShape), contentScale = ContentScale.Crop
    ) else Avatar(name.take(1).uppercase(), size)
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
        Text(if (setting) "Set a 4-digit PIN" else "Enter your PIN", fontWeight = FontWeight.Bold, fontSize = 20.sp)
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
private fun Chip(text: String, on: Boolean, modifier: Modifier = Modifier, click: () -> Unit) {
    Box(
        modifier.bounce(click).then(
            if (on) Modifier.background(Brush.linearGradient(listOf(Accent, Pink)), CircleShape)
            else Modifier.glass(CircleShape)
        ).padding(14.dp, 8.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text, fontSize = 12.sp, fontWeight = FontWeight.Bold,
            color = if (on) Color.White else MaterialTheme.colorScheme.onSurface
        )
    }
}

@Composable
fun RequestsScreen(token: String, openPeer: (Peer) -> Unit, openProfile: (Int) -> Unit) {
    var data by remember { mutableStateOf<JSONObject?>(null) }
    var tab by remember { mutableStateOf("incoming") }
    var reload by remember { mutableIntStateOf(0) }
    var ask by remember { mutableStateOf<Ask?>(null) }
    var error by remember { mutableStateOf("") }
    val scope = rememberCoroutineScope()

    LaunchedEffect(Unit) {
        Realtime.events.collect { if (it.optString("t") == "friend") reload++ }
    }
    LaunchedEffect(reload, Realtime.connected) {
        runCatching { JSONObject(Api.get("follow/list", token)) }
            .onSuccess { data = it }.onFailure { error = it.message ?: "" }
    }
    fun act(path: String, body: JSONObject) {
        scope.launch {
            runCatching { Api.post(path, body, token) }
                .onSuccess { error = ""; reload++ }.onFailure { error = it.message ?: "" }
        }
    }
    fun sure(title: String, text: String, button: String, path: String, body: JSONObject) {
        ask = Ask(title, text, button) { act(path, body) }
    }

    Column(Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
        Text("Connections", Modifier.padding(top = 10.dp), fontSize = 30.sp, fontWeight = FontWeight.ExtraBold)
        Row(
            Modifier.padding(vertical = 10.dp).horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            listOf("incoming" to "Requests", "followers" to "Followers", "following" to "Following", "outgoing" to "Sent")
                .forEach { (key, name) ->
                    val n = data?.optJSONArray(key)?.length() ?: 0
                    Chip("$name $n", tab == key) { tab = key }
                }
        }
        if (error.isNotEmpty()) Text(error, color = MaterialTheme.colorScheme.error)
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
            val list = data?.optJSONArray(tab)?.let { people(it) }.orEmpty()
            if (list.isEmpty()) Text("Nothing here yet.", Modifier.padding(24.dp))
            list.forEach { p ->
                Column(
                    Modifier.fillMaxWidth().padding(vertical = 5.dp).glass(RoundedCornerShape(24.dp)).padding(12.dp)
                ) {
                    Row(
                        Modifier.fillMaxWidth().clickable { openProfile(p.peer.id) },
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        PhotoAvatar(token, p.peer.id, p.ver, p.peer.name, 52)
                        Column(Modifier.padding(start = 12.dp)) {
                            Text(p.peer.name, fontWeight = FontWeight.Bold)
                            Text("@${p.peer.username}", fontSize = 13.sp, color = Accent)
                        }
                    }
                    Row(Modifier.align(Alignment.End), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        val name = p.peer.name
                        fun body() = JSONObject().put("peer", p.peer.id)
                        when (tab) {
                            "incoming" -> {
                                OutlinedButton(onClick = {
                                    sure("Decline request?", "$name will not follow you.", "Decline",
                                        "follow/respond", body().put("accept", false))
                                }) { Text("Decline") }
                                Button(onClick = {
                                    sure("Accept request?", "$name will follow you and you can message each other.",
                                        "Accept", "follow/respond", body().put("accept", true))
                                }) { Text("Accept") }
                            }
                            "outgoing" -> OutlinedButton(onClick = {
                                sure("Cancel request?", "Your request to $name will be removed.", "Cancel request",
                                    "unfollow", body())
                            }) { Text("Cancel") }
                            "followers" -> OutlinedButton(onClick = {
                                sure("Remove follower?", "$name will no longer follow you.", "Remove",
                                    "follower/remove", body())
                            }) { Text("Remove") }
                            else -> OutlinedButton(onClick = {
                                sure("Unfollow?", "You will no longer follow $name.", "Unfollow", "unfollow", body())
                            }) { Text("Unfollow") }
                        }
                        if ((tab == "followers" || tab == "following") && !p.private)
                            Button(onClick = { openPeer(p.peer) }) { Text("Message") }
                    }
                }
            }
        }
    }
    ConfirmDialog(ask) { ask = null }
}

private val FIELDS = listOf(
    Triple("bio", "📝", "Bio"), Triple("school", "🏫", "School"), Triple("college", "🎒", "College"),
    Triple("university", "🎓", "University"), Triple("job", "💼", "Job"), Triple("company", "🏢", "Workplace"),
    Triple("city", "🏙️", "Current city"), Triple("hometown", "🏡", "Home address"),
    Triple("birthday", "🎂", "Birthday"), Triple("gender", "🧑", "Gender"), Triple("blood", "🩸", "Blood group"),
    Triple("relationship", "💞", "Relationship"), Triple("hobbies", "⚽", "Hobbies"),
    Triple("quote", "💬", "Favourite quote"), Triple("website", "🔗", "Website / social link")
)
private val ONLY_ME = listOf("city", "hometown", "birthday")

@Composable
private fun Stat(number: Int, label: String, modifier: Modifier) {
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Text("$number", fontSize = 22.sp, fontWeight = FontWeight.ExtraBold)
        Text(label, fontSize = 12.sp)
    }
}

@Composable
private fun InfoCard(icon: String, label: String, value: String, note: String = "") {
    Row(
        Modifier.fillMaxWidth().padding(vertical = 4.dp).glass(RoundedCornerShape(22.dp)).padding(14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(icon, fontSize = 22.sp)
        Column(Modifier.padding(start = 14.dp)) {
            Text(if (note.isEmpty()) label else "$label · $note", fontSize = 12.sp, color = Accent)
            Text(value, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
        }
    }
}

/** userId 0 is your own profile. */
@Composable
fun ProfileScreen(token: String, userId: Int, back: (() -> Unit)?, openPeer: (Peer) -> Unit) {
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
    var ask by remember { mutableStateOf<Ask?>(null) }
    val values = remember { mutableStateMapOf<String, String>() }
    val audience = remember { mutableStateMapOf<String, String>() }
    val scope = rememberCoroutineScope()
    val context = LocalContext.current

    LaunchedEffect(reload) {
        runCatching { JSONObject(Api.get("profile/full?id=$userId", token)) }
            .onSuccess { me = it }.onFailure { message = it.message ?: "" }
    }
    LaunchedEffect(Unit) {
        launch { Realtime.events.collect { if (it.optString("t") == "friend") reload++ } }
        repeat(20) { delay(70); step++ }
    }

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
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(18.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        if (back != null) TextButton(onClick = back, modifier = Modifier.align(Alignment.Start)) { Text("← Back") }
        val user = me ?: run {
            if (message.isEmpty()) CircularProgressIndicator() else Text(message)
            return@Column
        }
        val id = user.getInt("id")
        val mine = user.getBoolean("mine")
        val name = "${user.optString("first")} ${user.optString("last")}"
        val info = user.getJSONObject("info")
        fun body() = JSONObject().put("peer", id)

        PhotoAvatar(token, id, user.optLong("ver"), name, 132)
        Text(name, Modifier.padding(top = 10.dp), fontSize = 25.sp, fontWeight = FontWeight.ExtraBold)
        Row(Modifier.fillMaxWidth().padding(vertical = 12.dp).glass(RoundedCornerShape(26.dp)).padding(14.dp)) {
            Stat(user.optInt("posts"), "Posts", Modifier.weight(1f))
            Stat(user.optInt("followers"), "Followers", Modifier.weight(1f))
            Stat(user.optInt("following"), "Following", Modifier.weight(1f))
        }
        Text("@${user.optString("username")}", color = Accent, fontWeight = FontWeight.Bold)
        Text(
            "Joined " + SimpleDateFormat("d MMMM yyyy", Locale.US).format(Date(user.optLong("created"))),
            fontSize = 13.sp
        )

        if (mine) Text("❤️ ${user.optInt("likes")} profile likes", Modifier.padding(8.dp))
        else {
            val liked = user.getBoolean("liked")
            val iFollow = user.getString("iFollow")
            Row(Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Chip((if (liked) "❤️ " else "🤍 ") + user.optInt("likes"), liked) {
                    act("") { Api.post("like", body().put("on", !liked), token) }
                }
                Chip(
                    when (iFollow) { "yes" -> "Following"; "requested" -> "Requested"; else -> "Follow" },
                    iFollow == "no"
                ) {
                    if (iFollow == "no") act("Request sent") { Api.post("follow", body(), token) }
                    else ask = Ask(
                        if (iFollow == "yes") "Unfollow?" else "Cancel request?", name,
                        if (iFollow == "yes") "Unfollow" else "Cancel request"
                    ) { act("") { Api.post("unfollow", body(), token) } }
                }
                if (user.getBoolean("canMessage")) Chip("💬 Message", false) {
                    openPeer(Peer(id, name, user.optString("username")))
                }
            }
            if (user.getString("followsMe") == "requested") Button(onClick = {
                ask = Ask("Accept request?", "$name will follow you.", "Accept") {
                    act("Accepted") { Api.post("follow/respond", body().put("accept", true), token) }
                }
            }) { Text("Accept follow request") }
        }
        if (message.isNotEmpty()) Text(message, Modifier.padding(6.dp), color = Accent)

        if (!editing) {
            FIELDS.forEachIndexed { i, (key, icon, label) ->
                info.optJSONObject(key)?.let { item ->
                    AnimatedVisibility(step > i, enter = fadeIn() + slideInVertically { it }) {
                        val who = item.optString("who")
                        InfoCard(icon, label, item.optString("v"),
                            if (!mine) "" else if (who == "me") "Only me" else who.replaceFirstChar { it.uppercase() })
                    }
                }
            }
            if (mine) {
                InfoCard("📱", "Phone", user.optString("phone"), "Only me")
                InfoCard("✉️", "Gmail", user.optString("email"), "Only me")
                Button(onClick = {
                    first = user.optString("first"); last = user.optString("last")
                    phone = user.optString("phone"); email = user.optString("email")
                    password = ""; code = ""; waiting = false; message = ""
                    FIELDS.forEach { (key, _, _) ->
                        val item = info.optJSONObject(key)
                        values[key] = item?.optString("v") ?: ""
                        audience[key] = item?.optString("who") ?: if (key in ONLY_ME) "me" else "everyone"
                    }
                    editing = true
                }, modifier = Modifier.fillMaxWidth().padding(top = 12.dp).height(52.dp)) { Text("✏️ Edit profile") }
            }
        } else {
            TextButton(onClick = {
                picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
            }) { Text("📷 Change picture") }
            if (user.optLong("ver") > 0) TextButton(onClick = {
                ask = Ask("Remove picture?", "Your profile picture will be removed.", "Remove") {
                    act("Picture removed") { Api.post("avatar/set", JSONObject().put("data", ""), token) }
                }
            }) { Text("Remove picture") }

            Box4(first, { first = it }, "First name")
            Box4(last, { last = it }, "Last name")
            FIELDS.forEach { (key, icon, label) ->
                Box4(values[key] ?: "", { values[key] = it.take(150) }, "$icon $label")
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf("everyone" to "Everyone", "followers" to "Followers", "me" to "Only me")
                        .forEach { (who, text) -> Chip(text, audience[key] == who) { audience[key] = who } }
                }
            }
            Button(onClick = {
                act("Profile saved") {
                    Api.post("profile", JSONObject().put("first", first).put("last", last)
                        .put("username", user.optString("username")), token)
                    val items = JSONArray()
                    FIELDS.forEach { (key, _, _) ->
                        items.put(JSONObject().put("k", key).put("v", values[key] ?: "").put("who", audience[key]))
                    }
                    Api.post("info/save", JSONObject().put("items", items), token)
                    editing = false
                }
            }, modifier = Modifier.fillMaxWidth().padding(top = 10.dp)) { Text("Save profile") }

            Box4(password, { password = it }, "Password (needed for phone or Gmail)", secret = true)
            Box4(phone, { phone = it }, "Phone", number = true)
            Button(onClick = {
                ask = Ask("Change phone?", "You will log in with $phone.", "Change") {
                    act("Phone saved") {
                        Api.post("profile/phone", JSONObject().put("phone", phone).put("password", password), token)
                    }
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
            TextButton(onClick = {
                ask = Ask("Close editing?", "Unsaved changes will be lost.", "Close") { editing = false }
            }) { Text("Close") }
        }
    }
    ConfirmDialog(ask) { ask = null }
}
