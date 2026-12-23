package com.op.messenger

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.google.android.gms.tasks.Task
import com.google.mlkit.common.model.DownloadConditions
import com.google.mlkit.nl.languageid.LanguageIdentification
import com.google.mlkit.nl.translate.TranslateLanguage
import com.google.mlkit.nl.translate.Translation
import com.google.mlkit.nl.translate.TranslatorOptions
import kotlinx.coroutines.suspendCancellableCoroutine
import java.util.Locale
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

data class Translated(val text: String, val showing: Boolean = true)

private suspend fun <T> Task<T>.await(): T = suspendCancellableCoroutine { c ->
    addOnSuccessListener { c.resume(it) }
    addOnFailureListener { c.resumeWithException(it) }
    addOnCanceledListener { c.cancel() }
}

fun languageName(code: String): String = Locale(code).getDisplayLanguage(Locale.ENGLISH)

suspend fun translate(text: String, target: String): String {
    val identifier = LanguageIdentification.getClient()
    val code = try { identifier.identifyLanguage(text).await() } finally { identifier.close() }
    if (code.endsWith("-Latn")) throw Exception("Romanized text (like Banglish) is not supported")
    val source = TranslateLanguage.fromLanguageTag(code) ?: TranslateLanguage.ENGLISH
    if (source == target) return text
    val translator = Translation.getClient(
        TranslatorOptions.Builder().setSourceLanguage(source).setTargetLanguage(target).build()
    )
    return try {
        translator.downloadModelIfNeeded(DownloadConditions.Builder().build()).await()
        translator.translate(text).await()
    } finally {
        translator.close()
    }
}

@Composable
fun LanguageDialog(close: () -> Unit, pick: (String) -> Unit) {
    var query by remember { mutableStateOf("") }
    val all = remember {
        TranslateLanguage.getAllLanguages().map { it to languageName(it) }.sortedBy { it.second }
    }
    AlertDialog(
        onDismissRequest = close,
        confirmButton = { TextButton(onClick = close) { Text("Cancel") } },
        title = { Text("Translate to") },
        text = {
            Column {
                OutlinedTextField(query, { query = it }, placeholder = { Text("Search language") }, singleLine = true)
                LazyColumn(Modifier.height(320.dp)) {
                    items(
                        all.filter { it.second.contains(query, true) }
                            .sortedByDescending { it.first == Ui.language }
                    ) { (code, name) ->
                        Text(name, Modifier.fillMaxWidth().clickable {
                            Ui.saveLanguage(code)
                            pick(code)
                        }.padding(12.dp))
                    }
                }
            }
        }
    )
}
