package com.henry.claudeoffice.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.henry.claudeoffice.Activity
import com.henry.claudeoffice.Option
import com.henry.claudeoffice.Pending
import com.henry.claudeoffice.QueuedPrompt
import com.henry.claudeoffice.Repository
import com.henry.claudeoffice.Session
import com.henry.claudeoffice.buildAnswers
import com.henry.claudeoffice.canSubmit
import com.henry.claudeoffice.visiblePending
import com.henry.claudeoffice.ui.promptGroups
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun MinimalSessionScreen(sessionId: String, live: Session?, repo: Repository, onBack: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    var detail by remember { mutableStateOf<Session?>(null) }
    var loadError by remember { mutableStateOf<String?>(null) }
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    var draft by remember { mutableStateOf("") }
    var feedback by remember { mutableStateOf<Pair<String, Boolean>?>(null) }
    val expanded = remember(sessionId) { mutableStateOf(setOf<Int>()) }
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
                .onSuccess { queued -> feedback = (if (queued) "Queued" else "Sent") to false }
                .onFailure {
                    if (draft.isBlank()) draft = t
                    feedback = (it.message ?: "Failed to send") to true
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
        containerColor = cs.background,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        snackbarHost = { SnackbarHost(snackbar) },
        topBar = {
            TopAppBar(
                windowInsets = WindowInsets(0, 0, 0, 0),
                colors = TopAppBarDefaults.topAppBarColors(containerColor = cs.background, titleContentColor = cs.onSurface),
                navigationIcon = {
                    TextButton(onClick = onBack) { Text("Back", fontSize = 13.sp, color = cs.onSurfaceVariant) }
                },
                title = {
                    Column {
                        Text(
                            s?.title?.ifBlank { sessionId.take(8) } ?: sessionId.take(8),
                            fontSize = 18.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = cs.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            prettyPath(s?.cwd.orEmpty()),
                            fontSize = 11.sp,
                            fontFamily = FontFamily.Monospace,
                            color = cs.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                },
                actions = {
                    val waiting = s?.status == "waiting"
                    val label = when (s?.status) { "working" -> "Working"; "waiting" -> "Needs you"; else -> "Idle" }
                    val tint = when (s?.status) { "working" -> cs.primary; "waiting" -> cs.error; else -> cs.onSurfaceVariant }
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(end = 16.dp)) {
                        MinimalStatusDot(tint, pulse = waiting)
                        Spacer(Modifier.width(8.dp))
                        Text(label, fontSize = 12.sp, color = tint)
                    }
                },
            )
        },
        bottomBar = {
            MinimalPromptBar(
                draft = draft,
                onDraft = { draft = it; feedback = null },
                onSend = { sendPrompt() },
                queue = s?.queue.orEmpty(),
                onRemoveQueued = { qid ->
                    scope.launch {
                        runCatching { repo.deleteQueued(sessionId, qid) }.onFailure { toast(it.message ?: "Failed") }
                    }
                },
                feedback = feedback,
            )
        },
    ) { pad ->
        if (s == null) {
            Box(Modifier.fillMaxSize().padding(pad), contentAlignment = Alignment.Center) {
                Crossfade(targetState = loadError?.let { "Failed to load: $it" } ?: "Loading…", label = "loading") { msg ->
                    Text(msg, fontSize = 13.sp, color = cs.onSurfaceVariant)
                }
            }
            return@Scaffold
        }
        val acts = s.activity
        LazyColumn(
            Modifier.fillMaxSize().padding(pad),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item(key = "info") { MinimalInfoRow(s, now) }
            item(key = "stats") { MinimalStats(s) }
            items(visiblePending(s.pending), key = { "pending:${it.id}" }) { p ->
                MinimalPendingCard(
                    p = p,
                    now = now,
                    onDecision = { dec, answers ->
                        scope.launch {
                            runCatching { repo.decision(sessionId, p.id, dec, answers) }
                                .onFailure { toast(it.message ?: "Failed") }
                        }
                    },
                )
            }
            item(key = "activity-header") {
                Text("Activity", fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = cs.onSurface)
            }
            if (acts.isEmpty()) {
                item(key = "activity-empty") { Text("No activity yet", fontSize = 13.sp, color = cs.onSurfaceVariant) }
            } else {
                val groups = promptGroups(acts)
                for (g in groups) {
                    val allExpanded = g.items.isNotEmpty() && g.items.all { it in expanded.value }
                    val toggleAll = {
                        val set = g.items.toSet()
                        expanded.value = if (allExpanded) expanded.value - set else expanded.value + set
                    }
                    if (g.promptIndex >= 0) {
                        item(key = "prompt:${g.promptIndex}") {
                            MinimalUserBubble(
                                text = acts[g.promptIndex].text,
                                hasGroup = g.items.isNotEmpty(),
                                allExpanded = allExpanded,
                                onToggleGroup = toggleAll,
                                modifier = Modifier.animateItemPlacement(),
                            )
                        }
                    } else if (g.items.isNotEmpty()) {
                        item(key = "earlier") {
                            Row(Modifier.fillMaxWidth().padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                                Text("Earlier", fontSize = 12.sp, color = cs.onSurfaceVariant, modifier = Modifier.weight(1f))
                                TextButton(onClick = toggleAll) {
                                    Text(if (allExpanded) "Collapse all" else "Expand all", fontSize = 12.sp, color = cs.onSurfaceVariant)
                                }
                            }
                        }
                    }
                    items(g.items, key = { idx -> "act:$idx:${acts[idx].at}:${acts[idx].kind}:${acts[idx].tool}" }) { idx ->
                        MinimalActivityRow(
                            a = acts[idx],
                            expanded = idx in expanded.value,
                            onToggle = {
                                expanded.value = if (idx in expanded.value) expanded.value - idx else expanded.value + idx
                            },
                            modifier = Modifier.animateItemPlacement(),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun MinimalStatusDot(color: Color, pulse: Boolean, size: Int = 7) {
    val trans = rememberInfiniteTransition(label = "status")
    val alpha by trans.animateFloat(
        initialValue = 0.35f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(1200), RepeatMode.Reverse),
        label = "pulse",
    )
    Box(Modifier.size(size.dp).background(color.copy(alpha = if (pulse) alpha else 1f), CircleShape))
}

@Composable
private fun MinimalCard(content: @Composable ColumnScope.() -> Unit) {
    val cs = MaterialTheme.colorScheme
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = cs.surface,
        border = BorderStroke(1.dp, cs.outline),
    ) {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp), content = content)
    }
}

@Composable
private fun MinimalInfoRow(s: Session, now: Long) {
    val cs = MaterialTheme.colorScheme
    val turn = parseIso(s.turnStartedAt)
    val started = parseIso(s.startedAt)
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(24.dp)) {
        Text("turn ${if (turn != null) formatElapsed(now - turn) else "—"}", fontSize = 12.sp, color = cs.onSurfaceVariant)
        Text("session ${if (started != null) formatElapsed(now - started) else "—"}", fontSize = 12.sp, color = cs.onSurfaceVariant)
    }
}

@Composable
private fun MinimalStats(s: Session) {
    val cs = MaterialTheme.colorScheme
    MinimalCard {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            MinimalStat("Input", compact(s.usage.input))
            MinimalStat("Output", compact(s.usage.output))
            MinimalStat("Cache R", compact(s.usage.cacheRead))
            MinimalStat("Cache W", compact(s.usage.cacheWrite))
        }
        val w = s.context.window
        if (w != null && w > 0) {
            val frac by animateFloatAsState(
                targetValue = (s.context.tokens.toFloat() / w).coerceIn(0f, 1f),
                animationSpec = tween(600),
                label = "context",
            )
            LinearProgressIndicator(
                progress = { frac },
                modifier = Modifier.fillMaxWidth().height(4.dp).clip(RoundedCornerShape(2.dp)),
                color = cs.primary,
                trackColor = cs.outline,
            )
            Text("context: ${compact(s.context.tokens)} / ${compact(w)} (${(frac * 100).toInt()}%)", fontSize = 11.sp, color = cs.onSurfaceVariant)
        } else {
            Text("context: ${compact(s.context.tokens)} tokens", fontSize = 11.sp, color = cs.onSurfaceVariant)
        }
    }
}

@Composable
private fun MinimalStat(label: String, value: String) {
    val cs = MaterialTheme.colorScheme
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(value, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = cs.onSurface)
        Text(label, fontSize = 11.sp, color = cs.onSurfaceVariant)
    }
}

@Composable
private fun MinimalExpiry(expiresAt: String, now: Long) {
    val cs = MaterialTheme.colorScheme
    val end = parseIso(expiresAt)
    val sec = if (end != null) (end - now) / 1000 else null
    Text(
        if (sec != null && sec > 0) "expires in ${sec}s" else "expired",
        fontSize = 11.sp,
        color = if (sec != null && sec > 0) cs.onSurfaceVariant else cs.error,
    )
}

@Composable
private fun MinimalPendingCard(p: Pending, now: Long, onDecision: (String?, Map<String, String>?) -> Unit) {
    var visible by remember(p.id) { mutableStateOf(false) }
    LaunchedEffect(Unit) { visible = true }
    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(tween(260)) + slideInVertically(tween(260)) { it / 8 },
        exit = fadeOut(tween(200)) + slideOutVertically(tween(200)) { it / 8 },
    ) {
        if (p.kind == "permission") MinimalPermissionCard(p, now, onDecision)
        else MinimalQuestionCard(p, now, onDecision)
    }
}

