package com.henry.claudepulse.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.Crossfade
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.spring as springAnim
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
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
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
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
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.henry.claudepulse.Activity
import com.henry.claudepulse.Option
import com.henry.claudepulse.Pending
import com.henry.claudepulse.QueuedPrompt
import com.henry.claudepulse.Repository
import com.henry.claudepulse.Session
import com.henry.claudepulse.buildAnswers
import com.henry.claudepulse.canSubmit
import com.henry.claudepulse.visiblePending
import com.henry.claudepulse.ui.promptGroups
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun MinimalSessionScreen(
    sessionId: String,
    live: Session?,
    repo: Repository,
    onBack: () -> Unit,
    pull: Animatable<Float, androidx.compose.animation.core.AnimationVector1D>,
    maxPull: Float = Float.MAX_VALUE,
) {
    var detail by remember { mutableStateOf<Session?>(null) }
    var loadError by remember { mutableStateOf<String?>(null) }
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    var draft by remember { mutableStateOf("") }
    var feedback by remember { mutableStateOf<Pair<String, Boolean>?>(null) }
    // Prompt groups start collapsed: their thought/step rows only render after "Expand all" on that prompt.
    val openGroups = remember(sessionId) { mutableStateOf(setOf<Int>()) }
    val collapsedItems = remember(sessionId) { mutableStateOf(setOf<Int>()) }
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
        modifier = Modifier.fillMaxSize(),
        containerColor = Color.Transparent,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        snackbarHost = { SnackbarHost(snackbar) },
        topBar = {
            Box(Modifier.fillMaxWidth()) {
                HeaderScrim(Modifier.matchParentSize())
                Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                PullDownNotch(pull = pull, scope = scope, onBack = onBack, maxPull = maxPull)
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = Gutter, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                Column(Modifier.weight(1f)) {
                    Text(
                        s?.title?.ifBlank { sessionId.take(8) } ?: sessionId.take(8),
                        fontSize = 18.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = GlassText,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        prettyPath(s?.cwd.orEmpty()),
                        fontSize = 11.sp,
                        fontFamily = FontFamily.Monospace,
                        color = GlassMuted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                val waiting = s?.status == "waiting"
                val label = when (s?.status) { "working" -> "Working"; "waiting" -> "Needs you"; else -> "Idle" }
                val tint = when (s?.status) { "working" -> GlassAccent; "waiting" -> GlassDanger; else -> GlassMuted }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    MinimalStatusDot(tint, pulse = waiting)
                    Spacer(Modifier.width(8.dp))
                    Text(label, fontSize = 12.sp, color = tint)
                }
                }
                }
            }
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
                    Text(msg, fontSize = 13.sp, color = GlassMuted)
                }
            }
            return@Scaffold
        }
        val acts = s.activity
        LazyColumn(
            Modifier.fillMaxSize().padding(pad),
            contentPadding = PaddingValues(horizontal = Gutter, vertical = ItemGap),
            verticalArrangement = Arrangement.spacedBy(ItemGap),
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
                Text("Activity", fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = GlassText)
            }
            if (acts.isEmpty()) {
                item(key = "activity-empty") { Text("No activity yet", fontSize = 13.sp, color = GlassMuted) }
            } else {
                val groups = promptGroups(acts)
                for (g in groups) {
                    val key = g.promptIndex
                    val open = key in openGroups.value
                    val toggleAll = {
                        if (open) {
                            openGroups.value = openGroups.value - key
                            collapsedItems.value = emptySet()
                        } else {
                            openGroups.value = openGroups.value + key
                        }
                    }
                    if (g.promptIndex >= 0) {
                        item(key = "prompt:${g.promptIndex}") {
                            MinimalUserBubble(
                                text = acts[g.promptIndex].text,
                                hasGroup = g.items.isNotEmpty(),
                                allExpanded = open,
                                onToggleGroup = toggleAll,
                                modifier = Modifier.animateItemPlacement(),
                            )
                        }
                    } else if (g.items.isNotEmpty()) {
                        item(key = "earlier") {
                            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                Text("Earlier", fontSize = 12.sp, color = GlassMuted, modifier = Modifier.weight(1f))
                                GlassTextButton(if (open) "Collapse all" else "Expand all", toggleAll, color = GlassAccent)
                            }
                        }
                    }
                    if (open) {
                        itemsIndexed(g.items, key = { _, idx -> "act:$idx:${acts[idx].at}:${acts[idx].kind}:${acts[idx].tool}" }) { pos, idx ->
                            MinimalActivityRow(
                                a = acts[idx],
                                expanded = idx !in collapsedItems.value,
                                onToggle = {
                                    collapsedItems.value = if (idx in collapsedItems.value) collapsedItems.value - idx else collapsedItems.value + idx
                                },
                                indexInGroup = pos,
                                modifier = Modifier.animateItemPlacement(),
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PullDownNotch(
    pull: Animatable<Float, androidx.compose.animation.core.AnimationVector1D>,
    scope: kotlinx.coroutines.CoroutineScope,
    onBack: () -> Unit,
    maxPull: Float = Float.MAX_VALUE,
) {
    val density = LocalDensity.current
    val threshold = with(density) { 72.dp.toPx() }
    Box(
        Modifier
            .padding(top = 2.dp)
            .size(width = 120.dp, height = 48.dp)
            .clickable(role = Role.Button, onClickLabel = "Back to sessions") { onBack() }
            .pointerInput(Unit) {
                detectVerticalDragGestures(
                    onDragEnd = {
                        scope.launch {
                            if (pull.value > threshold) {
                                onBack()
                            } else {
                                pull.animateTo(0f, springAnim(dampingRatio = 0.72f, stiffness = 520f))
                            }
                        }
                    },
                    onDragCancel = { scope.launch { pull.animateTo(0f, springAnim(dampingRatio = 0.8f, stiffness = 400f)) } },
                ) { change, amount ->
                    change.consume()
                    scope.launch { pull.snapTo((pull.value + amount).coerceIn(0f, maxPull.coerceAtLeast(1f))) }
                }
            },
        contentAlignment = Alignment.TopCenter,
    ) {
        // plain grabber bar, top centre — no glass container
        Box(
            Modifier.padding(top = 10.dp).width(40.dp).height(5.dp)
                .background(GlassText.copy(alpha = 0.42f), RoundedCornerShape(3.dp)),
        )
    }
}

@Composable
private fun MinimalStatusDot(color: Color, pulse: Boolean, size: Int = 7) {
    val reduced = rememberReducedMotion()
    val trans = rememberInfiniteTransition(label = "status")
    val alpha by trans.animateFloat(
        initialValue = 0.35f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(1200), RepeatMode.Reverse),
        label = "pulse",
    )
    Box(Modifier.size(size.dp).background(color.copy(alpha = if (pulse && !reduced) alpha else 1f), CircleShape))
}

@Composable
private fun MinimalCard(strong: Boolean = false, dark: Boolean = false, content: @Composable ColumnScope.() -> Unit) {
    GlassSurface(
        shape = RoundedCornerShape(22.dp),
        strong = strong,
        dark = dark,
        contentPadding = PaddingValues(CardPad),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(ItemGap), content = content)
    }
}

@Composable
private fun MinimalInfoRow(s: Session, now: Long) {
    val turn = parseIso(s.turnStartedAt)
    val started = parseIso(s.startedAt)
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(24.dp)) {
        Text("turn ${if (turn != null) formatElapsed(now - turn) else "—"}", fontSize = 12.sp, color = GlassMuted)
        Text("session ${if (started != null) formatElapsed(now - started) else "—"}", fontSize = 12.sp, color = GlassMuted)
    }
}

@Composable
private fun MinimalStats(s: Session) {
    MinimalCard(dark = true) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            MinimalStat("Input", compact(s.usage.input))
            MinimalStat("Output", compact(s.usage.output))
            MinimalStat("Cache R", compact(s.usage.cacheRead))
            MinimalStat("Cache W", compact(s.usage.cacheWrite))
        }
        Box(Modifier.fillMaxWidth().height(1.dp).background(GlassDivider))
        val w = s.context.window
        if (w != null && w > 0) {
            val frac = (s.context.tokens.toFloat() / w).coerceIn(0f, 1f)
            LiquidProgress(frac, Modifier.fillMaxWidth())
            Text(
                "context: ${compact(s.context.tokens)} / ${compact(w)} (${(frac * 100).toInt()}%)",
                fontSize = 12.sp, color = GlassMuted, style = TextStyle(fontFeatureSettings = "tnum"),
            )
        } else {
            Text("context: ${compact(s.context.tokens)} tokens", fontSize = 12.sp, color = GlassMuted, style = TextStyle(fontFeatureSettings = "tnum"))
        }
    }
}

