package com.op.messenger

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import androidx.core.content.pm.PackageInfoCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject

private const val BASE = "https://github.com/__REPO__/releases"

private fun connect(url: String) = (URL(url).openConnection() as HttpURLConnection).apply {
    connectTimeout = 10000
    readTimeout = 20000
    useCaches = false
}

private suspend fun latestCode(): Long = withContext(Dispatchers.IO) {
    val c = connect("$BASE/latest/download/version.json")
    JSONObject(c.inputStream.bufferedReader().use { it.readText() }).getLong("code")
}

private suspend fun download(context: Context, code: Long, onProgress: (Float) -> Unit): File =
    withContext(Dispatchers.IO) {
        val dir = File(context.cacheDir, "updates").apply { mkdirs() }
        val apk = File(dir, "update-$code.apk")
        if (apk.exists()) return@withContext apk
        dir.listFiles()?.forEach { it.delete() }
        val part = File(dir, "update.part")
        val c = connect("$BASE/download/v$code/OnePeice.apk")
        check(c.responseCode == 200)
        val total = c.contentLengthLong
        var done = 0L
        c.inputStream.use { input ->
            part.outputStream().use { output ->
                val buffer = ByteArray(64 * 1024)
                while (true) {
                    val n = input.read(buffer)
                    if (n < 0) break
                    output.write(buffer, 0, n)
                    done += n
                    if (total > 0) onProgress(done.toFloat() / total)
                }
            }
        }
        check(total <= 0 || done == total)
        check(part.renameTo(apk))
        apk
    }

private fun install(context: Context, apk: File) {
    if (Build.VERSION.SDK_INT >= 26 && !context.packageManager.canRequestPackageInstalls()) {
        context.startActivity(
            Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${context.packageName}"))
        )
        return
    }
    val uri = FileProvider.getUriForFile(context, "${context.packageName}.update", apk)
    context.startActivity(
        Intent(Intent.ACTION_VIEW)
            .setDataAndType(uri, "application/vnd.android.package-archive")
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
    )
}

@Composable
fun UpdateGate() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var newCode by remember { mutableStateOf<Long?>(null) }
    var progress by remember { mutableFloatStateOf(0f) }
    var busy by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    var file by remember { mutableStateOf<File?>(null) }

    DisposableEffect(Unit) {
        val activity = context as ComponentActivity
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_START) scope.launch {
                runCatching {
                    val latest = latestCode()
                    val info = context.packageManager.getPackageInfo(context.packageName, 0)
                    newCode = latest.takeIf { it > PackageInfoCompat.getLongVersionCode(info) }
                }
            }
        }
        activity.lifecycle.addObserver(observer)
        onDispose { activity.lifecycle.removeObserver(observer) }
    }

    val code = newCode ?: return
    BackHandler {}

    var shown by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { shown = true }
    val float by rememberInfiniteTransition(label = "float").animateFloat(
        -10f, 10f,
        infiniteRepeatable(tween(1600, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "y"
    )
    val smooth by animateFloatAsState(progress, tween(250), label = "progress")

    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Box(
            Modifier.fillMaxSize()
                .background(Brush.verticalGradient(listOf(Accent.copy(alpha = 0.35f), MaterialTheme.colorScheme.background)))
                .safeDrawingPadding().padding(28.dp),
            contentAlignment = Alignment.Center
        ) {
            AnimatedVisibility(shown, enter = fadeIn(tween(600)) + slideInVertically(tween(600)) { it / 6 }) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("🚀", fontSize = 80.sp, modifier = Modifier.graphicsLayer { translationY = float * density })
                    Spacer(Modifier.height(28.dp))
                    Text("New Update Available", fontSize = 26.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
                    Spacer(Modifier.height(10.dp))
                    Text(
                        "Update to continue & enjoy new features ✨",
                        textAlign = TextAlign.Center,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(36.dp))
                    if (busy) {
                        LinearProgressIndicator(progress = { smooth }, modifier = Modifier.fillMaxWidth().height(8.dp), color = Accent)
                        Spacer(Modifier.height(10.dp))
                        Text("Downloading… ${(smooth * 100).toInt()}%")
                    } else {
                        Button(
                            onClick = {
                                scope.launch {
                                    busy = true
                                    failed = false
                                    runCatching {
                                        val apk = download(context, code) { progress = it }
                                        file = apk
                                        install(context, apk)
                                    }.onFailure { failed = true }
                                    busy = false
                                }
                            },
                            modifier = Modifier.fillMaxWidth().height(56.dp),
                            shape = RoundedCornerShape(28.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = Accent)
                        ) {
                            Text(if (file == null) "Update" else "Install", fontSize = 18.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                    if (failed) Text(
                        "Download failed. Check internet & try again.",
                        Modifier.padding(top = 12.dp), color = MaterialTheme.colorScheme.error,
                        textAlign = TextAlign.Center
                    )
                }
            }
        }
    }
}
