package com.henry.claudepulse

import android.util.Log
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import okhttp3.Call

private const val TAG = "ClaudePulse"
private const val InitialBackoffMs = 2_000L
private const val MaxBackoffMs = 15_000L

/** Exponential backoff base with bounded 50–100% jitter so reconnects never synchronise. */
fun backoffWithJitter(baseMs: Long, randomFraction: Double): Long {
    val capped = baseMs.coerceIn(500L, MaxBackoffMs)
    val jitter = 0.5 + 0.5 * randomFraction.coerceIn(0.0, 1.0)
    return (capped * jitter).toLong().coerceAtLeast(500L)
}

private fun connectionError(e: Exception): String {
    val raw = e.message?.trim()?.lineSequence()?.firstOrNull { it.isNotBlank() }?.trim().orEmpty()
    val msg = raw.ifEmpty { "connection failed" }
    return if (msg.length > 120) msg.take(117).trimEnd() + "…" else msg
}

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
            var backoff = InitialBackoffMs
            var firstAttempt = true
            while (isActive) {
                _connection.value = if (firstAttempt) "connecting" else "reconnecting"
                firstAttempt = false
                try {
                    val c = api.openStream()
                    call = c
                    c.execute().use { res ->
                        if (!res.isSuccessful) {
                            val body = res.body?.string().orEmpty()
                            throw ApiException(res.code, parseApiError(res.code, body))
                        }
                        _connection.value = "live"
                        backoff = InitialBackoffMs
                        val reader = SseReader()
                        val src = res.body?.source() ?: return@use
                        while (isActive && !src.exhausted()) {
                            val line = src.readUtf8Line() ?: break
                            val ev = reader.feed(line)
                            if (ev != null && ev.event == "state") {
                                try {
                                    _snapshot.value = AppJson.decodeFromString(Snapshot.serializer(), ev.data)
                                } catch (e: Exception) {
                                    // Never log the payload: it contains session titles/prompts.
                                    Log.w(TAG, "Ignoring malformed state snapshot (${e.javaClass.simpleName})")
                                }
                            }
                        }
                    }
                    if (isActive) _connection.value = "reconnecting"
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    if (!isActive) break
                    _connection.value = "offline: ${connectionError(e)}"
                }
                if (isActive) {
                    delay(backoffWithJitter(backoff, Math.random()))
                    backoff = minOf(backoff * 2, MaxBackoffMs)
                }
            }
        }
    }

    /** Apply new URL/token settings without leaving the UI in a disconnected flash. */
    fun restart(scope: CoroutineScope) {
        job?.cancel()
        call?.cancel()
        job = null
        call = null
        _snapshot.value = null
        start(scope)
    }

    fun stop() {
        call?.cancel()
        job?.cancel()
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