@Composable
private fun MinimalStat(label: String, value: String) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(value, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = GlassText, style = TextStyle(fontFeatureSettings = "tnum"))
        Text(label, fontSize = 11.sp, color = GlassMuted)
    }
}

@Composable
private fun MinimalExpiry(expiresAt: String, now: Long) {
    val end = parseIso(expiresAt)
    val sec = if (end != null) (end - now) / 1000 else null
    Text(
        if (sec != null && sec > 0) "expires in ${sec}s" else "expired",
        fontSize = 11.sp,
        color = if (sec != null && sec > 0) GlassMuted else GlassDanger,
    )
}

@Composable
private fun MinimalPendingCard(p: Pending, now: Long, onDecision: (String?, Map<String, String>?) -> Unit) {
    val reduced = rememberReducedMotion()
    var visible by remember(p.id) { mutableStateOf(false) }
    LaunchedEffect(Unit) { visible = true }
    AnimatedVisibility(
        visible = visible,
        enter = if (reduced) fadeIn(tween(140)) else fadeIn(tween(260)) + slideInVertically(tween(260)) { it / 8 },
        exit = if (reduced) fadeOut(tween(120)) else fadeOut(tween(200)) + slideOutVertically(tween(200)) { it / 8 },
    ) {
        if (p.kind == "permission") MinimalPermissionCard(p, now, onDecision)
        else MinimalQuestionCard(p, now, onDecision)
    }
}

