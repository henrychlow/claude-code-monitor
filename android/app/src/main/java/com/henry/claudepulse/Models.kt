package com.henry.claudepulse

import androidx.compose.runtime.Immutable
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement

@Immutable
@Serializable
data class Snapshot(val sessions: List<Session> = emptyList())

@Immutable
@Serializable
data class Session(
    val id: String = "",
    val title: String = "",
    val cwd: String = "",
    val project: String = "",
    val status: String = "idle",
    val waitingFor: String? = null,
    val activity: List<Activity> = emptyList(),
    val usage: Usage = Usage(),
    val context: ContextInfo = ContextInfo(),
    val startedAt: String? = null,
    val turnStartedAt: String? = null,
    val lastActivity: String? = null,
    val pending: List<Pending> = emptyList(),
    val queue: List<QueuedPrompt> = emptyList(),
)

@Immutable
@Serializable
data class Activity(
    val at: String = "",
    val kind: String = "text",
    val text: String = "",
    val tool: String? = null,
    val error: Boolean = false,
)

@Immutable
@Serializable
data class Usage(val input: Long = 0, val output: Long = 0, val cacheRead: Long = 0, val cacheWrite: Long = 0)

@Immutable
@Serializable
data class ContextInfo(val tokens: Long = 0, val window: Long? = null)

@Immutable
@Serializable
data class Pending(
    val id: String = "",
    val kind: String = "",
    val toolName: String? = null,
    val toolInput: JsonElement? = null,
    val questions: List<Question> = emptyList(),
    val expiresAt: String = "",
)

@Immutable
@Serializable
data class Question(
    val question: String = "",
    val header: String = "",
    val options: List<Option> = emptyList(),
    val multiSelect: Boolean = false,
)

@Immutable
@Serializable
data class Option(val label: String = "", val description: String = "")

@Immutable
@Serializable
data class QueuedPrompt(val id: String = "", val text: String = "")

@Immutable
@Serializable
data class ArchiveEntry(
    val id: String = "",
    val title: String = "",
    val cwd: String = "",
    val project: String = "",
    val lastActivity: String? = null,
)

@Immutable
@Serializable
data class ArchiveResponse(val sessions: List<ArchiveEntry> = emptyList())

val AppJson = Json {
    ignoreUnknownKeys = true
    encodeDefaults = true
    explicitNulls = false
}

fun sessionTitle(title: String, project: String, fallback: String = "Session"): String =
    title.ifBlank { project.ifBlank { fallback } }

fun visiblePending(pending: List<Pending>): List<Pending> = pending.filter { p ->
    when (p.kind) {
        "permission" -> true
        "question" -> p.questions.isNotEmpty()
        else -> false
    }
}

private fun timestampMs(ts: String?): Long =
    ts?.let { runCatching { java.time.Instant.parse(it).toEpochMilli() }.getOrNull() } ?: 0L

/**
 * Reconcile fetched session detail with the live snapshot:
 * status/pending/queue/usage/context/startedAt/turnStartedAt follow live (live is the source of truth),
 * activity prefers the fuller detail unless live has newer activity, and timestamps never regress.
 */
fun mergeSession(detail: Session?, live: Session?, sessionId: String): Session? {
    val l = live?.takeIf { it.id == sessionId }
    if (detail == null) return l
    if (l == null) return detail
    val liveNewer = timestampMs(l.lastActivity) > timestampMs(detail.lastActivity)
    return detail.copy(
        title = l.title.ifBlank { detail.title },
        cwd = l.cwd.ifBlank { detail.cwd },
        project = l.project.ifBlank { detail.project },
        status = l.status,
        waitingFor = l.waitingFor,
        pending = l.pending,
        queue = l.queue,
        activity = if (liveNewer && l.activity.isNotEmpty()) l.activity else detail.activity,
        usage = l.usage,
        context = l.context,
        startedAt = l.startedAt ?: detail.startedAt,
        turnStartedAt = l.turnStartedAt,
        lastActivity = if (timestampMs(l.lastActivity) >= timestampMs(detail.lastActivity)) {
            l.lastActivity ?: detail.lastActivity
        } else {
            detail.lastActivity
        },
    )
}
