package com.henry.claudeoffice.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.henry.claudeoffice.Activity
import com.henry.claudeoffice.Pending
import com.henry.claudeoffice.QueuedPrompt
import com.henry.claudeoffice.Repository
import com.henry.claudeoffice.Session
import com.henry.claudeoffice.buildAnswers
import com.henry.claudeoffice.canSubmit
import com.henry.claudeoffice.visiblePending
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SessionScreen(sessionId: String, live: Session?, repo: Repository, onBack: () -> Unit) {
    var detail by remember { mutableStateOf<Session?>(null) }
    var loadError by remember { mutableStateOf<String?>(null) }
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    var draft by remember { mutableStateOf("") }
    var feedback by remember { mutableStateOf<Pair<String, Boolean>?>(null) }
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }

    fun toast(msg: String) {
        scope.launch { snackbar.showSnackbar(msg) }
    }

    fun sendPrompt() {
        val t = draft.trim()
        if (t.isEmpty()) return
        draft = ""
        feedback = null
        scope.launch {
            runCatching { repo.prompt(sessionId, t) }
                .onSuccess { queued ->
                    feedback = (if (queued) "Queued for next turn" else "Sent to Claude") to false
                    toast(if (queued) "Queued" else "Sent")
                }
                .onFailure {
                    if (draft.isBlank()) draft = t
                    feedback = (it.message ?: "Failed to send") to true
                    toast(it.message ?: "Failed")
                }
        }
    }

    LaunchedEffect(Unit) {
        while (true) {
            delay(1000)
            now = System.currentTimeMillis()
        }
    }
    LaunchedEffect(sessionId, live?.pending, live?.status, live?.lastActivity, live?.queue) {
        runCatching { repo.session(sessionId) }
            .onSuccess { detail = it; loadError = null }
            .onFailure { if (detail == null) loadError = it.message }
    }

    val s = detail ?: live?.takeIf { it.id == sessionId }

    Scaffold(
        containerColor = OfficeWall,
        topBar = {
            TopAppBar(
                title = { Text(s?.title?.ifBlank { sessionId.take(8) } ?: sessionId.take(8), maxLines = 1) },
                navigationIcon = { TextButton(onClick = onBack) { Text("Back") } },
            )
        },
        snackbarHost = { SnackbarHost(snackbar) },
        bottomBar = {
            PromptBar(
                draft = draft,
                onDraft = { draft = it; feedback = null },
                onSend = { sendPrompt() },
                queue = s?.queue.orEmpty(),
                onRemoveQueued = { qid ->
                    scope.launch { runCatching { repo.deleteQueued(sessionId, qid) }.onFailure { toast(it.message ?: "Failed") } }
                },
                feedback = feedback,
            )
        },
    ) { pad ->
        if (s == null) {
            Text(loadError?.let { "Failed to load: $it" } ?: "Loading…", Modifier.padding(pad).padding(16.dp))
            return@Scaffold
        }
        LazyColumn(
            Modifier.fillMaxSize().padding(pad),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            item {
                Card(colors = CardDefaults.cardColors(containerColor = Color.White.copy(alpha = 0.65f))) {
                    Column(Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(s.cwd, fontSize = 11.sp, color = Ink.copy(alpha = 0.6f), fontFamily = FontFamily.Monospace)
                        Text(
                            when (s.status) {
                                "working" -> "working"
                                "waiting" -> "needs you (${s.waitingFor ?: "action"})"
                                else -> "idle"
                            },
                            fontWeight = FontWeight.SemiBold,
                            color = if (s.status == "waiting") AlertRed else Ink,
                        )
                        val turn = parseIso(s.turnStartedAt)
                        val started = parseIso(s.startedAt)
                        Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                            Text("turn: ${if (turn != null) formatElapsed(now - turn) else "—"}", fontSize = 12.sp)
                            Text("session: ${if (started != null) formatElapsed(now - started) else "—"}", fontSize = 12.sp)
                        }
                    }
                }
            }

            items(visiblePending(s.pending), key = { it.id }) { p ->
                if (p.kind == "permission") {
                    PermissionCard(p, now, onDecision = { dec ->
                        scope.launch {
                            runCatching { repo.decision(sessionId, p.id, dec, null) }
                                .onSuccess { toast(if (dec == "allow") "Approved — sent" else "Denied — sent") }
                                .onFailure { toast(it.message ?: "Failed") }
                        }
                    })
                } else {
                    QuestionCard(p, now, onSubmit = { answers ->
                        scope.launch {
                            runCatching { repo.decision(sessionId, p.id, null, answers) }
                                .onSuccess { toast("Answer sent") }
                                .onFailure { toast(it.message ?: "Failed") }
                        }
                    })
                }
            }

            item {
                Card(colors = CardDefaults.cardColors(containerColor = Color.White.copy(alpha = 0.65f))) {
                    Column(Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Stat("Input", compact(s.usage.input))
                            Stat("Output", compact(s.usage.output))
                            Stat("Cache R", compact(s.usage.cacheRead))
                            Stat("Cache W", compact(s.usage.cacheWrite))
                        }
                        val w = s.context.window
                        if (w != null && w > 0) {
                            val frac = (s.context.tokens.toFloat() / w).coerceIn(0f, 1f)
                            LinearProgressIndicator(progress = { frac }, modifier = Modifier.fillMaxWidth())
                            Text("context: ${compact(s.context.tokens)} / ${compact(w)} (${(frac * 100).toInt()}%)", fontSize = 11.sp)
                        } else {
                            Text("context: ${compact(s.context.tokens)} tokens", fontSize = 11.sp, color = Ink.copy(alpha = 0.7f))
                        }
                    }
                }
            }

            item { Text("Activity", fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 4.dp)) }
            if (s.activity.isEmpty()) {
                item { Text("No activity yet", color = Ink.copy(alpha = 0.6f), fontSize = 12.sp) }
            } else {
                items(s.activity) { a -> ActivityRow(a) }
            }

        }
    }
}

