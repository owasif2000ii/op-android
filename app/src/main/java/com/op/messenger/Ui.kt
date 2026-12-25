package com.op.messenger

import android.content.Context
import android.content.SharedPreferences
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.ContentScale
import java.io.File
import java.util.Calendar

object Ui {
    private lateinit var prefs: SharedPreferences
    private lateinit var file: File

    var theme by mutableStateOf("system")
        private set
    var wall by mutableStateOf("Auto")
        private set
    var photoVersion by mutableIntStateOf(0)
        private set
    var language by mutableStateOf("bn")
        private set
    var notify by mutableStateOf(true)
        private set
    var sound by mutableStateOf(true)
        private set
    var snow by mutableStateOf(true)
        private set
    var speed by mutableFloatStateOf(1f)
        private set
    var seasonFx by mutableStateOf(true)
        private set
    var wordFx by mutableStateOf(true)
        private set
    var season by mutableStateOf("auto")

    val walls = listOf("Auto", "Default", "Cream", "Sunset", "Ocean", "Forest", "Lavender", "Photo")

    fun load(context: Context) {
        prefs = context.getSharedPreferences("ui", Context.MODE_PRIVATE)
        file = File(context.filesDir, "wall.jpg")
        theme = prefs.getString("theme", "system")!!
        wall = prefs.getString("wall", "Auto")!!
        language = prefs.getString("language", "bn")!!
        notify = prefs.getBoolean("notify", true)
        sound = prefs.getBoolean("sound", true)
        snow = prefs.getBoolean("snow", true)
        speed = prefs.getFloat("speed", 1f)
        seasonFx = prefs.getBoolean("seasonFx", true)
        wordFx = prefs.getBoolean("wordFx", true)
    }

    fun saveTheme(v: String) { theme = v; prefs.edit().putString("theme", v).apply() }
    fun saveWall(v: String) { wall = v; prefs.edit().putString("wall", v).apply() }
    fun saveLanguage(v: String) { language = v; prefs.edit().putString("language", v).apply() }
    fun saveNotify(v: Boolean) { notify = v; prefs.edit().putBoolean("notify", v).apply() }
    fun saveSound(v: Boolean) { sound = v; prefs.edit().putBoolean("sound", v).apply() }
    fun saveSnow(v: Boolean) { snow = v; prefs.edit().putBoolean("snow", v).apply() }
    fun saveSpeed(v: Float) { speed = v; prefs.edit().putFloat("speed", v).apply() }
    fun saveSeasonFx(v: Boolean) { seasonFx = v; prefs.edit().putBoolean("seasonFx", v).apply() }
    fun saveWordFx(v: Boolean) { wordFx = v; prefs.edit().putBoolean("wordFx", v).apply() }

    fun activeSeason(): String {
        if (season != "auto") return season
        return when (Calendar.getInstance().get(Calendar.MONTH) + 1) {
            12, 1, 2 -> "winter"
            3, 4 -> "spring"
            in 6..9 -> "rain"
            else -> "none"
        }
    }

    fun savePhoto(context: Context, uri: Uri) {
        runCatching {
            context.contentResolver.openInputStream(uri)!!.use { input ->
                file.outputStream().use { input.copyTo(it) }
            }
            photoVersion++
            saveWall("Photo")
        }
    }

    fun photo() = runCatching {
        val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.path, o)
        var sample = 1
        while (maxOf(o.outWidth, o.outHeight) / sample > 2000) sample *= 2
        BitmapFactory.decodeFile(file.path, BitmapFactory.Options().apply { inSampleSize = sample })
            ?.asImageBitmap()
    }.getOrNull()
}

private fun autoColors(dark: Boolean): List<Color> {
    val hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
    val time = when (hour) {
        in 5..10 -> if (dark) Color(0xFF3A2A22) else Color(0xFFFFE6C7)
        in 11..16 -> if (dark) Color(0xFF1D2B35) else Color(0xFFDCEFFF)
        in 17..18 -> if (dark) Color(0xFF3A2130) else Color(0xFFFFD6C4)
        else -> if (dark) Color(0xFF14172B) else Color(0xFFDCDDF5)
    }
    val season = when (Ui.activeSeason()) {
        "winter" -> if (dark) Color(0xFF1C2630) else Color(0xFFF2F8FD)
        "rain" -> if (dark) Color(0xFF18272A) else Color(0xFFDDECEC)
        "spring" -> if (dark) Color(0xFF2C2028) else Color(0xFFFFEAF1)
        "eid" -> if (dark) Color(0xFF15291F) else Color(0xFFE3F5E6)
        else -> if (dark) Color(0xFF1F1E1C) else Color(0xFFFBF7F0)
    }
    return listOf(time, season)
}

@Composable
fun Wallpaper(modifier: Modifier, content: @Composable BoxScope.() -> Unit) {
    val bg = MaterialTheme.colorScheme.background
    val dark = bg.luminance() < 0.5f
    val colors = when (Ui.wall) {
        "Auto" -> autoColors(dark)
        "Cream" -> if (dark) listOf(Color(0xFF2B2722), Color(0xFF1F1E1C)) else listOf(Color(0xFFFFF8E8), Color(0xFFF3E3C8))
        "Sunset" -> if (dark) listOf(Color(0xFF3B1F2B), Color(0xFF2A1F1A)) else listOf(Color(0xFFFFD9C2), Color(0xFFFFEFD6))
        "Ocean" -> if (dark) listOf(Color(0xFF10283A), Color(0xFF15202B)) else listOf(Color(0xFFD3ECFF), Color(0xFFEAF8F6))
        "Forest" -> if (dark) listOf(Color(0xFF16291D), Color(0xFF1B2019)) else listOf(Color(0xFFDDF0D8), Color(0xFFF4F6E4))
        "Lavender" -> if (dark) listOf(Color(0xFF28203B), Color(0xFF1E1B26)) else listOf(Color(0xFFE9DEFF), Color(0xFFFBEFF7))
        else -> listOf(bg, bg)
    }
    Box(modifier.background(Brush.verticalGradient(colors))) {
        if (Ui.wall == "Photo") {
            val image = remember(Ui.photoVersion) { Ui.photo() }
            if (image != null) Image(image, null, Modifier.matchParentSize(), contentScale = ContentScale.Crop)
        }
        content()
    }
}
