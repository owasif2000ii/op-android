package com.op.messenger

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.Crossfade
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat

class MainActivity : ComponentActivity() {
    override fun onStart() {
        super.onStart()
        Realtime.resume()
    }

    override fun onStop() {
        Realtime.pause()
        super.onStop()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        Ui.load(this)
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
                    Crossfade(splash, label = "splash") { showSplash ->
                        if (showSplash) Splash { splash = false }
                        else Box(Modifier.fillMaxSize().safeDrawingPadding()) {
                            val t = token
                            if (t == null) AuthFlow { newToken, _ -> setToken(newToken) }
                            else Main(t, ::setToken, ::signOut)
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
    var channel by remember { mutableStateOf(false) }
    var settings by remember { mutableStateOf(false) }

    LaunchedEffect(token) { Realtime.start(token, signOut) }
    BackHandler(peer != null || channel || settings) {
        peer = null; channel = false; settings = false
    }

    val current = peer
    when {
        current != null -> key(current.id) { ChatScreen(token, current) { peer = null } }
        channel -> ChannelScreen(token) { channel = false }
        settings -> SettingsScreen(token, setToken, signOut) { settings = false }
        else -> ChatList(
            token,
            openPeer = { peer = it },
            openChannel = { channel = true },
            openSettings = { settings = true }
        )
    }
}
