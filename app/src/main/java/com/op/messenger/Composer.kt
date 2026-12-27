package com.op.messenger

import android.Manifest
import android.content.ContentValues
import android.content.Context
import android.content.pm.PackageManager
import android.media.MediaRecorder
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.io.File

object Quick {
    var emoji by mutableStateOf("❤️")
        private set

    fun load(context: Context) {
        emoji = context.getSharedPreferences("composer", Context.MODE_PRIVATE).getString("quick", "❤️")!!
    }
    fun save(context: Context, value: String) {
        emoji = value
        context.getSharedPreferences("composer", Context.MODE_PRIVATE).edit().putString("quick", value).apply()
    }
}

@Composable
fun QuickEmojiDialog(close: () -> Unit) {
    val context = LocalContext.current
    AlertDialog(
        onDismissRequest = close,
        confirmButton = { TextButton(onClick = close) { Text("Close") } },
        title = { Text("Quick emoji: ${Quick.emoji}") },
        text = { EmojiGrid { Quick.save(context, it); close() } }
    )
}

/** Glass message bubble used by personal and group chats. */
@Composable
fun Modifier.bubble(mine: Boolean, shape: Shape): Modifier {
    val dark = isDark()
    val fill = if (mine) Brush.linearGradient(
        listOf(Accent.copy(alpha = if (dark) .62f else .9f), Pink.copy(alpha = if (dark) .48f else .85f))
    ) else SolidColor(Color.White.copy(alpha = if (dark) .10f else .78f))
    return clip(shape)
        .background(fill)
        .background(Brush.verticalGradient(listOf(Color.White.copy(alpha = if (dark) .12f else .2f), Color.Transparent)))
        .border(1.dp, Brush.linearGradient(listOf(Color.White.copy(alpha = .55f), Color.White.copy(alpha = .08f))), shape)
}

fun isEmojiOnly(text: String) = text.length in 1..14 &&
    text.all { !it.isLetterOrDigit() && !it.isWhitespace() } &&
    text.any { it.isSurrogate() || it.code in 0x2600..0x27BF || it.code == 0x2B50 }

private fun startRecorder(context: Context, file: File): MediaRecorder? {
    @Suppress("DEPRECATION")
    val r = if (Build.VERSION.SDK_INT >= 31) MediaRecorder(context) else MediaRecorder()
    return runCatching {
        r.setAudioSource(MediaRecorder.AudioSource.MIC)
        r.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
        r.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
        r.setAudioChannels(1)
        r.setAudioSamplingRate(22050)
        r.setAudioEncodingBitRate(32000)
        r.setOutputFile(file.path)
        r.prepare()
        r.start()
        r
    }.getOrElse { r.release(); null }
}

@Composable
private fun Mic(color: Color) {
    Canvas(Modifier.size(20.dp)) {
        val w = size.width
        val line = Stroke(1.8.dp.toPx(), cap = StrokeCap.Round)
        drawRoundRect(color, Offset(w * .33f, w * .04f), Size(w * .34f, w * .56f), CornerRadius(w * .17f), style = line)
        drawArc(color, 0f, 180f, false, Offset(w * .17f, w * .14f), Size(w * .66f, w * .64f), style = line)
        drawLine(color, Offset(w * .5f, w * .78f), Offset(w * .5f, w * .96f), line.width, StrokeCap.Round)
    }
}