@Composable
private fun MinimalPermissionCard(p: Pending, now: Long, onDecision: (String?, Map<String, String>?) -> Unit) {
    val cs = MaterialTheme.colorScheme
    val pretty = remember(p.toolInput) {
        p.toolInput?.let { el ->
            runCatching { Json { prettyPrint = true }.encodeToString(JsonElement.serializer(), el) }.getOrDefault(el.toString())
        }.orEmpty()
    }
    MinimalCard {
        Text("Permission requested · ${p.toolName ?: "tool"}", fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = cs.onSurface)
        if (pretty.isNotEmpty()) {
            Text(pretty.take(3000), fontSize = 12.sp, fontFamily = FontFamily.Monospace, color = cs.onSurface)
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Button(onClick = { onDecision("allow", null) }) { Text("Approve", fontSize = 13.sp) }
            OutlinedButton(onClick = { onDecision("deny", null) }) { Text("Deny", fontSize = 13.sp) }
            MinimalExpiry(p.expiresAt, now)
        }
    }
}

@Composable
private fun MinimalQuestionCard(p: Pending, now: Long, onDecision: (String?, Map<String, String>?) -> Unit) {
    val cs = MaterialTheme.colorScheme
    var picks by remember(p.id) { mutableStateOf<Map<String, Set<String>>>(emptyMap()) }
    var other by remember(p.id) { mutableStateOf<Map<String, String>>(emptyMap()) }
    MinimalCard {
        Text("Question", fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = cs.onSurface)
        for (q in p.questions) {
            if (q.header.isNotBlank()) Text(q.header, fontSize = 11.sp, color = cs.onSurfaceVariant)
            Text(q.question, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = cs.onSurface)
            for (opt in q.options) MinimalOptionRow(opt, q.multiSelect, opt.label in picks[q.question].orEmpty()) {
                picks = picks + (q.question to
                    if (q.multiSelect) {
                        val cur = picks[q.question].orEmpty()
                        if (it) cur - opt.label else cur + opt.label
                    } else setOf(opt.label))
            }
            OutlinedTextField(
                value = other[q.question].orEmpty(),
                onValueChange = { other = other + (q.question to it) },
                label = { Text("Other", fontSize = 12.sp) },
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(12.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedTextColor = cs.onSurface,
                    unfocusedTextColor = cs.onSurface,
                    focusedBorderColor = cs.primary,
                    unfocusedBorderColor = cs.outline,
                    focusedLabelColor = cs.primary,
                    unfocusedLabelColor = cs.onSurfaceVariant,
                ),
            )
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Button(
                enabled = canSubmit(p.questions, picks, other),
                onClick = { onDecision(null, buildAnswers(p.questions, picks, other)) },
            ) { Text("Submit", fontSize = 13.sp) }
            MinimalExpiry(p.expiresAt, now)
        }
    }
}

