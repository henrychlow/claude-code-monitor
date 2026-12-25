package com.henry.claudeoffice

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject
import okhttp3.Call
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.util.concurrent.TimeUnit

class ApiException(val code: Int, message: String) : Exception(message)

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
    private val rest = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .build()
    private val streamClient = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(0, TimeUnit.SECONDS)
        .build()
    private val jsonType = "application/json".toMediaType()

    private fun req(path: String): Request.Builder =
        Request.Builder().url(baseUrl().trimEnd('/') + path).header("Authorization", "Bearer ${token()}")

    private fun exec(r: Request): String {
        rest.newCall(r).execute().use { res ->
            val body = res.body?.string().orEmpty()
            if (!res.isSuccessful) throw ApiException(res.code, body.ifBlank { "HTTP ${res.code}" })
            return body
        }
    }

    suspend fun health(): Boolean = withContext(Dispatchers.IO) {
        exec(req("/health").build())
        true
    }

    suspend fun state(): Snapshot = withContext(Dispatchers.IO) {
        AppJson.decodeFromString(Snapshot.serializer(), exec(req("/api/state").build()))
    }

    suspend fun session(id: String): Session = withContext(Dispatchers.IO) {
        AppJson.decodeFromString(Session.serializer(), exec(req("/api/sessions/$id").build()))
    }

    suspend fun archive(): List<ArchiveEntry> = withContext(Dispatchers.IO) {
        AppJson.decodeFromString(ArchiveResponse.serializer(), exec(req("/api/archive").build())).sessions
    }

    suspend fun decision(sessionId: String, actionId: String, decision: String?, answers: Map<String, String>?) {
        withContext(Dispatchers.IO) {
            val body = decisionJson(actionId, decision, answers).toRequestBody(jsonType)
            exec(req("/api/sessions/$sessionId/decision").post(body).build())
        }
    }

    suspend fun prompt(sessionId: String, text: String): Boolean = withContext(Dispatchers.IO) {
        val body = buildJsonObject { put("text", text) }.toString().toRequestBody(jsonType)
        val out = exec(req("/api/sessions/$sessionId/prompt").post(body).build())
        AppJson.decodeFromString(PromptResponse.serializer(), out).queued
    }

    suspend fun deleteQueued(sessionId: String, qid: String) {
        withContext(Dispatchers.IO) {
            exec(req("/api/sessions/$sessionId/queue/$qid").delete().build())
        }
    }

    fun openStream(): Call =
        streamClient.newCall(req("/api/stream").header("Accept", "text/event-stream").build())
}
