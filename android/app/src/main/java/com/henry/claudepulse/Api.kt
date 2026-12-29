package com.henry.claudepulse

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject
import okhttp3.Call
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

class ApiException(val code: Int, message: String) : Exception(message)

/** Path-safe encoding for session and queue ids (keeps `/`, `?`, `#`, `%` inside one segment). */
fun encodePathSegment(value: String): String =
    URLEncoder.encode(value, "UTF-8").replace("+", "%20")

/** Turn a server error body into a bounded human message instead of dumping raw JSON into the UI. */
fun parseApiError(code: Int, body: String): String {
    val trimmed = body.trim()
    if (trimmed.startsWith("{")) {
        val obj = runCatching { AppJson.parseToJsonElement(trimmed) as? JsonObject }.getOrNull()
        val message = (obj?.get("error") as? JsonPrimitive)?.takeIf { it.isString }?.content?.trim()
        return if (!message.isNullOrEmpty()) message else "HTTP $code"
    }
    return when {
        trimmed.isEmpty() || trimmed.startsWith("<") -> "HTTP $code"
        else -> trimmed.lineSequence().firstOrNull()?.trim()?.take(160)?.takeIf { it.isNotEmpty() } ?: "HTTP $code"
    }
}

fun parseHealthOk(body: String): Boolean {
    val obj = runCatching { AppJson.parseToJsonElement(body) as? JsonObject }.getOrNull()
    val ok = obj?.get("ok") as? JsonPrimitive ?: return false
    return !ok.isString && ok.booleanOrNull == true
}

fun decisionJson(actionId: String, decision: String?, answers: Map<String, String>?): String =
    buildJsonObject {
        put("actionId", actionId)
        if (decision != null) put("decision", decision)
        if (answers != null) {
            putJsonObject("answers") {
                answers.forEach { (k, v) -> put(k, v) }
            }
        }
    }.toString()

class Api(private val baseUrl: () -> String, private val token: () -> String) {
    private val jsonType = "application/json".toMediaType()

    private fun req(path: String): Request.Builder =
        Request.Builder().url(baseUrl().trimEnd('/') + path).header("Authorization", "Bearer ${token()}")

    private fun exec(r: Request): String {
        RestClient.newCall(r).execute().use { res ->
            val body = res.body?.string().orEmpty()
            if (!res.isSuccessful) throw ApiException(res.code, parseApiError(res.code, body))
            return body
        }
    }

    suspend fun health(): Boolean = withContext(Dispatchers.IO) {
        val body = exec(req("/health").build())
        if (!parseHealthOk(body)) throw ApiException(0, "Unexpected response from server")
        true
    }

    suspend fun state(): Snapshot = withContext(Dispatchers.IO) {
        AppJson.decodeFromString(Snapshot.serializer(), exec(req("/api/state").build()))
    }

    suspend fun session(id: String): Session = withContext(Dispatchers.IO) {
        AppJson.decodeFromString(Session.serializer(), exec(req("/api/sessions/${encodePathSegment(id)}").build()))
    }

    suspend fun archive(): List<ArchiveEntry> = withContext(Dispatchers.IO) {
        AppJson.decodeFromString(ArchiveResponse.serializer(), exec(req("/api/archive").build())).sessions
    }

    suspend fun decision(sessionId: String, actionId: String, decision: String?, answers: Map<String, String>?) {
        withContext(Dispatchers.IO) {
            val body = decisionJson(actionId, decision, answers).toRequestBody(jsonType)
            exec(req("/api/sessions/${encodePathSegment(sessionId)}/decision").post(body).build())
        }
    }

    suspend fun prompt(sessionId: String, text: String): Boolean = withContext(Dispatchers.IO) {
        val body = buildJsonObject { put("text", text) }.toString().toRequestBody(jsonType)
        val out = exec(req("/api/sessions/${encodePathSegment(sessionId)}/prompt").post(body).build())
        AppJson.decodeFromString(PromptResponse.serializer(), out).queued
    }

    suspend fun deleteQueued(sessionId: String, qid: String) {
        withContext(Dispatchers.IO) {
            exec(req("/api/sessions/${encodePathSegment(sessionId)}/queue/${encodePathSegment(qid)}").delete().build())
        }
    }

    fun openStream(): Call =
        StreamClient.newCall(req("/api/stream").header("Accept", "text/event-stream").build())

    companion object {
        // Shared pools: one for short REST calls, one for the long-lived SSE stream (server pings every 15s).
        private val RestClient: OkHttpClient by lazy {
            OkHttpClient.Builder()
                .connectTimeout(10, TimeUnit.SECONDS)
                .readTimeout(15, TimeUnit.SECONDS)
                .build()
        }
        private val StreamClient: OkHttpClient by lazy {
            OkHttpClient.Builder()
                .connectTimeout(10, TimeUnit.SECONDS)
                .readTimeout(45, TimeUnit.SECONDS)
                .build()
        }
    }
}