@Composable
private fun MinimalOptionRow(opt: Option, multi: Boolean, selected: Boolean, onToggle: (Boolean) -> Unit) {
    val cs = MaterialTheme.colorScheme
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable { onToggle(selected) },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (multi) Checkbox(checked = selected, onCheckedChange = null)
        else RadioButton(selected = selected, onClick = null)
        Column(Modifier.padding(start = 4.dp)) {
            Text(opt.label, fontSize = 13.sp, color = cs.onSurface)
            if (opt.description.isNotBlank()) Text(opt.description, fontSize = 11.sp, color = cs.onSurfaceVariant)
        }
    }
}

@Composable
private fun MinimalUserBubble(text: String, hasGroup: Boolean, allExpanded: Boolean, onToggleGroup: () -> Unit, modifier: Modifier = Modifier) {
    val cs = MaterialTheme.colorScheme
    Column(modifier.fillMaxWidth(), horizontalAlignment = Alignment.End) {
        Text("You", fontSize = 11.sp, color = cs.onSurfaceVariant, modifier = Modifier.padding(end = 4.dp, bottom = 4.dp))
        Surface(shape = RoundedCornerShape(12.dp), color = cs.surfaceVariant, border = BorderStroke(1.dp, cs.outline)) {
            Text(text, fontSize = 13.sp, color = cs.onSurface, modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp))
        }
        if (hasGroup) {
            TextButton(onClick = onToggleGroup, contentPadding = PaddingValues(horizontal = 8.dp)) {
                Text(if (allExpanded) "Collapse all" else "Expand all", fontSize = 12.sp, color = cs.onSurfaceVariant)
            }
        }
    }
}

