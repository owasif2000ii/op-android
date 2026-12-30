package com.op.messenger

import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.util.Base64
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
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

/** Users who have the blue tick. */
object Badges {
    val ids = mutableStateListOf<Int>()
    private var last = 0L

    suspend fun refresh(token: String) {
        val now = System.currentTimeMillis()
        if (now - last < 30000) return
        last = now
        runCatching { JSONArray(Api.get("verified", token)) }.onSuccess { a ->
            ids.clear()
            ids.addAll(List(a.length()) { a.getInt(it) })
        }
    }
}

private val photos = mutableStateMapOf<String, ImageBitmap>()

@Composable
fun PhotoAvatar(token: String, id: Int, ver: Long, name: String, size: Int = 54) {
    val key = "$id:$ver"
    LaunchedEffect(key) {
        Badges.refresh(token)
        if (ver > 0 && key !in photos) runCatching {
            val bytes = Base64.decode(JSONObject(Api.get("avatar?id=$id", token)).getString("data"), Base64.DEFAULT)
            android.graphics.BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.let { photos[key] = it.asImageBitmap() }
        }
    }
    Box {
        val image = photos[key]
        if (image != null && ver > 0) Image(
            image, null, Modifier.size(size.dp).clip(CircleShape), contentScale = ContentScale.Crop
        ) else Avatar(name.take(1).uppercase(), size)
    }
}

@Composable
fun Box4(value: String, onChange: (String) -> Unit, label: String, number: Boolean = false, secret: Boolean = false) {
    OutlinedTextField(
        value, onChange, Modifier.fillMaxWidth().padding(vertical = 4.dp), label = { Text(label) },
        singleLine = true, shape = RoundedCornerShape(12.dp),
        keyboardOptions = KeyboardOptions(keyboardType = if (number) KeyboardType.Number else KeyboardType.Text),
        visualTransformation = if (secret) PasswordVisualTransformation() else VisualTransformation.None
    )
}