@Composable
fun Composer(
    draft: String, onDraft: (String) -> Unit, secret: Boolean, onSecret: () -> Unit, editing: Boolean,
    onSend: () -> Unit, onQuick: (String) -> Unit, onPhotos: (List<Uri>) -> Unit, onVoice: (File) -> Unit
) {
    val context = LocalContext.current
    var menu by remember { mutableStateOf(false) }
    var recorder by remember { mutableStateOf<MediaRecorder?>(null) }
    var file by remember { mutableStateOf<File?>(null) }
    var seconds by remember { mutableIntStateOf(0) }
    var cameraUri by rememberSaveable { mutableStateOf("") }
    val pop = remember { Animatable(1f) }
    val scope = rememberCoroutineScope()
    LaunchedEffect(Unit) { Quick.load(context) }

    fun record() {
        val f = File(context.cacheDir, "record_${System.currentTimeMillis()}.m4a")
        seconds = 0
        file = f
        recorder = startRecorder(context, f)
    }
    fun finish(send: Boolean) {
        val r = recorder ?: return
        recorder = null
        val ok = runCatching { r.stop() }.isSuccess
        r.release()
        val f = file ?: return
        if (send && ok) onVoice(f) else f.delete()
    }

    DisposableEffect(Unit) { onDispose { recorder?.release() } }
    LaunchedEffect(recorder) {
        while (recorder != null) {
            delay(1000)
            seconds++
            if (seconds >= 120) finish(true)
        }
    }

    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        if (it) record()
    }
    val gallery = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(10)) {
        if (it.isNotEmpty()) onPhotos(it)
    }
    val camera = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { taken ->
        if (cameraUri.isNotEmpty()) {
            val uri = Uri.parse(cameraUri)
            if (taken) onPhotos(listOf(uri)) else context.contentResolver.delete(uri, null, null)
            cameraUri = ""
        }
    }

    if (secret) Text(
        "❄️ Secret message: your friend rubs the ice to read it",
        Modifier.padding(horizontal = 18.dp), fontSize = 12.sp, color = Accent
    )

    if (recorder != null) {
        Row(
            Modifier.fillMaxWidth().padding(10.dp).glass(RoundedCornerShape(28.dp)).padding(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            TextButton(onClick = { finish(false) }) { Text("✕", fontSize = 20.sp) }
            Text("🔴 Recording  %d:%02d".format(seconds / 60, seconds % 60), Modifier.weight(1f))
            Button(onClick = { finish(true) }) { Text("Send") }
        }
        return
    }

    Row(Modifier.fillMaxWidth().padding(10.dp, 8.dp), verticalAlignment = Alignment.Bottom) {
        Row(
            Modifier.weight(1f).glass(RoundedCornerShape(28.dp)).padding(6.dp),
            verticalAlignment = Alignment.Bottom
        ) {
            Box {
                Box(
                    Modifier.size(40.dp).bounce { menu = true }
                        .background(Brush.linearGradient(listOf(Accent, AccentLight)), CircleShape),
                    contentAlignment = Alignment.Center
                ) { Text("+", color = Color.White, fontSize = 26.sp) }
                DropdownMenu(menu, { menu = false }) {
                    DropdownMenuItem(text = { Text("🖼️  Photos (up to 10)") }, onClick = {
                        menu = false
                        gallery.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                    })
                    if (Build.VERSION.SDK_INT >= 29) DropdownMenuItem(text = { Text("📷  Camera") }, onClick = {
                        menu = false
                        val uri = context.contentResolver.insert(
                            MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
                            ContentValues().apply {
                                put(MediaStore.Images.Media.DISPLAY_NAME, "OP_${System.currentTimeMillis()}.jpg")
                                put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
                            })
                        if (uri != null) {
                            cameraUri = uri.toString()
                            camera.launch(uri)
                        }
                    })
                    if (!editing) DropdownMenuItem(
                        text = { Text(if (secret) "❄️  Secret message: on" else "❄️  Secret message") },
                        onClick = { menu = false; onSecret() })
                }
            }
            BasicTextField(
                value = draft, onValueChange = onDraft,
                modifier = Modifier.weight(1f).padding(10.dp, 9.dp),
                textStyle = TextStyle(color = MaterialTheme.colorScheme.onSurface, fontSize = 17.sp),
                cursorBrush = SolidColor(Accent), maxLines = 5,
                decorationBox = { field ->
                    if (draft.isEmpty()) Text("Message…", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    field()
                }
            )
            if (draft.isBlank() && !editing) Box(
                Modifier.size(40.dp).bounce {
                    if (context.checkSelfPermission(Manifest.permission.RECORD_AUDIO) ==
                        PackageManager.PERMISSION_GRANTED
                    ) record() else permission.launch(Manifest.permission.RECORD_AUDIO)
                }.background(MaterialTheme.colorScheme.onSurface.copy(alpha = .1f), CircleShape),
                contentAlignment = Alignment.Center
            ) { Mic(MaterialTheme.colorScheme.onSurface) }
        }
        Box(Modifier.padding(start = 8.dp).size(52.dp), contentAlignment = Alignment.Center) {
            if (draft.isNotBlank() || editing) Box(
                Modifier.fillMaxSize().bounce(onSend)
                    .background(Brush.linearGradient(listOf(Accent, Pink)), CircleShape),
                contentAlignment = Alignment.Center
            ) { Text(if (editing) "✓" else "➤", color = Color.White, fontSize = 22.sp) }
            else Box(
                Modifier.fillMaxSize().glass(CircleShape).bounce {
                    onQuick(Quick.emoji)
                    scope.launch {
                        pop.snapTo(1.45f)
                        pop.animateTo(1f, spring(dampingRatio = .35f, stiffness = 350f))
                    }
                },
                contentAlignment = Alignment.Center
            ) { Text(Quick.emoji, Modifier.scale(pop.value), fontSize = 30.sp) }
        }
    }
}
