package com.op.messenger

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.graphics.*
import android.os.Build
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.Person
import androidx.core.app.RemoteInput
import androidx.core.graphics.drawable.IconCompat
import com.google.firebase.messaging.FirebaseMessaging
import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage
import kotlinx.coroutines.*
import org.json.JSONArray
import org.json.JSONObject

const val SNOW = "[snow]"
fun plain(text: String) = text.removePrefix(SNOW)
fun preview(text: String) =
    if (text.startsWith(SNOW) || text.contains(": $SNOW")) "❄️ Secret message" else text

private fun session(context: Context) =
    context.getSharedPreferences("op", Context.MODE_PRIVATE).getString("token", null)

object Notify {
    var openPeer by mutableStateOf<Peer?>(null)
    private const val CHANNEL = "messages"

    fun register(token: String) {
        FirebaseMessaging.getInstance().token.addOnSuccessListener { sendDevice(token, it) }
    }

    fun sendDevice(token: String, device: String) {
        CoroutineScope(Dispatchers.IO).launch {
            runCatching { Api.post("push/register", JSONObject().put("device", device), token) }
        }
    }

    fun clear(context: Context, id: Int) = NotificationManagerCompat.from(context).cancel(id)

    private fun avatar(name: String): Bitmap {
        val b = Bitmap.createBitmap(128, 128, Bitmap.Config.ARGB_8888)
        val c = Canvas(b)
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        p.shader = LinearGradient(0f, 0f, 128f, 128f, 0xFF7C5CFF.toInt(), 0xFFFF5FA8.toInt(), Shader.TileMode.CLAMP)
        c.drawCircle(64f, 64f, 64f, p)
        p.shader = null
        p.color = Color.WHITE
        p.textSize = 56f
        p.textAlign = Paint.Align.CENTER
        p.isFakeBoldText = true
        c.drawText(name.take(1).uppercase(), 64f, 84f, p)
        return b
    }

    /** id > 0 is a friend, 0 the official channel, below 0 a group. */
    fun show(context: Context, id: Int, name: String, username: String, text: String) {
        val system = context.getSystemService(NotificationManager::class.java)
        system.createNotificationChannel(
            NotificationChannel(CHANNEL, "Messages", NotificationManager.IMPORTANCE_HIGH).apply {
                setSound(null, null)
                enableVibration(true)
            })
        val manager = NotificationManagerCompat.from(context)
        if (!manager.areNotificationsEnabled()) return

        val extras = Intent(context, MainActivity::class.java)
            .putExtra("peer", id).putExtra("name", name).putExtra("username", username)
            .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        val open = PendingIntent.getActivity(
            context, id, extras, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val icon = avatar(name)
        val person = Person.Builder().setName(name).setIcon(IconCompat.createWithBitmap(icon)).build()
        val me = Person.Builder().setName("You").build()
        val builder = NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_op)
            .setColor(0xFF7C5CFF.toInt())
            .setLargeIcon(icon)
            .setStyle(
                NotificationCompat.MessagingStyle(me)
                    .addMessage(text, System.currentTimeMillis(), person)
            )
            .setContentIntent(open)
            .setCategory(NotificationCompat.CATEGORY_MESSAGE)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)

        if (id > 0) {
            val mutable = if (Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else 0
            val reply = PendingIntent.getBroadcast(
                context, id,
                Intent(context, ReplyReceiver::class.java)
                    .putExtra("peer", id).putExtra("name", name).putExtra("username", username),
                mutable or PendingIntent.FLAG_UPDATE_CURRENT
            )
            builder.addAction(
                NotificationCompat.Action.Builder(R.drawable.ic_op, "Reply", reply)
                    .addRemoteInput(RemoteInput.Builder("text").setLabel("Write a message…").build())
                    .build()
            )
        }
        try {
            manager.notify(id, builder.build())
        } catch (e: SecurityException) {
        }
    }
}

class PushService : FirebaseMessagingService() {
    override fun onNewToken(token: String) {
        session(this)?.let { Notify.sendDevice(it, token) }
    }

    override fun onMessageReceived(message: RemoteMessage) {
        val token = session(this) ?: return
        val d = message.data
        val type = d["type"]
        if (type == "chat") runBlocking {
            runCatching {
                Api.post("delivered", JSONObject().put("ids", JSONArray().put(d["id"]!!.toLong())), token)
            }
        }
        Ui.load(this)
        if (!Ui.notify) return
        val id = when (type) {
            "notice" -> 0
            "group" -> -(d["gid"]?.toIntOrNull() ?: return)
            else -> d["from"]?.toIntOrNull() ?: return
        }
        Notify.show(
            this, id, if (type == "notice") "One Peice Official" else d["name"].orEmpty(),
            d["username"].orEmpty(), preview(d["text"].orEmpty())
        )
        if (Ui.sound) {
            chime(this)
            Thread.sleep(900)
        }
    }
}

class ReplyReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val text = RemoteInput.getResultsFromIntent(intent)?.getCharSequence("text")?.toString() ?: return
        val token = session(context) ?: return
        val id = intent.getIntExtra("peer", 0)
        val pending = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            val sent = runCatching {
                Api.post("send", JSONObject().put("to", id).put("text", text), token)
            }.isSuccess
            Notify.show(
                context, id, intent.getStringExtra("name").orEmpty(),
                intent.getStringExtra("username").orEmpty(),
                if (sent) "✓ Reply sent: $text" else "Reply not sent. Open the app."
            )
            pending.finish()
        }
    }
}