@Composable
private fun SmallButton(text: String, primary: Boolean, modifier: Modifier = Modifier, click: () -> Unit) {
    val shape = RoundedCornerShape(9.dp)
    Box(
        modifier.height(34.dp).bounce(click).then(
            if (primary) Modifier.background(Brush.linearGradient(listOf(Accent, Pink)), shape)
            else Modifier.glass(shape)
        ).padding(horizontal = 14.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1,
            color = if (primary) Color.White else MaterialTheme.colorScheme.onSurface
        )
    }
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
        Modifier.fillMaxWidth().padding(20.dp).glass(RoundedCornerShape(20.dp)).padding(22.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text("🔒", fontSize = 40.sp)
        val setting = hasPin == false || forgot
        Text(if (setting) "Set a 4-digit PIN" else "Enter your PIN", fontWeight = FontWeight.Bold, fontSize = 18.sp)
        Box4(pin, { pin = it.filter(Char::isDigit).take(4) }, "PIN", number = true, secret = true)
        if (forgot) Box4(password, { password = it }, "Account password", secret = true)
        SmallButton(if (setting) "Save and open" else "Unlock", true, Modifier.fillMaxWidth()) {
            if (pin.length == 4 && hasPin != null) scope.launch {
                runCatching {
                    val body = JSONObject().put("pin", pin).put("password", password)
                    Api.post(if (setting) "private/pin" else "private/open", body, token)
                }.onSuccess { open() }.onFailure { error = it.message ?: ""; pin = "" }
            }
        }
        if (hasPin == true && !forgot) TextButton(onClick = { forgot = true }) { Text("Forgot PIN?") }
        if (error.isNotEmpty()) Text(error, color = MaterialTheme.colorScheme.error)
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
    fun sure(title: String, text: String, button: String, path: String, body: JSONObject) {
        ask = Ask(title, text, button) {
            scope.launch {
                runCatching { Api.post(path, body, token) }
                    .onSuccess { error = ""; reload++ }.onFailure { error = it.message ?: "" }
            }
        }
    }

    Column(Modifier.fillMaxSize()) {
        Text("Requests", Modifier.padding(18.dp, 12.dp), fontSize = 24.sp, fontWeight = FontWeight.Bold)
        Row(Modifier.fillMaxWidth()) {
            listOf("incoming" to "Requests", "followers" to "Followers", "following" to "Following", "outgoing" to "Sent")
                .forEach { (key, name) ->
                    val on = tab == key
                    Column(
                        Modifier.weight(1f).clickable { tab = key }.padding(top = 6.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text("${data?.optJSONArray(key)?.length() ?: 0}", fontWeight = FontWeight.Bold)
                        Text(
                            name, fontSize = 12.sp,
                            color = if (on) Accent else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Box(
                            Modifier.padding(top = 6.dp).fillMaxWidth().height(2.dp)
                                .background(if (on) Accent else Color.Transparent)
                        )
                    }
                }
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.outline)
        if (error.isNotEmpty()) Text(error, Modifier.padding(16.dp), color = MaterialTheme.colorScheme.error)
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
            val list = data?.optJSONArray(tab)?.let { people(it) }.orEmpty()
            if (list.isEmpty()) Text(
                "Nothing here yet.", Modifier.padding(32.dp), color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            list.forEach { p ->
                val name = p.peer.name
                fun body() = JSONObject().put("peer", p.peer.id)
                Row(
                    Modifier.fillMaxWidth().clickable { openProfile(p.peer.id) }.padding(16.dp, 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    PhotoAvatar(token, p.peer.id, p.ver, name, 46)
                    Column(Modifier.weight(1f)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                name, Modifier.weight(1f, fill = false), fontWeight = FontWeight.SemiBold,
                                maxLines = 1, overflow = TextOverflow.Ellipsis
                            )
                            if (p.peer.id in Badges.ids) Verified(14)
                        }
                        Text(
                            "@${p.peer.username}", fontSize = 12.sp, maxLines = 1,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    when (tab) {
                        "incoming" -> {
                            SmallButton("Accept", true) {
                                sure("Accept request?", "$name will follow you and you can message each other.",
                                    "Accept", "follow/respond", body().put("accept", true))
                            }
                            SmallButton("Delete", false) {
                                sure("Delete request?", "$name will not follow you.", "Delete",
                                    "follow/respond", body().put("accept", false))
                            }
                        }
                        "outgoing" -> SmallButton("Cancel", false) {
                            sure("Cancel request?", "Your request to $name will be removed.", "Cancel request",
                                "unfollow", body())
                        }
                        else -> {
                            if (!p.private) SmallButton("Message", true) { openPeer(p.peer) }
                            SmallButton(if (tab == "followers") "Remove" else "Unfollow", false) {
                                if (tab == "followers") sure("Remove follower?", "$name will no longer follow you.",
                                    "Remove", "follower/remove", body())
                                else sure("Unfollow?", "You will no longer follow $name.", "Unfollow",
                                    "unfollow", body())
                            }
                        }
                    }
                }
            }
        }
    }
    ConfirmDialog(ask) { ask = null }
}

private val SECTIONS = listOf(
    "About" to listOf("bio" to "📝 Bio", "quote" to "💬 Favourite quote", "hobbies" to "⚽ Hobbies", "website" to "🔗 Website"),
    "Study" to listOf("school" to "🏫 School", "college" to "🎒 College", "university" to "🎓 University"),
    "Work" to listOf("job" to "💼 Job", "company" to "🏢 Workplace"),
    "Places" to listOf("city" to "🏙️ Current city", "hometown" to "🏡 Home address"),
    "Personal" to listOf("birthday" to "🎂 Birthday", "gender" to "🧑 Gender", "blood" to "🩸 Blood group", "relationship" to "💞 Relationship")
)
private val ONLY_ME = listOf("city", "hometown", "birthday")

@Composable
private fun Stat(number: Int, label: String, modifier: Modifier) {
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Text("$number", fontSize = 19.sp, fontWeight = FontWeight.Bold)
        Text(label, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun Section(title: String, rows: List<Pair<String, String>>) {
    if (rows.isEmpty()) return
    Column(Modifier.fillMaxWidth().padding(top = 12.dp).glass(RoundedCornerShape(16.dp)).padding(14.dp)) {
        Text(title, color = Accent, fontWeight = FontWeight.Bold, fontSize = 13.sp)
        rows.forEach { (label, value) ->
            Row(Modifier.padding(top = 8.dp)) {
                Text(
                    label, Modifier.weight(.42f), fontSize = 13.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(value, Modifier.weight(.58f), fontSize = 14.sp)
            }
        }
    }
}

/** userId 0 is your own profile. */
@Composable
fun ProfileScreen(token: String, userId: Int, back: (() -> Unit)?, openPeer: (Peer) -> Unit) {
    var me by remember { mutableStateOf<JSONObject?>(null) }
    var reload by remember { mutableIntStateOf(0) }
    var editing by remember { mutableStateOf(false) }
    var full by remember { mutableStateOf(false) }
    var first by remember { mutableStateOf("") }
    var last by remember { mutableStateOf("") }
    var phone by remember { mutableStateOf("") }
    var email by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var code by remember { mutableStateOf("") }
    var waiting by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf("") }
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
        Realtime.events.collect { if (it.optString("t") == "friend") reload++ }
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
            val big = ImageDecoder.decodeBitmap(source) { d, info, _ ->
                d.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                var sample = 1
                while (minOf(info.size.width, info.size.height) / (sample * 2) >= 640) sample *= 2
                d.setTargetSampleSize(sample)
            }
            val side = minOf(big.width, big.height)
            val square = Bitmap.createBitmap(big, (big.width - side) / 2, (big.height - side) / 2, side, side)
            val out = ByteArrayOutputStream()
            Bitmap.createScaledBitmap(square, 640, 640, true).compress(Bitmap.CompressFormat.JPEG, 75, out)
            Api.post("avatar/set", JSONObject().put("data", Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP)), token)
        }
    }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        if (back != null) TextButton(
            onClick = { if (editing) editing = false else back() }, modifier = Modifier.align(Alignment.Start)
        ) { Text("← Back") }
        val user = me ?: run {
            if (message.isEmpty()) CircularProgressIndicator() else Text(message)
            return@Column
        }
        val id = user.getInt("id")
        val mine = user.getBoolean("mine")
        val name = "${user.optString("first")} ${user.optString("last")}"
        val ver = user.optLong("ver")
        val info = user.getJSONObject("info")
        fun body() = JSONObject().put("peer", id)

        Box(Modifier.clickable { if (ver > 0) full = true }) { PhotoAvatar(token, id, ver, name, 108) }
        Row(Modifier.padding(top = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(name, fontSize = 21.sp, fontWeight = FontWeight.Bold)
            if (id in Badges.ids) Verified(19)
        }
        Text(
            "@${user.optString("username")} · Joined " +
                SimpleDateFormat("MMM yyyy", Locale.US).format(Date(user.optLong("created"))),
            fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Row(Modifier.fillMaxWidth().padding(top = 14.dp).glass(RoundedCornerShape(16.dp)).padding(12.dp)) {
            Stat(user.optInt("posts"), "Posts", Modifier.weight(1f))
            Stat(user.optInt("followers"), "Followers", Modifier.weight(1f))
            Stat(user.optInt("following"), "Following", Modifier.weight(1f))
        }

        if (!editing) {
            val liked = user.optBoolean("liked")
            Row(Modifier.fillMaxWidth().padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (mine) SmallButton("Edit profile", false, Modifier.weight(1f)) {
                    first = user.optString("first"); last = user.optString("last")
                    phone = user.optString("phone"); email = user.optString("email")
                    password = ""; code = ""; waiting = false; message = ""
                    SECTIONS.flatMap { it.second }.forEach { (key, _) ->
                        val item = info.optJSONObject(key)
                        values[key] = item?.optString("v") ?: ""
                        audience[key] = item?.optString("who") ?: if (key in ONLY_ME) "me" else "everyone"
                    }
                    editing = true
                } else {
                    val iFollow = user.getString("iFollow")
                    SmallButton(
                        when (iFollow) { "yes" -> "Following"; "requested" -> "Requested"; else -> "Follow" },
                        iFollow == "no", Modifier.weight(1f)
                    ) {
                        if (iFollow == "no") act("Request sent") { Api.post("follow", body(), token) }
                        else ask = Ask(
                            if (iFollow == "yes") "Unfollow?" else "Cancel request?", name,
                            if (iFollow == "yes") "Unfollow" else "Cancel request"
                        ) { act("") { Api.post("unfollow", body(), token) } }
                    }
                    if (user.optBoolean("canMessage")) SmallButton("Message", false, Modifier.weight(1f)) {
                        openPeer(Peer(id, name, user.optString("username")))
                    }
                    SmallButton(if (liked) "❤️ Liked" else "🤍 Like", false, Modifier.weight(1f)) {
                        act("") { Api.post("like", body().put("on", !liked), token) }
                    }
                }
            }
            if (!mine && user.optString("followsMe") == "requested") SmallButton(
                "Accept follow request", true, Modifier.fillMaxWidth().padding(top = 8.dp)
            ) {
                ask = Ask("Accept request?", "$name will follow you.", "Accept") {
                    act("Accepted") { Api.post("follow/respond", body().put("accept", true), token) }
                }
            }

            val profileLikes = user.optInt("likes")
            val postLikes = 0 // Posts arrive with the feed.
            Column(Modifier.fillMaxWidth().padding(top = 12.dp).glass(RoundedCornerShape(16.dp)).padding(16.dp)) {
                Text("❤️ Likes", fontWeight = FontWeight.Bold, fontSize = 16.sp)
                Row(Modifier.padding(top = 12.dp)) {
                    listOf("Total" to profileLikes + postLikes, "Profile" to profileLikes, "Posts" to postLikes)
                        .forEach { (label, n) ->
                            Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                                Text("$n", fontSize = 28.sp, fontWeight = FontWeight.ExtraBold, color = Pink)
                                Text(label, fontSize = 12.sp)
                            }
                        }
                }
            }
            SECTIONS.forEach { (title, fields) ->
                Section(title, fields.mapNotNull { (key, label) ->
                    info.optJSONObject(key)?.let {
                        val lock = if (mine && it.optString("who") == "me") "  🔒" else ""
                        label to it.optString("v") + lock
                    }
                })
            }
            if (mine) Section("Contact (only you)", listOf(
                "📱 Phone" to user.optString("phone"), "✉️ Gmail" to user.optString("email")
            ))
        } else {
            Row(Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SmallButton("Change picture", false) {
                    picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                }
                if (ver > 0) SmallButton("Remove picture", false) {
                    ask = Ask("Remove picture?", "Your profile picture will be removed.", "Remove") {
                        act("Picture removed") { Api.post("avatar/set", JSONObject().put("data", ""), token) }
                    }
                }
            }
            Box4(first, { first = it }, "First name")
            Box4(last, { last = it }, "Last name")
            SECTIONS.forEach { (title, fields) ->
                Text(title, Modifier.fillMaxWidth().padding(top = 12.dp), color = Accent, fontWeight = FontWeight.Bold)
                fields.forEach { (key, label) ->
                    Box4(values[key] ?: "", { values[key] = it.take(150) }, label)
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf("everyone" to "Everyone", "followers" to "Followers", "me" to "Only me")
                            .forEach { (who, text) ->
                                SmallButton(text, audience[key] == who, Modifier.weight(1f)) { audience[key] = who }
                            }
                    }
                }
            }
            SmallButton("Save profile", true, Modifier.fillMaxWidth().padding(top = 14.dp)) {
                ask = Ask("Save profile?", "Your changes will be visible as you chose.", "Save") {
                    act("Profile saved") {
                        Api.post("profile", JSONObject().put("first", first).put("last", last)
                            .put("username", user.optString("username")), token)
                        val items = JSONArray()
                        SECTIONS.flatMap { it.second }.forEach { (key, _) ->
                            items.put(JSONObject().put("k", key).put("v", values[key] ?: "").put("who", audience[key]))
                        }
                        Api.post("info/save", JSONObject().put("items", items), token)
                        editing = false
                    }
                }
            }

            Text("Contact", Modifier.fillMaxWidth().padding(top = 16.dp), color = Accent, fontWeight = FontWeight.Bold)
            Box4(password, { password = it }, "Password (needed for phone or Gmail)", secret = true)
            Box4(phone, { phone = it }, "Phone")
            SmallButton("Save phone", false, Modifier.fillMaxWidth()) {
                ask = Ask("Change phone?", "You will log in with $phone.", "Change") {
                    act("Phone saved") {
                        Api.post("profile/phone", JSONObject().put("phone", phone).put("password", password), token)
                    }
                }
            }
            Box4(email, { email = it.trim() }, "Gmail")
            SmallButton("Change Gmail", false, Modifier.fillMaxWidth()) {
                ask = Ask("Change Gmail?", "A code will be sent to $email.", "Send code") {
                    act("Code sent to the new Gmail") {
                        Api.post("profile/email", JSONObject().put("email", email).put("password", password), token)
                        waiting = true
                    }
                }
            }
            if (waiting) {
                Box4(code, { code = it.filter(Char::isDigit).take(6) }, "6-digit code", number = true)
                SmallButton("Verify", true, Modifier.fillMaxWidth()) {
                    if (code.length == 6) act("Gmail changed") {
                        Api.post("profile/email/verify", JSONObject().put("email", email).put("code", code), token)
                        waiting = false
                    }
                }
            }
            SmallButton("Close", false, Modifier.fillMaxWidth().padding(top = 8.dp)) {
                ask = Ask("Close editing?", "Unsaved changes will be lost.", "Close") { editing = false }
            }
        }
        if (message.isNotEmpty()) Text(message, Modifier.padding(10.dp), color = Accent)

        val picture = photos["$id:$ver"]
        if (full && picture != null) Dialog(
            onDismissRequest = { full = false }, properties = DialogProperties(usePlatformDefaultWidth = false)
        ) {
            Box(Modifier.fillMaxSize().background(Color.Black).clickable { full = false }) {
                Image(picture, "Profile picture", Modifier.fillMaxSize(), contentScale = ContentScale.Fit)
            }
        }
    }
    ConfirmDialog(ask) { ask = null }
}
