package com.henry.claudeoffice.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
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
import androidx.compose.material3.ButtonDefaults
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
import com.henry.claudeoffice.ui.promptGroups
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
    val expanded = remember(sessionId) { mutableStateOf(setOf<Int>()) }
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }
    val crewColor = remember(sessionId) { crewColorFor(sessionId) }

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
        containerColor = SpaceDark,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        topBar = {
            TopAppBar(
                windowInsets = WindowInsets(0, 0, 0, 0),
                colors = TopAppBarDefaults.topAppBarColors(containerColor = PanelDark, titleContentColor = InkLight),
                title = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(13.dp).background(crewColor, CircleShape).border(1.dp, Color(0x44000000), CircleShape))
                        Spacer(Modifier.width(8.dp))
                        Text(
                            s?.title?.ifBlank { sessionId.take(8) } ?: sessionId.take(8),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Bold,
                        )
                    }
                },
                navigationIcon = { TextButton(onClick = onBack) { Text("Back", color = CrewCyan) } },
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
            Text(loadError?.let { "Failed to load: $it" } ?: "Loading…", color = Muted, modifier = Modifier.padding(pad).padding(16.dp))
            return@Scaffold
        }
        val acts = s.activity
        LazyColumn(
            Modifier.fillMaxSize().padding(pad),
            contentPadding = PaddingValues(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            item {
                Card(colors = CardDefaults.cardColors(containerColor = PanelDark)) {
                    Column(Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(prettyPath(s.cwd), fontSize = 11.sp, color = Muted, fontFamily = FontFamily.Monospace, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            val statusLabel = when (s.status) {
                                "working" -> "Working on a task"
                                "waiting" -> "Needs you — ${s.waitingFor ?: "action"}"
                                else -> "Idle in the cafeteria"
                            }
                            val statusColor = when (s.status) {
                                "working" -> CrewCyan
                                "waiting" -> Color(0xFFFF6B6B)
                                else -> Muted
                            }
                            Text(statusLabel, fontWeight = FontWeight.SemiBold, color = statusColor, fontSize = 13.sp)
                        }
                        val turn = parseIso(s.turnStartedAt)
                        val started = parseIso(s.startedAt)
                        Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                            Text("turn: ${if (turn != null) formatElapsed(now - turn) else "—"}", fontSize = 12.sp, color = InkLight)
                            Text("session: ${if (started != null) formatElapsed(now - started) else "—"}", fontSize = 12.sp, color = InkLight)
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
                Card(colors = CardDefaults.cardColors(containerColor = PanelDark)) {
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
                            LinearProgressIndicator(
                                progress = { frac },
                                modifier = Modifier.fillMaxWidth(),
                                color = CrewCyan,
                                trackColor = PanelBorder,
                            )
                            Text("context: ${compact(s.context.tokens)} / ${compact(w)} (${(frac * 100).toInt()}%)", fontSize = 11.sp, color = Muted)
                        } else {
                            Text("context: ${compact(s.context.tokens)} tokens", fontSize = 11.sp, color = Muted)
                        }
                    }
                }
            }

            item {
                Row(Modifier.fillMaxWidth().padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("Command history", fontWeight = FontWeight.Bold, color = InkLight)
                    Spacer(Modifier.width(8.dp))
                    Text("tap a thought or command to expand", fontSize = 10.sp, color = Muted)
                }
            }
            if (acts.isEmpty()) {
                item { Text("No activity yet", color = Muted, fontSize = 12.sp) }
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
                            UserPromptBubble(
                                text = acts[g.promptIndex].text,
                                crewColor = crewColor,
                                hasGroup = g.items.isNotEmpty(),
                                allExpanded = allExpanded,
                                onToggleGroup = toggleAll,
                            )
                        }
                    } else if (g.items.isNotEmpty()) {
                        item(key = "earlier") {
                            Row(Modifier.fillMaxWidth().padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                                Text("Earlier", color = Muted, fontSize = 11.sp, modifier = Modifier.weight(1f))
                                TextButton(onClick = toggleAll) { Text(if (allExpanded) "Collapse all" else "Expand all", fontSize = 11.sp, color = CrewCyan) }
                            }
                        }
                    }
                    items(g.items, key = { idx -> "act:$idx:${acts[idx].at}:${acts[idx].kind}" }) { idx ->
                        ExpandableActivity(
                            a = acts[idx],
                            expanded = idx in expanded.value,
                            onToggle = {
                                expanded.value = if (idx in expanded.value) expanded.value - idx else expanded.value + idx
                            },
                        )
                    }
                }
            }
            item { Spacer(Modifier.size(4.dp)) }
        }
    }
}

