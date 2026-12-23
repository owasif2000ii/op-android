package com.op.messenger

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.Crossfade
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import kotlinx.coroutines.launch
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

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val prefs = getSharedPreferences("op", MODE_PRIVATE)
        setContent {
            OPTheme {
                var splash by rememberSaveable { mutableStateOf(true) }
                var token by remember { mutableStateOf(prefs.getString("token", null)) }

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
                            if (t == null) AuthFlow { newToken, _ ->
                                prefs.edit().putString("token", newToken).apply()
                                token = newToken
                            }
                            else Main(t, ::signOut)
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun Main(token: String, signOut: () -> Unit) {
    var peer by remember { mutableStateOf<Peer?>(null) }
    var channel by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    LaunchedEffect(token) { Realtime.start(token, signOut) }
    BackHandler(peer != null || channel) { peer = null; channel = false }

    val current = peer
    when {
        current != null -> key(current.id) { ChatScreen(token, current) { peer = null } }
        channel -> ChannelScreen(token) { channel = false }
        else -> ChatList(
            token,
            openPeer = { peer = it },
            openChannel = { channel = true },
            logout = {
                scope.launch {
                    runCatching { Api.post("logout", JSONObject(), token) }
                    signOut()
                }
            }
        )
    }
}
