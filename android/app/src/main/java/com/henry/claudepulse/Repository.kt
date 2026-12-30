package com.henry.claudepulse

import android.util.Log
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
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

class Repository(initialApi: Api) {
    private val lock = Any()
    @Volatile
    private var api: Api = initialApi
    private var generation = 0
    private var job: Job? = null
    private var call: Call? = null

    private val _snapshot = MutableStateFlow<Snapshot?>(null)
    val snapshot: StateFlow<Snapshot?> = _snapshot

    private val _connection = MutableStateFlow("connecting")
    val connection: StateFlow<String> = _connection

    private fun isCurrent(gen: Int): Boolean = synchronized(lock) { gen == generation }

    private fun setConnection(gen: Int, value: String) {
        synchronized(lock) {
            if (gen == generation) _connection.value = value
        }
    }

    fun start(scope: CoroutineScope) {
        synchronized(lock) {
            if (job?.isActive == true) return
            val gen = ++generation
            job = scope.launch(Dispatchers.IO) { run(gen) }
        }
    }

    /**
     * Point the connection at a new server/token and reconnect.
     * Intentionally keeps the last snapshot so the UI stays populated until the new stream delivers.
     */
    fun restart(newApi: Api, scope: CoroutineScope) {
        var oldCall: Call? = null
        var oldJob: Job? = null
        synchronized(lock) {
            oldCall = call
            oldJob = job
            call = null
            job = null
            api = newApi
            val gen = ++generation
            _connection.value = "connecting"
            job = scope.launch(Dispatchers.IO) { run(gen) }
        }
        oldCall?.cancel()
        oldJob?.cancel()
    }

    fun stop() {
        var oldCall: Call? = null
        var oldJob: Job? = null
        synchronized(lock) {
            generation++
            oldCall = call
            oldJob = job
            call = null
            job = null
            _connection.value = "disconnected"
        }
        oldCall?.cancel()
        oldJob?.cancel()
    }

    fun reset() {
        synchronized(lock) {
            _snapshot.value = null
            _connection.value = "no token"
        }
    }

    private suspend fun run(gen: Int) {
        var backoff = InitialBackoffMs
        var firstAttempt = true
        while (currentCoroutineContext().isActive) {
            if (!isCurrent(gen)) return
            setConnection(gen, if (firstAttempt) "connecting" else "reconnecting")
            firstAttempt = false
            var activeCall: Call? = null
            try {
                val localApi = synchronized(lock) {
                    if (gen != generation) return
                    api
                }
                val c = localApi.openStream()
                activeCall = c
                synchronized(lock) {
                    if (gen != generation) {
                        c.cancel()
                        return
                    }
                    call = c
                }
                c.execute().use { res ->
                    if (!isCurrent(gen)) return
                    if (!res.isSuccessful) {
                        val body = res.body?.string().orEmpty()
                        throw ApiException(res.code, parseApiError(res.code, body))
                    }
                    setConnection(gen, "live")
                    backoff = InitialBackoffMs
                    val reader = SseReader()
                    val src = res.body?.source() ?: return@use
                    while (currentCoroutineContext().isActive && isCurrent(gen) && !src.exhausted()) {
                        val line = src.readUtf8Line() ?: break
                        val ev = reader.feed(line)
                        if (ev != null && ev.event == "state" && isCurrent(gen)) {
                            try {
                                val decoded = AppJson.decodeFromString(Snapshot.serializer(), ev.data)
                                synchronized(lock) {
                                    if (gen == generation) _snapshot.value = decoded
                                }
                            } catch (e: Exception) {
                                // Never log the payload: it contains session titles/prompts.
                                Log.w(TAG, "Ignoring malformed state snapshot (${e.javaClass.simpleName})")
                            }
                        }
                    }
                }
                setConnection(gen, "reconnecting")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (!isCurrent(gen) || !currentCoroutineContext().isActive) return
                setConnection(gen, "offline: ${connectionError(e)}")
            } finally {
                synchronized(lock) {
                    if (call === activeCall) call = null
                }
            }
            if (!isCurrent(gen) || !currentCoroutineContext().isActive) return
            delay(backoffWithJitter(backoff, Math.random()))
            backoff = minOf(backoff * 2, MaxBackoffMs)
        }
    }

    suspend fun decision(sessionId: String, actionId: String, decision: String?, answers: Map<String, String>?) =
        api.decision(sessionId, actionId, decision, answers)

    suspend fun prompt(sessionId: String, text: String): Boolean = api.prompt(sessionId, text)

    suspend fun deleteQueued(sessionId: String, qid: String) = api.deleteQueued(sessionId, qid)

    suspend fun session(id: String): Session = api.session(id)

    suspend fun archive(): List<ArchiveEntry> = api.archive()
}