@Composable
private fun UserPromptBubble(text: String, crewColor: Color, hasGroup: Boolean, allExpanded: Boolean, onToggleGroup: () -> Unit) {
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.End) {
        Text("YOU", fontSize = 10.sp, fontWeight = FontWeight.Bold, color = Muted, modifier = Modifier.padding(end = 6.dp, bottom = 2.dp))
        Surface(color = crewColor, shape = RoundedCornerShape(14.dp, 14.dp, 4.dp, 14.dp)) {
            Text(
                text,
                color = contrastText(crewColor),
                fontSize = 14.sp,
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            )
        }
        if (hasGroup) {
            TextButton(onClick = onToggleGroup, contentPadding = PaddingValues(horizontal = 6.dp)) {
                Text(
                    if (allExpanded) "Collapse all" else "Expand all",
                    fontSize = 11.sp,
                    color = CrewCyan,
                )
            }
        }
    }
}

@Composable
private fun ExpandableActivity(a: Activity, expanded: Boolean, onToggle: () -> Unit) {
    val label = activityLabel(a)
    val isMono = a.kind == "tool" || a.kind == "result"
    val accent = when (a.kind) {
        "tool" -> CrewCyan
        "result" -> if (a.error) Color(0xFFFF6B6B) else Color(0xFF7FD58F)
        "thought" -> Color(0xFFB79CFF)
        else -> InkLight
    }
    Surface(
        shape = RoundedCornerShape(10.dp),
        color = PanelDark,
        modifier = Modifier.fillMaxWidth().clickable(onClick = onToggle).border(
            1.dp,
            if (a.kind == "result" && a.error) Color(0x88FF6B6B) else PanelBorder,
            RoundedCornerShape(10.dp),
        ),
    ) {
        Column(Modifier.padding(horizontal = 10.dp, vertical = 8.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(label, fontSize = 11.sp, fontWeight = FontWeight.Bold, color = accent)
                Spacer(Modifier.width(8.dp))
                if (!expanded) {
                    Text(
                        activitySummary(a),
                        fontSize = 11.sp,
                        color = Muted,
                        modifier = Modifier.weight(1f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                } else {
                    Spacer(Modifier.weight(1f))
                }
                Spacer(Modifier.width(6.dp))
                Text(if (expanded) "▾" else "▸", fontSize = 13.sp, color = Muted)
            }
            if (expanded) {
                Spacer(Modifier.size(6.dp))
                Text(
                    a.text.take(6000),
                    fontSize = if (isMono) 12.sp else 14.sp,
                    fontFamily = if (isMono) FontFamily.Monospace else FontFamily.Default,
                    fontStyle = if (a.kind == "thought") FontStyle.Italic else FontStyle.Normal,
                    color = if (a.kind == "thought") Color(0xFFCFC6E8) else InkLight,
                )
            }
        }
    }
}

@Composable
private fun Stat(label: String, value: String) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(value, fontWeight = FontWeight.Bold, fontSize = 14.sp, color = InkLight)
        Text(label, fontSize = 10.sp, color = Muted)
    }
}

@Composable
private fun ExpiryText(expiresAt: String, now: Long) {
    val end = parseIso(expiresAt)
    val sec = if (end != null) (end - now) / 1000 else null
    Text(
        if (sec != null && sec > 0) "expires in ${sec}s" else "expired",
        fontSize = 10.sp,
        color = if (sec != null && sec > 0) Muted else Color(0xFFFF6B6B),
    )
}

