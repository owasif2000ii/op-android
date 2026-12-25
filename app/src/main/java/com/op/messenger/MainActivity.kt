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
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat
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
                        if (!splash) Effects(token != null)
                    }
                }
            }
        }
    }
}

@Composable
fun Main(token: String, setToken: (String) -> Unit, signOut: () -> Unit) {
    var peer by remember { mutableStateOf<Peer?>(null) }
    var channel by remember { mutableStateOf(false) }
    var settings by remember { mutableStateOf(false) }
    var extras by remember { mutableStateOf(false) }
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
    LaunchedEffect(Notify.openPeer) {
        Notify.openPeer?.let {
            settings = false
            extras = false
            channel = it.id == 0
            peer = if (it.id == 0) null else it
            Notify.clear(context, it.id)
            Notify.openPeer = null
        }
    }
    LaunchedEffect(peer, channel) {
        peer?.let { Notify.clear(context, it.id) }
        if (channel) Notify.clear(context, 0)
    }
    BackHandler(peer != null || channel || settings || extras) {
        peer = null; channel = false; settings = false; extras = false
    }

    val current = peer
    when {
        current != null -> key(current.id) { ChatScreen(token, current) { peer = null } }
        channel -> ChannelScreen(token) { channel = false }
        settings -> SettingsScreen(token, setToken, signOut) { settings = false }
        extras -> ExtrasScreen { extras = false }
        else -> ChatList(
            token,
            openPeer = { peer = it },
            openChannel = { channel = true },
            openSettings = { settings = true },
            openExtras = { extras = true }
        )
    }
}
