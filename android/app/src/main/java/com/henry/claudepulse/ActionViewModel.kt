package com.henry.claudepulse

import androidx.lifecycle.ViewModel
import com.henry.claudepulse.ui.shortMessage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class RepoConfigResult { UNCHANGED, CREATED, RESTARTED, REMOVED }

data class PromptOutcome(val text: String, val queued: Boolean, val error: String?)

fun decisionKey(sessionId: String, actionId: String): String = "$sessionId:$actionId"

fun Throwable.isUnauthorized(): Boolean = this is ApiException && code == 401

fun apiErrorText(e: Throwable, fallback: String, codeMessages: Map<Int, String> = emptyMap()): String = when {
    e.isUnauthorized() -> codeMessages[401] ?: "Token was rejected. Check Settings."
    e is ApiException && e.code in codeMessages -> codeMessages.getValue(e.code)
    else -> e.shortMessage(fallback)
}

fun loadErrorText(e: Throwable): String =
    apiErrorText(e, "Couldn't load session.", mapOf(404 to "Session not found."))

fun decisionErrorText(e: Throwable): String = apiErrorText(
    e,
    "Couldn't send your answer.",
    mapOf(
        404 to "This request expired or was already answered.",
        400 to "The server rejected that answer.",
    ),
)

fun promptErrorText(e: Throwable): String = apiErrorText(
    e,
    "Couldn't send prompt.",
    mapOf(
        404 to "Session no longer exists.",
        409 to "Session folder is unknown, so the prompt can't start.",
        413 to "Prompt is too large.",
        429 to "Prompt queue is full (50). Wait for one to send or remove one.",
    ),
)

fun queueErrorText(e: Throwable): String = apiErrorText(
    e,
    "Couldn't remove queued prompt.",
    mapOf(404 to "That queued prompt was already sent or removed."),
)

/**
 * Activity-scoped (survives rotation) owner for the SSE repository, in-flight approve/deny/submit
 * and prompt sends, plus the archive scroll/list cache.
 */
class ActionViewModel : ViewModel() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    val repository = Repository(Api({ "" }, { "" }))
    private var repoConfig: Pair<String, String>? = null

    private val _decisionInFlight = MutableStateFlow<Map<String, String>>(emptyMap())
    val decisionInFlight: StateFlow<Map<String, String>> = _decisionInFlight.asStateFlow()

    private val _decisionErrors = MutableStateFlow<Map<String, String>>(emptyMap())
    val decisionErrors: StateFlow<Map<String, String>> = _decisionErrors.asStateFlow()

    private val _resolvedActions = MutableStateFlow<Set<String>>(emptySet())
    val resolvedActions: StateFlow<Set<String>> = _resolvedActions.asStateFlow()

    private val _promptInFlight = MutableStateFlow<Set<String>>(emptySet())
    val promptInFlight: StateFlow<Set<String>> = _promptInFlight.asStateFlow()

    private val _promptOutcomes = MutableStateFlow<Map<String, PromptOutcome>>(emptyMap())
    val promptOutcomes: StateFlow<Map<String, PromptOutcome>> = _promptOutcomes.asStateFlow()

    private val _revisions = MutableStateFlow<Map<String, Int>>(emptyMap())
    val revisions: StateFlow<Map<String, Int>> = _revisions.asStateFlow()

    // Archive rows survive opening a session and returning to Archive.
    var archiveItems: List<ArchiveEntry>? = null
    var archiveError: String? = null

    fun configure(config: Pair<String, String>): RepoConfigResult {
        val previous = repoConfig
        if (config == previous) return RepoConfigResult.UNCHANGED
        repoConfig = config
        archiveItems = null
        archiveError = null
        if (config.second.isBlank()) {
            repository.stop()
            repository.reset()
            return if (previous != null && previous.second.isNotBlank()) RepoConfigResult.REMOVED else RepoConfigResult.UNCHANGED
        }
        val api = Api({ config.first }, { config.second })
        val wasRunning = previous != null && previous.second.isNotBlank()
        repository.restart(api, scope)
        return if (wasRunning) RepoConfigResult.RESTARTED else RepoConfigResult.CREATED
    }

    fun decide(
        repo: Repository,
        sessionId: String,
        actionId: String,
        choice: String,
        decision: String?,
        answers: Map<String, String>?,
    ) {
        val key = decisionKey(sessionId, actionId)
        if (key in _decisionInFlight.value) return
        _decisionInFlight.update { it + (key to choice) }
        _decisionErrors.update { it - key }
        scope.launch {
            try {
                repo.decision(sessionId, actionId, decision, answers)
                _resolvedActions.update { it + key }
                bumpRevision(sessionId)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                _decisionErrors.update { it + (key to decisionErrorText(e)) }
                bumpRevision(sessionId)
            } finally {
                _decisionInFlight.update { it - key }
            }
        }
    }

    fun sendPrompt(repo: Repository, sessionId: String, text: String) {
        if (sessionId in _promptInFlight.value) return
        _promptInFlight.update { it + sessionId }
        _promptOutcomes.update { it - sessionId }
        scope.launch {
            try {
                val queued = repo.prompt(sessionId, text)
                _promptOutcomes.update { it + (sessionId to PromptOutcome(text, queued, null)) }
                bumpRevision(sessionId)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                _promptOutcomes.update { it + (sessionId to PromptOutcome(text, false, promptErrorText(e))) }
            } finally {
                _promptInFlight.update { it - sessionId }
            }
        }
    }

    fun consumePromptOutcome(sessionId: String) {
        _promptOutcomes.update { it - sessionId }
    }

    private fun bumpRevision(sessionId: String) {
        _revisions.update { it + (sessionId to ((it[sessionId] ?: 0) + 1)) }
    }

    override fun onCleared() {
        repository.stop()
        scope.cancel()
        super.onCleared()
    }
}
