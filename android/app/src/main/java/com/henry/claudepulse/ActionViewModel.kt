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

fun loadErrorText(e: Throwable): String = when {
    e is ApiException && e.code == 401 -> "Token was rejected. Check Settings."
    e is ApiException && e.code == 404 -> "Session not found."
    else -> e.shortMessage("Couldn't load session.")
}

fun decisionErrorText(e: Throwable): String = when {
    e is ApiException && e.code == 401 -> "Token was rejected. Check Settings."
    e is ApiException && e.code == 404 -> "This request expired or was already answered."
    e is ApiException && e.code == 400 -> "The server rejected that answer."
    else -> e.shortMessage("Couldn't send your answer.")
}

fun promptErrorText(e: Throwable): String = when {
    e is ApiException && e.code == 401 -> "Token was rejected. Check Settings."
    e is ApiException && e.code == 404 -> "Session no longer exists."
    e is ApiException && e.code == 409 -> "Session folder is unknown, so the prompt can't start."
    e is ApiException && e.code == 413 -> "Prompt is too large."
    else -> e.shortMessage("Couldn't send prompt.")
}

fun queueErrorText(e: Throwable): String = when {
    e is ApiException && e.code == 404 -> "That queued prompt was already sent or removed."
    e is ApiException && e.code == 401 -> "Token was rejected."
    else -> e.shortMessage("Couldn't remove queued prompt.")
}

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

    // Archive rows/scroll survive opening a session and returning to Archive.
    var archiveItems: List<ArchiveEntry>? = null
    var archiveError: String? = null
    var archiveScrollIndex: Int = 0
    var archiveScrollOffset: Int = 0

    fun configure(config: Pair<String, String>): RepoConfigResult {
        val previous = repoConfig
        if (config == previous) return RepoConfigResult.UNCHANGED
        repoConfig = config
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