@Composable
private fun PermissionCard(p: Pending, now: Long, onDecision: (String) -> Unit) {
    val pretty = remember(p.toolInput) {
        p.toolInput?.let { el ->
            runCatching { Json { prettyPrint = true }.encodeToString(JsonElement.serializer(), el) }.getOrDefault(el.toString())
        }.orEmpty()
    }
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = PanelDark,
        modifier = Modifier.fillMaxWidth().border(1.5.dp, AlertRed, RoundedCornerShape(12.dp)),
    ) {
        Column(Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("EMERGENCY — needs approval: ${p.toolName ?: "tool"}", fontWeight = FontWeight.Bold, color = Color(0xFFFF6B6B), fontSize = 13.sp)
            Text(pretty.take(3000), fontFamily = FontFamily.Monospace, fontSize = 12.sp, color = InkLight)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Button(
                    onClick = { onDecision("allow") },
                    colors = ButtonDefaults.buttonColors(containerColor = CrewGreen, contentColor = Color.White),
                ) { Text("Approve") }
                OutlinedButton(onClick = { onDecision("deny") }) { Text("Deny", color = Color(0xFFFF6B6B)) }
                ExpiryText(p.expiresAt, now)
            }
        }
    }
}

@Composable
private fun QuestionCard(p: Pending, now: Long, onSubmit: (Map<String, String>) -> Unit) {
    var picks by remember(p.id) { mutableStateOf<Map<String, Set<String>>>(emptyMap()) }
    var other by remember(p.id) { mutableStateOf<Map<String, String>>(emptyMap()) }
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = PanelDark,
        modifier = Modifier.fillMaxWidth().border(1.5.dp, Color(0xFFF5C542), RoundedCornerShape(12.dp)),
    ) {
        Column(Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("CLAUDE ASKS", fontWeight = FontWeight.Bold, color = Color(0xFFF5C542), fontSize = 13.sp)
            for (q in p.questions) {
                if (q.header.isNotBlank()) Text(q.header, fontSize = 11.sp, color = Muted)
                Text(q.question, fontWeight = FontWeight.SemiBold, color = InkLight)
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
                            Text(opt.label, color = InkLight)
                            if (opt.description.isNotBlank()) Text(opt.description, fontSize = 11.sp, color = Muted)
                        }
                    }
                }
                OutlinedTextField(
                    value = other[q.question].orEmpty(),
                    onValueChange = { other = other + (q.question to it) },
                    label = { Text("Other") },
                    modifier = Modifier.fillMaxWidth(),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedTextColor = InkLight,
                        unfocusedTextColor = InkLight,
                        focusedBorderColor = CrewCyan,
                        unfocusedBorderColor = PanelBorder,
                        focusedLabelColor = CrewCyan,
                        unfocusedLabelColor = Muted,
                    ),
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
private fun PromptBar(
    draft: String,
    onDraft: (String) -> Unit,
    onSend: () -> Unit,
    queue: List<QueuedPrompt>,
    onRemoveQueued: (String) -> Unit,
    feedback: Pair<String, Boolean>?,
) {
    Surface(color = PanelDark, shadowElevation = 10.dp, tonalElevation = 3.dp) {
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
                                color = Muted,
                            )
                            TextButton(onClick = { onRemoveQueued(q.id) }) { Text("✕", fontSize = 12.sp, color = CrewCyan) }
                        }
                    }
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = draft,
                    onValueChange = onDraft,
                    modifier = Modifier.weight(1f),
                    placeholder = { Text("Prompt Claude…", fontSize = 14.sp, color = Muted) },
                    maxLines = 4,
                    shape = RoundedCornerShape(14.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedTextColor = InkLight,
                        unfocusedTextColor = InkLight,
                        focusedBorderColor = CrewCyan,
                        unfocusedBorderColor = PanelBorder,
                        focusedContainerColor = PanelLight,
                        unfocusedContainerColor = PanelLight,
                    ),
                )
                Button(onClick = onSend, enabled = draft.isNotBlank(), shape = RoundedCornerShape(14.dp)) { Text("Send") }
            }
            val fb = feedback
            Text(
                fb?.first ?: "Sent turns run detached — your terminal won't mirror them.",
                fontSize = if (fb != null) 11.sp else 10.sp,
                color = when {
                    fb == null -> Muted.copy(alpha = 0.7f)
                    fb.second -> Color(0xFFFF6B6B)
                    else -> Color(0xFF7FD58F)
                },
                modifier = Modifier.padding(top = 2.dp, start = 4.dp),
            )
        }
    }
}
