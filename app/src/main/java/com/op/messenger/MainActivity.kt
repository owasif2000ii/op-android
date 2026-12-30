package com.op.messenger

import android.Manifest
import android.content.Intent
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.Crossfade
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import org.json.JSONArray
import org.json.JSONObject

class MainActivity : ComponentActivity() {
    override fun onStart() {
        super.onStart()
        Realtime.resume()
    }

    override fun onStop() {
        Realtime.pause()
        super.onStop()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        readTarget(intent)
    }

    private fun readTarget(intent: Intent) {
        val id = intent.getIntExtra("peer", -1)
        if (id >= 0) Notify.openPeer = Peer(
            id, intent.getStringExtra("name").orEmpty(), intent.getStringExtra("username").orEmpty()
        )
        intent.removeExtra("peer")
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        Ui.load(this)
        Quick.load(this)
        // If the app closed inside a themed chat, bring back the normal wallpaper.
        val walls = getSharedPreferences("chatwall", MODE_PRIVATE)
        walls.getString("base", null)?.let {
            Ui.saveWall(it)
            walls.edit().remove("base").apply()
        }
        readTarget(intent)
        val prefs = getSharedPreferences("op", MODE_PRIVATE)
        setContent {
            val dark = when (Ui.theme) {
                "light" -> false
                "dark" -> true
                else -> isSystemInDarkTheme()
            }
            val view = LocalView.current
            SideEffect {
                WindowCompat.getInsetsController(window, view).apply {
                    isAppearanceLightStatusBars = !dark
                    isAppearanceLightNavigationBars = !dark
                }
            }
            OPTheme(dark) {
                var splash by rememberSaveable { mutableStateOf(true) }
                var token by remember { mutableStateOf(prefs.getString("token", null)) }

                fun setToken(t: String) {
                    prefs.edit().putString("token", t).apply()
                    token = t
                }
                fun signOut() {
                    Realtime.stop()
                    GroupNav.open = null
                    prefs.edit().clear().apply()
                    token = null
                }

                Surface(Modifier.fillMaxSize()) {
                    Box {
                        Crossfade(splash, label = "splash") { showSplash ->
                            if (showSplash) Splash { splash = false }
                            else Box(Modifier.fillMaxSize().safeDrawingPadding()) {
                                val t = token
                                if (t == null) AuthFlow { newToken, _ -> setToken(newToken) }
                                else Main(t, ::setToken, ::signOut)
                            }
                        }
                        if (!splash) {
                            Effects(token != null)
                            UpdateGate()
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun Main(token: String, setToken: (String) -> Unit, signOut: () -> Unit) {
    var peer by remember { mutableStateOf<Peer?>(null) }
    var info by remember { mutableStateOf<Peer?>(null) }
    var profile by remember { mutableStateOf<Int?>(null) }
    var channel by remember { mutableStateOf(false) }
    var extras by remember { mutableStateOf(false) }
    var tab by rememberSaveable { mutableStateOf("chats") }
    var startPrivate by remember { mutableStateOf(false) }
    var requests by remember { mutableIntStateOf(0) }
    var refresh by remember { mutableIntStateOf(0) }
    val context = LocalContext.current
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {}

    LaunchedEffect(Unit) {
        if (Build.VERSION.SDK_INT >= 33) permission.launch(Manifest.permission.POST_NOTIFICATIONS)
    }
    LaunchedEffect(token) {
        Realtime.start(token, signOut)
        Notify.register(token)
        runCatching { Ui.season = JSONObject(Api.get("config", token)).getString("season") }
    }
    LaunchedEffect(Unit) {
        Realtime.events.collect { if (it.optString("t") == "friend") refresh++ }
    }
    LaunchedEffect(refresh, tab, Realtime.connected) {
        runCatching { JSONObject(Api.get("follow/list", token)).getJSONArray("incoming").length() }
            .onSuccess { requests = it }
    }
    LaunchedEffect(Notify.openPeer) {
        val target = Notify.openPeer ?: return@LaunchedEffect
        extras = false
        profile = null
        info = null
        peer = null
        GroupNav.open = null
        channel = target.id == 0
        tab = "chats"
        if (target.id > 0) {
            // A private chat must not open without the PIN.
            val private = runCatching {
                val a = JSONArray(Api.get("chats", token))
                (0 until a.length()).map { a.getJSONObject(it) }
                    .first { it.getJSONObject("user").getInt("id") == target.id }.getBoolean("private")
            }.getOrDefault(true)
            if (private) startPrivate = true else peer = target
        }
        Notify.clear(context, target.id)
        Notify.openPeer = null
    }
    LaunchedEffect(peer, channel) {
        peer?.let { Notify.clear(context, it.id) }
        if (channel) Notify.clear(context, 0)
    }
    BackHandler(peer != null || profile != null || channel || extras || tab != "chats") {
        when {
            profile != null -> profile = null
            info != null -> info = null
            peer != null -> peer = null
            channel || extras -> { channel = false; extras = false }
            else -> tab = "chats"
        }
    }

    val current = peer
    val viewing = profile
    val details = info
    when {
        viewing != null -> key(viewing) {
            ProfileScreen(token, viewing, { profile = null }) {
                peer = it; profile = null; info = null; GroupNav.open = null
            }
        }
        details != null -> key(details.id) {
            ChatInfo(
                token, details, openProfile = { profile = details.id },
                renamed = { peer = it; info = it },
                openGroup = { gid, name ->
                    info = null; peer = null; tab = "chats"; GroupNav.open = gid to name
                },
                back = { info = null }
            )
        }
        current != null -> key(current.id) {
            DisposableEffect(current.id) {
                val walls = context.getSharedPreferences("chatwall", 0)
                val own = walls.getString("${current.id}", null)
                if (own != null) {
                    walls.edit().putString("base", Ui.wall).apply()
                    Ui.saveWall(own)
                }
                onDispose {
                    if (own != null) {
                        Ui.saveWall(walls.getString("base", "Auto")!!)
                        walls.edit().remove("base").apply()
                    }
                }
            }
            ChatScreen(token, current, { info = current }) { peer = null }
        }
        channel -> ChannelScreen(token) { channel = false }
        extras -> ExtrasScreen { extras = false }
        else -> Box(Modifier.fillMaxSize()) {
            Column(Modifier.fillMaxSize()) {
                Box(Modifier.weight(1f)) {
                    when (tab) {
                        "requests" -> RequestsScreen(token, { peer = it }) { profile = it }
                        "profile" -> ProfileScreen(token, 0, null) { peer = it }
                        "settings" -> MoreSettings(token, setToken, signOut, { tab = "profile" }) { tab = "chats" }
                        else -> key(startPrivate) {
                            ChatList(
                                token, openPeer = { peer = it; startPrivate = false },
                                openChannel = { channel = true }, openExtras = { extras = true },
                                openProfile = { profile = it }, startPrivate = startPrivate
                            )
                        }
                    }
                }
                Row(
                    Modifier.fillMaxWidth().padding(14.dp, 8.dp).glass(RoundedCornerShape(32.dp)).padding(6.dp),
                    horizontalArrangement = Arrangement.SpaceEvenly
                ) {
                    listOf(
                        Triple("chats", "💬", "Chats"), Triple("requests", "🤝", "Requests"),
                        Triple("profile", "👤", "Profile"), Triple("settings", "⚙️", "Settings")
                    ).forEach { (key, icon, label) ->
                        val on = tab == key
                        Column(
                            Modifier.bounce { tab = key }.padding(10.dp, 4.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            BadgedBox(badge = { if (key == "requests" && requests > 0) Badge { Text("$requests") } }) {
                                Text(icon, fontSize = 22.sp)
                            }
                            Text(
                                label, fontSize = 11.sp,
                                fontWeight = if (on) FontWeight.Bold else FontWeight.Normal,
                                color = if (on) Accent else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
            GroupNav.open?.let { (gid, name) ->
                Surface(
                    Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background,
                    contentColor = MaterialTheme.colorScheme.onBackground
                ) {
                    GroupChat(token, gid, name, { profile = it }) { GroupNav.open = null }
                }
            }
        }
    }
}
