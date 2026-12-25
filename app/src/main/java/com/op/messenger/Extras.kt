package com.op.messenger

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Composable
fun ExtrasScreen(back: () -> Unit) {
    val context = LocalContext.current
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp)) {
        TextButton(onClick = back) { Text("← Back") }
        Head("Notifications")
        Toggle("Message notifications", Ui.notify, Ui::saveNotify)
        Toggle("Notification sound", Ui.sound, Ui::saveSound)
        OutlinedButton(onClick = { chime(context) }) { Text("Test sound") }

        Head("Decorations")
        Toggle("❄️ Snowfall", Ui.snow, Ui::saveSnow)
        Text("Snow speed")
        Slider(Ui.speed, Ui::saveSpeed, valueRange = 0.3f..3f, enabled = Ui.snow)
        Toggle("🌸 Season effects", Ui.seasonFx, Ui::saveSeasonFx)
        Toggle("🎉 Word effects", Ui.wordFx, Ui::saveWordFx)
        Text(
            "For time and season backgrounds choose the Auto wallpaper in Settings. Animations use a little more battery.",
            fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun Head(text: String) {
    Text(
        text, Modifier.padding(vertical = 12.dp), fontSize = 24.sp,
        fontFamily = FontFamily.Serif, fontWeight = FontWeight.Bold
    )
}

@Composable
private fun Toggle(text: String, on: Boolean, change: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(text, Modifier.weight(1f), fontSize = 17.sp)
        Switch(on, change)
    }
}