@Composable
private fun MinimalActivityRow(a: Activity, expanded: Boolean, onToggle: () -> Unit, modifier: Modifier = Modifier) {
    val cs = MaterialTheme.colorScheme
    val isMono = a.kind == "tool" || a.kind == "result"
    val labelColor = if (a.kind == "result" && a.error) cs.error else cs.onSurfaceVariant
    Column(
        modifier.fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .border(1.dp, if (a.kind == "result" && a.error) cs.error else cs.outline, RoundedCornerShape(12.dp))
            .clickable(onClick = onToggle)
            .padding(12.dp),
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(activityLabel(a), fontSize = 11.sp, color = labelColor, maxLines = 1)
            Spacer(Modifier.width(12.dp))
            if (!expanded) {
                Text(
                    activitySummary(a),
                    fontSize = 12.sp,
                    color = cs.onSurfaceVariant,
                    modifier = Modifier.weight(1f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            } else Spacer(Modifier.weight(1f))
            Spacer(Modifier.width(8.dp))
            Text(if (expanded) "▾" else "▸", fontSize = 12.sp, color = cs.onSurfaceVariant)
        }
        AnimatedVisibility(
            visible = expanded,
            enter = fadeIn(tween(220)) + expandVertically(tween(220)),
            exit = fadeOut(tween(180)) + shrinkVertically(tween(180)),
        ) {
            Text(
                a.text.take(6000),
                fontSize = 12.sp,
                fontFamily = if (isMono) FontFamily.Monospace else FontFamily.Default,
                fontStyle = if (a.kind == "thought") FontStyle.Italic else FontStyle.Normal,
                color = cs.onSurface,
                modifier = Modifier.padding(top = 12.dp),
            )
        }
    }
}

@Composable
private fun MinimalPromptBar(
    draft: String,
    onDraft: (String) -> Unit,
    onSend: () -> Unit,
    queue: List<QueuedPrompt>,
    onRemoveQueued: (String) -> Unit,
    feedback: Pair<String, Boolean>?,
) {
    val cs = MaterialTheme.colorScheme
    Surface(
        color = cs.surface,
        shape = RoundedCornerShape(topStart = 14.dp, topEnd = 14.dp),
        border = BorderStroke(1.dp, cs.outline),
    ) {
        Column(
            Modifier.fillMaxWidth().navigationBarsPadding().imePadding().padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (queue.isNotEmpty()) {
                Text("Queued", fontSize = 11.sp, color = cs.onSurfaceVariant)
                for (q in queue) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            q.text,
                            modifier = Modifier.weight(1f),
                            fontFamily = FontFamily.Monospace,
                            fontSize = 11.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            color = cs.onSurface,
                        )
                        TextButton(onClick = { onRemoveQueued(q.id) }) { Text("✕", fontSize = 12.sp, color = cs.onSurfaceVariant) }
                    }
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(
                    value = draft,
                    onValueChange = onDraft,
                    modifier = Modifier.weight(1f),
                    placeholder = { Text("Prompt Claude…", fontSize = 13.sp, color = cs.onSurfaceVariant) },
                    maxLines = 4,
                    shape = RoundedCornerShape(12.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedTextColor = cs.onSurface,
                        unfocusedTextColor = cs.onSurface,
                        focusedBorderColor = cs.primary,
                        unfocusedBorderColor = cs.outline,
                        focusedContainerColor = cs.surfaceVariant,
                        unfocusedContainerColor = cs.surfaceVariant,
                    ),
                )
                Button(onClick = onSend, enabled = draft.isNotBlank(), shape = RoundedCornerShape(12.dp)) {
                    Text("Send", fontSize = 13.sp)
                }
            }
            Text(
                feedback?.first ?: "Sent turns run detached — your terminal won't mirror them.",
                fontSize = 11.sp,
                color = when {
                    feedback == null -> cs.onSurfaceVariant
                    feedback.second -> cs.error
                    else -> cs.primary
                },
            )
        }
    }
}