@Composable
private fun MinimalPermissionCard(p: Pending, now: Long, onDecision: (String?, Map<String, String>?) -> Unit) {
    val pretty = remember(p.toolInput) {
        p.toolInput?.let { el ->
            runCatching { Json { prettyPrint = true }.encodeToString(JsonElement.serializer(), el) }.getOrDefault(el.toString())
        }.orEmpty()
    }
    MinimalCard(strong = true) {
        Text("Permission requested · ${p.toolName ?: "tool"}", fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = GlassDanger)
        if (pretty.isNotEmpty()) {
            Text(pretty.take(3000), fontSize = 12.sp, fontFamily = FontFamily.Monospace, color = GlassText)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            GlassButton("Approve", { onDecision("allow", null) }, style = GlassButtonStyle.Primary)
            GlassButton("Deny", { onDecision("deny", null) }, style = GlassButtonStyle.Danger)
        }
        MinimalExpiry(p.expiresAt, now)
    }
}

@Composable
private fun MinimalQuestionCard(p: Pending, now: Long, onDecision: (String?, Map<String, String>?) -> Unit) {
    var picks by remember(p.id) { mutableStateOf<Map<String, Set<String>>>(emptyMap()) }
    var other by remember(p.id) { mutableStateOf<Map<String, String>>(emptyMap()) }
    MinimalCard(strong = true) {
        Text("Question", fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = GlassAccent2)
        for (q in p.questions) {
            if (q.header.isNotBlank()) Text(q.header, fontSize = 11.sp, color = GlassMuted)
            Text(q.question, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = GlassText)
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
                shape = RoundedCornerShape(16.dp),
                colors = glassFieldColors(),
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            GlassButton(
                "Submit",
                { onDecision(null, buildAnswers(p.questions, picks, other)) },
                enabled = canSubmit(p.questions, picks, other),
                style = GlassButtonStyle.Primary,
            )
        }
        MinimalExpiry(p.expiresAt, now)
    }
}

@Composable
private fun MinimalOptionRow(opt: Option, multi: Boolean, selected: Boolean, onToggle: (Boolean) -> Unit) {
    val bg by animateColorAsState(
        targetValue = if (selected) Color.White.copy(alpha = 0.10f) else Color.Transparent,
        animationSpec = tween(160),
        label = "optionBg",
    )
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(bg)
            .clickable(role = if (multi) Role.Checkbox else Role.RadioButton) { onToggle(selected) }
            .padding(vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (multi) Checkbox(checked = selected, onCheckedChange = null)
        else RadioButton(selected = selected, onClick = null)
        Column(Modifier.padding(start = 4.dp)) {
            Text(opt.label, fontSize = 13.sp, color = GlassText)
            if (opt.description.isNotBlank()) Text(opt.description, fontSize = 11.sp, color = GlassMuted)
        }
    }
}

@Composable
private fun MinimalUserBubble(text: String, hasGroup: Boolean, allExpanded: Boolean, onToggleGroup: () -> Unit, modifier: Modifier = Modifier) {
    Column(modifier.fillMaxWidth(), horizontalAlignment = Alignment.End) {
        Text("You", fontSize = 11.sp, color = GlassMuted, modifier = Modifier.padding(end = 4.dp, bottom = 4.dp))
        GlassSurface(
            shape = RoundedCornerShape(18.dp),
            strong = true,
            bright = true,
            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
            modifier = Modifier.wrapContentWidth(),
        ) {
            Text(text, fontSize = 13.sp, color = GlassText)
        }
        if (hasGroup) {
            GlassTextButton(if (allExpanded) "Collapse all" else "Expand all", onToggleGroup)
        }
    }
}

