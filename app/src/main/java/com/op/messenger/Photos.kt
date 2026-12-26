package com.op.messenger

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.media.MediaPlayer
import android.net.Uri
import android.util.Base64
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File

private const val PHOTO = "📷 Photo"
private const val VOICE = "🎤 Voice"

/** The id hides in invisible characters, so previews simply read "📷 Photo" or "🎤 Voice". */
private fun encode(id: Long) =
    id.toString(2).map { if (it == '0') '\u200B' else '\u200C' }.joinToString("")

private fun decode(text: String, mark: String): Long? {
    if (!text.startsWith(mark)) return null
    val code = text.removePrefix(mark)
    if (code.isEmpty() || code.any { it != '\u200B' && it != '\u200C' }) return null
    return code.map { if (it == '\u200B') '0' else '1' }.joinToString("").toLongOrNull(2)
}

fun photoText(id: Long) = PHOTO + encode(id)
fun photoId(text: String) = decode(text, PHOTO)
fun voiceText(id: Long) = VOICE + encode(id)
fun voiceId(text: String) = decode(text, VOICE)

private suspend fun upload(data: String, token: String): Long =
    Api.post("media/add", JSONObject().put("data", data), token).getLong("id")

private suspend fun download(id: Long, token: String): ByteArray =
    Base64.decode(JSONObject(Api.get("media?id=$id", token)).getString("data"), Base64.DEFAULT)

suspend fun uploadPhoto(context: Context, uri: Uri, token: String): String {
    val data = withContext(Dispatchers.Default) {
        val source = ImageDecoder.createSource(context.contentResolver, uri)
        val bitmap = ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            val largest = maxOf(info.size.width, info.size.height)
            if (largest > 1280) decoder.setTargetSize(
                info.size.width * 1280 / largest, info.size.height * 1280 / largest
            )
        }
        var quality = 80
        var text: String
        do {
            val out = ByteArrayOutputStream()
            bitmap.compress(Bitmap.CompressFormat.JPEG, quality, out)
            text = Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP)
            quality -= 15
        } while (text.length > 650000 && quality > 10)
        text
    }
    return photoText(upload(data, token))
}

suspend fun uploadVoice(file: File, token: String): String {
    val data = withContext(Dispatchers.IO) { Base64.encodeToString(file.readBytes(), Base64.NO_WRAP) }
    val text = voiceText(upload(data, token))
    file.delete()
    return text
}

private val cache = mutableStateMapOf<Long, ImageBitmap>()

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun ChatImage(token: String, id: Long, onLong: () -> Unit) {
    var failed by remember(id) { mutableStateOf(false) }
    var full by remember { mutableStateOf(false) }
    LaunchedEffect(id) {
        if (id !in cache) runCatching {
            val bytes = download(id, token)
            cache[id] = BitmapFactory.decodeByteArray(bytes, 0, bytes.size)!!.asImageBitmap()
        }.onFailure { failed = true }
    }
    val image = cache[id]
    if (image != null) Image(
        image, "Photo",
        Modifier.width(230.dp).heightIn(max = 300.dp).clip(RoundedCornerShape(16.dp))
            .combinedClickable(onClick = { full = true }, onLongClick = onLong),
        contentScale = ContentScale.Crop
    ) else Box(
        Modifier.size(200.dp, 140.dp).combinedClickable(onClick = {}, onLongClick = onLong),
        contentAlignment = Alignment.Center
    ) {
        if (failed) Text("Picture unavailable") else CircularProgressIndicator()
    }
    if (full && image != null) Dialog(
        onDismissRequest = { full = false }, properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Box(Modifier.fillMaxSize().background(Color.Black).clickable { full = false }) {
            Image(image, "Photo", Modifier.fillMaxSize(), contentScale = ContentScale.Fit)
        }
    }
}

@Composable
fun VoicePlayer(token: String, id: Long) {
    val context = LocalContext.current
    var player by remember(id) { mutableStateOf<MediaPlayer?>(null) }
    var playing by remember(id) { mutableStateOf(false) }
    var progress by remember(id) { mutableFloatStateOf(0f) }
    var label by remember(id) { mutableStateOf("Voice message") }

    LaunchedEffect(id) {
        runCatching {
            val file = File(context.cacheDir, "voice_$id.m4a")
            if (!file.exists()) {
                val bytes = download(id, token)
                withContext(Dispatchers.IO) { file.writeBytes(bytes) }
            }
            val p = MediaPlayer()
            p.setDataSource(file.path)
            p.prepare()
            p.setOnCompletionListener { playing = false; progress = 0f }
            player = p
            val seconds = p.duration / 1000
            label = "%d:%02d".format(seconds / 60, seconds % 60)
        }.onFailure { label = "Voice unavailable" }
    }
    DisposableEffect(id) { onDispose { player?.release(); player = null } }
    LaunchedEffect(playing) {
        while (playing) {
            player?.let { progress = it.currentPosition.toFloat() / maxOf(1, it.duration) }
            delay(100)
        }
    }

    Row(Modifier.width(220.dp).padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(
            if (playing) "⏸" else "▶", fontSize = 24.sp,
            modifier = Modifier.clickable {
                player?.let {
                    if (playing) it.pause() else it.start()
                    playing = !playing
                }
            }.padding(end = 10.dp)
        )
        Column(Modifier.weight(1f)) {
            LinearProgressIndicator(
                progress = { progress }, modifier = Modifier.fillMaxWidth(),
                color = LocalContentColor.current
            )
            Text(label, fontSize = 12.sp)
        }
    }
}
