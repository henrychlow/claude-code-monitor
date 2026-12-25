package com.henry.claudeoffice

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import okhttp3.Call

class Repository(private val api: Api) {
    private val _snapshot = MutableStateFlow<Snapshot?>(null)
    val snapshot: StateFlow<Snapshot?> = _snapshot

    private val _connection = MutableStateFlow("connecting")
    val connection: StateFlow<String> = _connection

    private var job: Job? = null
    private var call: Call? = null

    fun start(scope: CoroutineScope) {
        if (job?.isActive == true) return
        job = scope.launch(Dispatchers.IO) {
            var backoff = 2000L
            while (isActive) {
                try {
                    _connection.value = "connecting"
                    val c = api.openStream()
                    call = c
                    c.execute().use { res ->
                        if (!res.isSuccessful) throw ApiException(res.code, "HTTP ${res.code}")
                        _connection.value = "live"
                        backoff = 2000L
                        val reader = SseReader()
                        val src = res.body?.source() ?: return@use
                        while (isActive && !src.exhausted()) {
                            val line = src.readUtf8Line() ?: break
                            val ev = reader.feed(line)
                            if (ev != null && ev.event == "state") {
                                runCatching { AppJson.decodeFromString(Snapshot.serializer(), ev.data) }
                                    .getOrNull()?.let { _snapshot.value = it }
                            }
                        }
                    }
                    if (isActive) _connection.value = "reconnecting"
                } catch (e: Exception) {
                    if (!isActive) break
                    _connection.value = "offline: ${e.message ?: "connection failed"}"
                }
                if (isActive) {
                    delay(backoff)
                    backoff = minOf(backoff * 2, 15000L)
                }
            }
        }
    }

    fun stop() {
        job?.cancel()
        call?.cancel()
        job = null
        call = null
        _connection.value = "disconnected"
    }

    fun reset() {
        _snapshot.value = null
        _connection.value = "no token"
    }

    suspend fun decision(sessionId: String, actionId: String, decision: String?, answers: Map<String, String>?) =
        api.decision(sessionId, actionId, decision, answers)

    suspend fun prompt(sessionId: String, text: String): Boolean = api.prompt(sessionId, text)

    suspend fun deleteQueued(sessionId: String, qid: String) = api.deleteQueued(sessionId, qid)

    suspend fun session(id: String): Session = api.session(id)

    suspend fun archive(): List<ArchiveEntry> = api.archive()
}
