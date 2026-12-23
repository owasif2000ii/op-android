package com.op.messenger

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

object Api {
    const val HOST = "op-messenger.owasif102020.workers.dev"
    private const val BASE = "https://$HOST/api/"

    private suspend fun request(path: String, body: JSONObject?, token: String?): String =
        withContext(Dispatchers.IO) {
            val c = URL(BASE + path).openConnection() as HttpURLConnection
            try {
                c.connectTimeout = 15000
                c.readTimeout = 30000
                if (token != null) c.setRequestProperty("Authorization", "Bearer $token")
                if (body != null) {
                    c.requestMethod = "POST"
                    c.doOutput = true
                    c.setRequestProperty("Content-Type", "application/json")
                    c.outputStream.use { it.write(body.toString().toByteArray()) }
                }
                val ok = c.responseCode in 200..299
                val text = (if (ok) c.inputStream else c.errorStream)
                    ?.bufferedReader()?.use { it.readText() }.orEmpty()
                if (!ok) {
                    val error = runCatching { JSONObject(text).optString("error") }.getOrNull()
                    throw Exception(error?.ifEmpty { null } ?: "Request failed")
                }
                text
            } catch (e: IOException) {
                throw Exception("No internet connection")
            } finally {
                c.disconnect()
            }
        }

    suspend fun post(path: String, body: JSONObject, token: String? = null): JSONObject =
        JSONObject(request(path, body, token))

    suspend fun get(path: String, token: String): String = request(path, null, token)
}
