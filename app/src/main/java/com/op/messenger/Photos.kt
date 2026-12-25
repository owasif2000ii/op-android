package com.op.messenger

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.net.Uri
import android.util.Base64
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.ByteArrayOutputStream

private const val MARK = "📷 Photo"

/** The id hides in invisible characters, so previews simply read "📷 Photo". */
fun photoText(id: Long): String =
    MARK + id.toString(2).map { if (it == '0') '\u200B' else '\u200C' }.joinToString("")

fun photoId(text: String): Long? {
    if (!text.startsWith(MARK)) return null
    val code = text.removePrefix(MARK)
    if (code.isEmpty() || code.any { it != '\u200B' && it != '\u200C' }) return null
    return code.map { if (it == '\u200B') '0' else '1' }.joinToString("").toLongOrNull(2)
}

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
    return photoText(Api.post("image/add", JSONObject().put("data", data), token).getLong("id"))
}

private val cache = mutableStateMapOf<Long, ImageBitmap>()

@Composable
fun ChatImage(token: String, id: Long, onLong: () -> Unit) {
    var failed by remember(id) { mutableStateOf(false) }
    var full by remember { mutableStateOf(false) }
    LaunchedEffect(id) {
        if (id !in cache) runCatching {
            val bytes = Base64.decode(JSONObject(Api.get("image?id=$id", token)).getString("data"), Base64.DEFAULT)
            cache[id] = BitmapFactory.decodeByteArray(bytes, 0, bytes.size)!!.asImageBitmap()
        }.onFailure { failed = true }
    }
    val image = cache[id]
    Column {
        if (image != null) {
            Image(
                image, "Photo",
                Modifier.width(230.dp).heightIn(max = 300.dp).clip(RoundedCornerShape(16.dp))
                    .clickable { full = true },
                contentScale = ContentScale.Crop
            )
        } else Box(Modifier.size(200.dp, 140.dp), contentAlignment = Alignment.Center) {
            if (failed) Text("Picture unavailable") else CircularProgressIndicator()
        }
        Text("⋯ Options", Modifier.clickable(onClick = onLong).padding(4.dp))
    }
    if (full && image != null) Dialog(
        onDismissRequest = { full = false }, properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Box(Modifier.fillMaxSize().background(Color.Black).clickable { full = false }) {
            Image(image, "Photo", Modifier.fillMaxSize(), contentScale = ContentScale.Fit)
        }
    }
}
