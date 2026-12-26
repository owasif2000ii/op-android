package com.op.messenger

import androidx.compose.material3.*
import androidx.compose.runtime.Composable

data class Ask(val title: String, val text: String, val action: String, val run: () -> Unit)

/** Cancel on the left, the action on the right. */
@Composable
fun ConfirmDialog(ask: Ask?, close: () -> Unit) {
    if (ask == null) return
    AlertDialog(
        onDismissRequest = close,
        title = { Text(ask.title) },
        text = { Text(ask.text) },
        dismissButton = { OutlinedButton(onClick = close) { Text("Cancel") } },
        confirmButton = { Button(onClick = { close(); ask.run() }) { Text(ask.action) } }
    )
}