@Composable
private fun MinimalActivityRow(
    a: Activity,
    expanded: Boolean,
    onToggle: () -> Unit,
    indexInGroup: Int = 0,
    modifier: Modifier = Modifier,
) {
    val reduced = rememberReducedMotion()
    val isMono = a.kind == "tool" || a.kind == "result"
    val labelColor = if (a.kind == "result" && a.error) GlassDanger else GlassMuted
    val chevron by animateFloatAsState(
        targetValue = if (expanded) 90f else 0f,
        animationSpec = if (reduced) snap() else spring(dampingRatio = 0.7f, stiffness = 520f),
        label = "chevron",
    )
    var shown by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { shown = true }
    val delay = if (reduced) 0 else minOf(indexInGroup * 28, 220)
    // authored moment: a prompt's steps unfurl from the prompt bubble, one after another
    AnimatedVisibility(
        visible = shown,
        enter = fadeIn(tween(if (reduced) 120 else 220)) +
            expandVertically(
                animationSpec = if (reduced) tween(0) else spring(dampingRatio = 0.8f, stiffness = 380f),
                expandFrom = Alignment.Top,
            ),
    ) {
        GlassSurface(
            shape = RoundedCornerShape(16.dp),
            contentPadding = PaddingValues(CardPad),
            onClick = onToggle,
            modifier = modifier.fillMaxWidth(),
        ) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(activityLabel(a), fontSize = 11.sp, color = labelColor, maxLines = 1)
                Spacer(Modifier.width(12.dp))
                if (!expanded) {
                    Text(
                        activitySummary(a),
                        fontSize = 12.sp,
                        color = GlassMuted,
                        modifier = Modifier.weight(1f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                } else Spacer(Modifier.weight(1f))
                Spacer(Modifier.width(8.dp))
                Text("▸", fontSize = 12.sp, color = GlassMuted, modifier = Modifier.rotate(chevron))
            }
            AnimatedVisibility(
                visible = expanded,
                enter = if (reduced) fadeIn(tween(120)) else fadeIn(tween(220)) + expandVertically(tween(220)),
                exit = if (reduced) fadeOut(tween(100)) else fadeOut(tween(180)) + shrinkVertically(tween(180)),
            ) {
                Text(
                    a.text.take(6000),
                    fontSize = 12.sp,
                    fontFamily = if (isMono) FontFamily.Monospace else FontFamily.Default,
                    fontStyle = if (a.kind == "thought") FontStyle.Italic else FontStyle.Normal,
                    color = GlassText,
                    modifier = Modifier.padding(top = 12.dp),
                )
            }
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
    GlassSurface(
        shape = RoundedCornerShape(topStart = 22.dp, topEnd = 22.dp),
        dark = true,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            Modifier.fillMaxWidth().navigationBarsPadding().imePadding().padding(horizontal = Gutter, vertical = ItemGap),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (queue.isNotEmpty()) {
                Text("Queued", fontSize = 11.sp, color = GlassMuted)
                for (q in queue) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            q.text,
                            modifier = Modifier.weight(1f),
                            fontFamily = FontFamily.Monospace,
                            fontSize = 11.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            color = GlassText,
                        )
                        GlassTextButton("✕", { onRemoveQueued(q.id) })
                    }
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(
                    value = draft,
                    onValueChange = onDraft,
                    modifier = Modifier.weight(1f),
                    placeholder = { Text("Prompt Claude…", fontSize = 13.sp, color = GlassMuted) },
                    maxLines = 4,
                    shape = RoundedCornerShape(16.dp),
                    colors = glassFieldColors(),
                )
                GlassButton("Send", onSend, enabled = draft.isNotBlank(), style = GlassButtonStyle.Primary)
            }
            AnimatedContent(
                targetState = feedback,
                transitionSpec = { fadeIn(tween(160)) togetherWith fadeOut(tween(120)) },
                label = "feedback",
            ) { fb ->
                Text(
                    fb?.first ?: "Sent turns run detached — your terminal won't mirror them.",
                    fontSize = 12.sp,
                    color = when {
                        fb == null -> GlassText.copy(alpha = 0.72f)
                        fb.second -> GlassDanger
                        else -> GlassAccent
                    },
                )
            }
        }
    }
}