@Composable
private fun Stat(label: String, value: String) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(value, fontWeight = FontWeight.Bold, fontSize = 14.sp)
        Text(label, fontSize = 10.sp, color = Ink.copy(alpha = 0.6f))
    }
}

@Composable
private fun ExpiryText(expiresAt: String, now: Long) {
    val end = parseIso(expiresAt)
    val sec = if (end != null) (end - now) / 1000 else null
    Text(
        if (sec != null && sec > 0) "expires in ${sec}s" else "expired",
        fontSize = 10.sp,
        color = if (sec != null && sec > 0) Ink.copy(alpha = 0.6f) else AlertRed,
    )
}

@Composable
private fun PermissionCard(p: Pending, now: Long, onDecision: (String) -> Unit) {
    val pretty = remember(p.toolInput) {
        p.toolInput?.let { el ->
            runCatching { Json { prettyPrint = true }.encodeToString(JsonElement.serializer(), el) }.getOrDefault(el.toString())
        }.orEmpty()
    }
    Card(colors = CardDefaults.cardColors(containerColor = Color(0xFFFFE9E4))) {
        Column(Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("Needs approval: ${p.toolName ?: "tool"}", fontWeight = FontWeight.Bold, color = AlertRed)
            Text(pretty.take(3000), fontFamily = FontFamily.Monospace, fontSize = 12.sp)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Button(onClick = { onDecision("allow") }) { Text("Approve") }
                OutlinedButton(onClick = { onDecision("deny") }) { Text("Deny") }
                ExpiryText(p.expiresAt, now)
            }
        }
    }
}

