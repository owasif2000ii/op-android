package com.op.messenger

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.Crossfade
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import org.json.JSONObject

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val prefs = getSharedPreferences("op", MODE_PRIVATE)
        setContent {
            OPTheme {
                var splash by rememberSaveable { mutableStateOf(true) }
                var token by remember { mutableStateOf(prefs.getString("token", null)) }
                var name by remember { mutableStateOf(prefs.getString("name", "") ?: "") }

                Surface(Modifier.fillMaxSize()) {
                    Crossfade(splash, label = "splash") { showSplash ->
                        if (showSplash) Splash { splash = false }
                        else Box(Modifier.fillMaxSize().safeDrawingPadding()) {
                            if (token == null) AuthFlow { t, user ->
                                name = user.optString("first")
                                prefs.edit().putString("token", t).putString("name", name).apply()
                                token = t
                            }
                            else Home(name) {
                                val old = token
                                prefs.edit().clear().apply()
                                token = null
                                old
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun Home(name: String, onLogout: () -> String?) {
    val scope = rememberCoroutineScope()
    Column(
        Modifier.fillMaxSize().padding(32.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text("Welcome, $name", style = MaterialTheme.typography.headlineMedium)
        Spacer(Modifier.height(8.dp))
        Text("Chats arrive in the next update.")
        Spacer(Modifier.height(24.dp))
        OutlinedButton(onClick = {
            val t = onLogout()
            scope.launch { runCatching { Api.post("logout", JSONObject(), t) } }
        }) { Text("Log out") }
    }
}
