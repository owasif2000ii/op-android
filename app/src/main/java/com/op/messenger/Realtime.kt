package com.op.messenger

import android.os.Handler
import android.os.Looper
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.flow.MutableSharedFlow
import okhttp3.*
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit

object Realtime {
    val events = MutableSharedFlow<JSONObject>(extraBufferCapacity = 500)
    var connected by mutableStateOf(false)
        private set

    private val client = OkHttpClient.Builder().pingInterval(30, TimeUnit.SECONDS).build()
    private val main = Handler(Looper.getMainLooper())
    private var socket: WebSocket? = null
    private var token: String? = null
    private var active = true
    private var onLogout: () -> Unit = {}
    private val retry = Runnable { connect() }

    fun start(t: String, logout: () -> Unit) {
        onLogout = logout
        if (token != t) {
            drop()
            token = t
        }
        connect()
    }

    fun stop() { token = null; drop() }
    fun pause() { active = false; drop() }
    fun resume() { active = true; connect() }
    fun send(data: JSONObject): Boolean = connected && socket?.send(data.toString()) == true

    private fun drop() {
        main.removeCallbacks(retry)
        socket?.close(1000, null)
        socket = null
        connected = false
    }

    private fun lost(ws: WebSocket, loggedOut: Boolean) = main.post {
        if (ws !== socket) return@post
        socket = null
        connected = false
        if (loggedOut) {
            token = null
            onLogout()
        } else if (active && token != null) main.postDelayed(retry, 3000)
    }

    private fun connect() {
        val t = token ?: return
        if (!active || socket != null) return
        val request = Request.Builder().url("wss://${Api.HOST}/ws?token=$t").build()
        socket = client.newWebSocket(request, object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                main.post { if (webSocket === socket) connected = true }
            }

            override fun onMessage(webSocket: WebSocket, text: String) {
                val e = runCatching { JSONObject(text) }.getOrNull() ?: return
                if (e.optString("t") == "msg") {
                    val m = e.getJSONObject("message")
                    if (!m.optBoolean("mine")) webSocket.send(
                        JSONObject().put("t", "delivered")
                            .put("ids", JSONArray().put(m.getLong("id"))).toString()
                    )
                }
                events.tryEmit(e)
            }

            override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
                webSocket.close(1000, null)
                lost(webSocket, code == 4001)
            }

            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                lost(webSocket, response?.code == 401)
            }
        })
    }
}