@Composable
private fun QuestionCard(p: Pending, now: Long, onSubmit: (Map<String, String>) -> Unit) {
    var picks by remember(p.id) { mutableStateOf<Map<String, Set<String>>>(emptyMap()) }
    var other by remember(p.id) { mutableStateOf<Map<String, String>>(emptyMap()) }
    Card(colors = CardDefaults.cardColors(containerColor = Color(0xFFFFE9E4))) {
        Column(Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("Claude asks", fontWeight = FontWeight.Bold, color = AlertRed)
            for (q in p.questions) {
                if (q.header.isNotBlank()) Text(q.header, fontSize = 11.sp, color = Ink.copy(alpha = 0.6f))
                Text(q.question, fontWeight = FontWeight.SemiBold)
                for (opt in q.options) {
                    val selected = opt.label in picks[q.question].orEmpty()
                    Row(
                        Modifier.fillMaxWidth().clickable {
                            picks = picks + (q.question to
                                if (q.multiSelect) {
                                    val cur = picks[q.question].orEmpty()
                                    if (selected) cur - opt.label else cur + opt.label
                                } else {
                                    setOf(opt.label)
                                })
                        },
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        if (q.multiSelect) Checkbox(checked = selected, onCheckedChange = null)
                        else RadioButton(selected = selected, onClick = null)
                        Column(Modifier.padding(start = 4.dp)) {
                            Text(opt.label)
                            if (opt.description.isNotBlank()) Text(opt.description, fontSize = 11.sp, color = Ink.copy(alpha = 0.6f))
                        }
                    }
                }
                OutlinedTextField(
                    value = other[q.question].orEmpty(),
                    onValueChange = { other = other + (q.question to it) },
                    label = { Text("Other") },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Button(
                    enabled = canSubmit(p.questions, picks, other),
                    onClick = { onSubmit(buildAnswers(p.questions, picks, other)) },
                ) { Text("Submit answer") }
                Spacer(Modifier.width(8.dp))
                ExpiryText(p.expiresAt, now)
            }
        }
    }
}

@Composable
private fun ActivityRow(a: Activity) {
    val label = when (a.kind) {
        "tool" -> a.tool ?: "tool"
        "result" -> "result"
        "thought" -> "thought"
        else -> "claude"
    }
    val isMono = a.kind == "tool" || a.kind == "result"
    Surface(
        shape = androidx.compose.foundation.shape.RoundedCornerShape(8.dp),
        color = if (a.kind == "result" && a.error) Color(0xFFFFDAD6) else Color.White.copy(alpha = 0.6f),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(8.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(label, fontSize = 10.sp, fontWeight = FontWeight.Bold, color = if (isMono) Color(0xFF3E6EA0) else Ink.copy(alpha = 0.5f))
                Text(formatClock(a.at), fontSize = 10.sp, color = Ink.copy(alpha = 0.45f))
            }
            Text(
                a.text,
                fontSize = if (isMono) 12.sp else 14.sp,
                fontFamily = if (isMono) FontFamily.Monospace else FontFamily.Default,
                fontStyle = if (a.kind == "thought") FontStyle.Italic else FontStyle.Normal,
                color = if (a.kind == "thought") Ink.copy(alpha = 0.65f) else Ink,
            )
        }
    }
}

@Composable
private fun PromptBar(
    draft: String,
    onDraft: (String) -> Unit,
    onSend: () -> Unit,
    queue: List<QueuedPrompt>,
    onRemoveQueued: (String) -> Unit,
    feedback: Pair<String, Boolean>?,
) {
    Surface(color = Color(0xFFFFFAF0), shadowElevation = 10.dp, tonalElevation = 3.dp) {
        Column(Modifier.fillMaxWidth().navigationBarsPadding().imePadding().padding(horizontal = 10.dp, vertical = 8.dp)) {
            if (queue.isNotEmpty()) {
                Column(verticalArrangement = Arrangement.spacedBy(2.dp), modifier = Modifier.padding(bottom = 4.dp)) {
                    for (q in queue) {
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                "Queued: ${q.text}",
                                modifier = Modifier.weight(1f),
                                fontFamily = FontFamily.Monospace,
                                fontSize = 11.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                color = Ink.copy(alpha = 0.75f),
                            )
                            TextButton(onClick = { onRemoveQueued(q.id) }) { Text("✕", fontSize = 12.sp) }
                        }
                    }
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = draft,
                    onValueChange = onDraft,
                    modifier = Modifier.weight(1f),
                    placeholder = { Text("Prompt Claude…", fontSize = 14.sp) },
                    maxLines = 4,
                    shape = RoundedCornerShape(14.dp),
                    colors = OutlinedTextFieldDefaults.colors(focusedContainerColor = Color.White, unfocusedContainerColor = Color.White),
                )
                Button(onClick = onSend, enabled = draft.isNotBlank(), shape = RoundedCornerShape(14.dp)) { Text("Send") }
            }
            val fb = feedback
            Text(
                fb?.first ?: "Sent turns run detached — your terminal won't mirror them.",
                fontSize = if (fb != null) 11.sp else 10.sp,
                color = when {
                    fb == null -> Ink.copy(alpha = 0.5f)
                    fb.second -> AlertRed
                    else -> Color(0xFF2E7D32)
                },
                modifier = Modifier.padding(top = 2.dp, start = 4.dp),
            )
        }
    }
}
