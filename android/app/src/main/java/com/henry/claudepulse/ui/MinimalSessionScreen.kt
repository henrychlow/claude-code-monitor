@file:OptIn(
    androidx.compose.foundation.layout.ExperimentalLayoutApi::class,
    androidx.compose.material3.ExperimentalMaterial3Api::class,
)

package com.henry.claudepulse.ui

import android.os.SystemClock
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.spring as springAnim
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.henry.claudepulse.Activity
import com.henry.claudepulse.ApiException
import com.henry.claudepulse.Option
import com.henry.claudepulse.Pending
import com.henry.claudepulse.QueuedPrompt
import com.henry.claudepulse.Repository
import com.henry.claudepulse.Session
import com.henry.claudepulse.buildAnswers
import com.henry.claudepulse.canSubmit
import com.henry.claudepulse.mergeSession
import com.henry.claudepulse.visiblePending
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull

private const val ToolPreviewLimit = 3000
private val PrettyJson = Json { prettyPrint = true }
private val StringSetSaver = Saver<Set<String>, ArrayList<String>>(
    save = { ArrayList(it) },
    restore = { it.toSet() },
)

private fun loadErrorText(e: Throwable): String = when {
    e is ApiException && e.code == 401 -> "Token was rejected. Check Settings."
    e is ApiException && e.code == 404 -> "Session not found."
    else -> e.shortMessage("Couldn't load session.")
}

private fun decisionErrorText(e: Throwable): String = when {
    e is ApiException && e.code == 401 -> "Token was rejected. Check Settings."
    e is ApiException && e.code == 404 -> "This request expired or was already answered."
    e is ApiException && e.code == 400 -> "The server rejected that answer."
    else -> e.shortMessage("Couldn't send your answer.")
}

private fun promptErrorText(e: Throwable): String = when {
    e is ApiException && e.code == 401 -> "Token was rejected. Check Settings."
    e is ApiException && e.code == 404 -> "Session no longer exists."
    e is ApiException && e.code == 409 -> "Session folder is unknown, so the prompt can't start."
    e is ApiException && e.code == 413 -> "Prompt is too large."
    else -> e.shortMessage("Couldn't send prompt.")
}

private fun queueErrorText(e: Throwable): String = when {
    e is ApiException && e.code == 404 -> "That queued prompt was already sent or removed."
    e is ApiException && e.code == 401 -> "Token was rejected."
    else -> e.shortMessage("Couldn't remove queued prompt.")
}

@Composable
fun MinimalSessionScreen(
    sessionId: String,
    live: Session?,
    repo: Repository,
    onBack: () -> Unit,
    pull: Animatable<Float, AnimationVector1D>,
    maxPull: Float = Float.MAX_VALUE,
) {
    val reduced = rememberReducedMotion()
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }
    val clipboard = LocalClipboardManager.current
    var detail by remember(sessionId) { mutableStateOf<Session?>(null) }
    var loadError by remember(sessionId) { mutableStateOf<String?>(null) }
    var loadAttempt by rememberSaveable(sessionId) { mutableIntStateOf(0) }
    var refreshTick by rememberSaveable(sessionId) { mutableIntStateOf(0) }
    var draft by rememberSaveable(sessionId) { mutableStateOf("") }
    var feedbackText by rememberSaveable(sessionId) { mutableStateOf("") }
    var feedbackError by rememberSaveable(sessionId) { mutableStateOf(false) }
    var sending by remember(sessionId) { mutableStateOf(false) }
    var removingQueuedId by remember(sessionId) { mutableStateOf<String?>(null) }
    // Expansion state is keyed by stable activity content identities, not list indices.
    var openGroups by rememberSaveable(sessionId, stateSaver = StringSetSaver) { mutableStateOf(emptySet<String>()) }
    var collapsedItems by rememberSaveable(sessionId, stateSaver = StringSetSaver) { mutableStateOf(emptySet<String>()) }
    // Optimistic hides so a successful REST action doesn't linger while SSE/detail lag behind.
    var resolvedActionIds by rememberSaveable(sessionId, stateSaver = StringSetSaver) { mutableStateOf(emptySet<String>()) }
    var removedQueueIds by rememberSaveable(sessionId, stateSaver = StringSetSaver) { mutableStateOf(emptySet<String>()) }

    fun toast(msg: String) {
        scope.launch {
            snackbar.currentSnackbarData?.dismiss()
            snackbar.showSnackbar(msg, duration = SnackbarDuration.Short)
        }
    }

    fun sendPrompt() {
        val text = draft.trim()
        if (text.isEmpty() || sending) return
        sending = true
        feedbackText = ""
        feedbackError = false
        scope.launch {
            try {
                val queued = repo.prompt(sessionId, text)
                if (draft.trim() == text) draft = ""
                feedbackText = if (queued) "Queued for the next turn." else "Sent to Claude."
                feedbackError = false
                refreshTick += 1
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                // Draft stays in the field, so a failed send is never lost.
                feedbackText = promptErrorText(e)
                feedbackError = true
            } finally {
                sending = false
            }
        }
    }

    fun removeQueued(qid: String) {
        if (removingQueuedId != null) return
        removingQueuedId = qid
        scope.launch {
            try {
                repo.deleteQueued(sessionId, qid)
                removedQueueIds = removedQueueIds + qid
                refreshTick += 1
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                if (e is ApiException && e.code == 404) {
                    removedQueueIds = removedQueueIds + qid
                    refreshTick += 1
                } else {
                    toast(queueErrorText(e))
                }
            } finally {
                removingQueuedId = null
            }
        }
    }

    LaunchedEffect(
        sessionId,
        loadAttempt,
        refreshTick,
        live?.status,
        live?.pending,
        live?.queue,
        live?.lastActivity,
        live?.activity?.size,
    ) {
        try {
            detail = repo.session(sessionId)
            loadError = null
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            if (detail == null) loadError = loadErrorText(e)
        }
    }

    val s = mergeSession(detail, live, sessionId)
    val copyText: (String) -> Unit = { text -> clipboard.setText(AnnotatedString(text)) }

    Scaffold(
        modifier = Modifier.fillMaxSize(),
        containerColor = Color.Transparent,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        snackbarHost = {
            SnackbarHost(snackbar, modifier = Modifier.padding(horizontal = Gutter)) { data ->
                GlassSurface(
                    shape = RoundedCornerShape(16.dp),
                    dark = true,
                    contentPadding = PaddingValues(horizontal = CardPad, vertical = 12.dp),
                    modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                ) {
                    Text(data.visuals.message, color = GlassText, fontSize = 13.sp, lineHeight = 18.sp)
                }
            }
        },
        topBar = {
            Box(Modifier.fillMaxWidth()) {
                HeaderScrim(Modifier.matchParentSize())
                Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                    PullDownNotch(pull = pull, scope = scope, onBack = onBack, maxPull = maxPull, reduced = reduced)
                    Box(
                        Modifier.fillMaxWidth().padding(horizontal = Gutter, vertical = 4.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Row(
                            Modifier.widthIn(max = ContentMaxWidth).fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(Modifier.weight(1f)) {
                                val title = s?.title?.ifBlank { s.project }.orEmpty().ifBlank { sessionId.take(8) }
                                Text(
                                    title,
                                    fontSize = 18.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = GlassText,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                val path = prettyPath(s?.cwd.orEmpty()).ifBlank { s?.project.orEmpty() }
                                if (path.isNotBlank()) {
                                    Text(
                                        path,
                                        fontSize = 11.sp,
                                        fontFamily = FontFamily.Monospace,
                                        color = GlassMuted,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                            val status = s?.status
                            if (status != null) {
                                val tint = sessionStatusColor(status)
                                Spacer(Modifier.width(8.dp))
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    PulsingDot(tint, pulse = status == "working" || status == "waiting", animated = true)
                                    Spacer(Modifier.width(8.dp))
                                    Text(sessionStatusLabel(status), fontSize = 12.sp, color = tint, maxLines = 1)
                                }
                            }
                        }
                    }
                }
            }
        },
        bottomBar = {
            MinimalPromptBar(
                enabled = s != null,
                draft = draft,
                sending = sending,
                onDraft = {
                    if (!sending) {
                        draft = it
                        if (feedbackText.isNotEmpty() || feedbackError) {
                            feedbackText = ""
                            feedbackError = false
                        }
                    }
                },
                onSend = { sendPrompt() },
                queue = s?.queue.orEmpty()?.filter { it.id !in removedQueueIds }.orEmpty(),
                removingQueuedId = removingQueuedId,
                onRemoveQueued = { removeQueued(it) },
                feedbackText = feedbackText,
                feedbackError = feedbackError,
            )
        },
    ) { pad ->
        Box(
            Modifier.fillMaxSize().padding(pad),
            contentAlignment = Alignment.TopCenter,
        ) {
            val session = s
            if (session == null) {
                Box(
                    Modifier.fillMaxSize().padding(horizontal = Gutter, vertical = 24.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    if (loadError != null) {
                        GlassStateView(
                            title = "Couldn't load session",
                            body = loadError.orEmpty(),
                            modifier = Modifier.widthIn(max = 360.dp).fillMaxWidth(),
                            dotColor = GlassDanger,
                            animateDot = false,
                            actionLabel = "Retry",
                            onAction = {
                                loadError = null
                                loadAttempt += 1
                            },
                        )
                    } else {
                        GlassStateView(
                            title = "Loading session…",
                            body = "Reading activity from your Mac.",
                            modifier = Modifier.widthIn(max = 360.dp).fillMaxWidth(),
                            dotColor = GlassAccent,
                        )
                    }
                }
                return@Scaffold
            }

            val acts = session.activity
            val keys = remember(acts) { activityKeys(acts) }
            val grouped = remember(acts) { promptGroups(acts) }
            val pending = visiblePending(session.pending).filter { it.id !in resolvedActionIds }
            val stackedStats = LocalConfiguration.current.screenWidthDp < 340 ||
                LocalDensity.current.fontScale >= 1.3f
            val itemFadeIn: FiniteAnimationSpec<Float> =
                if (reduced) tween(GlassQuickMs, easing = GlassEase) else tween(GlassStandardMs, easing = GlassEase)
            val itemFadeOut: FiniteAnimationSpec<Float> =
                if (reduced) tween(120, easing = GlassExitEase) else tween(GlassExitMs, easing = GlassExitEase)
            val itemPlacement: FiniteAnimationSpec<IntOffset> =
                if (reduced) snap() else spring(stiffness = 380f, dampingRatio = 0.85f)

            LazyColumn(
                Modifier.fillMaxHeight().widthIn(max = ContentMaxWidth).fillMaxWidth(),
                contentPadding = PaddingValues(horizontal = Gutter, vertical = ItemGap),
                verticalArrangement = Arrangement.spacedBy(ItemGap),
            ) {
                item(key = "info") { MinimalInfoRow(session) }
                item(key = "stats") { MinimalStats(session, stackedStats) }
                items(pending, key = { "pending:${it.id}" }) { p ->
                    MinimalPendingCard(
                        p = p,
                        modifier = Modifier.animateItem(
                            fadeInSpec = itemFadeIn,
                            placementSpec = itemPlacement,
                            fadeOutSpec = itemFadeOut,
                        ),
                        onDecision = { actionId, dec, answers -> repo.decision(sessionId, actionId, dec, answers) },
                        onSettled = { actionId, succeeded ->
                            if (succeeded) resolvedActionIds = resolvedActionIds + actionId
                            refreshTick += 1
                        },
                        onCopy = copyText,
                    )
                }
                item(key = "activity-header") {
                    Text("Activity", fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = GlassText)
                }
                if (acts.isEmpty()) {
                    item(key = "activity-empty") {
                        GlassSurface(
                            shape = RoundedCornerShape(16.dp),
                            contentPadding = PaddingValues(CardPad),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text(
                                "No activity yet. Prompts and steps will appear here.",
                                fontSize = 12.sp,
                                color = GlassMuted,
                                lineHeight = 18.sp,
                            )
                        }
                    }
                } else {
                    for (g in grouped) {
                        val groupKey = if (g.promptIndex >= 0) keys[g.promptIndex] else "earlier"
                        val open = groupKey in openGroups
                        val groupItemKeys = g.items.map { keys[it] }.toSet()
                        val toggleAll = {
                            if (open) {
                                openGroups = openGroups - groupKey
                                if (groupItemKeys.isNotEmpty()) collapsedItems = collapsedItems - groupItemKeys
                            } else {
                                openGroups = openGroups + groupKey
                            }
                        }
                        if (g.promptIndex >= 0) {
                            item(key = "prompt:$groupKey") {
                                MinimalUserBubble(
                                    text = acts[g.promptIndex].text,
                                    hasGroup = g.items.isNotEmpty(),
                                    allExpanded = open,
                                    onToggleGroup = toggleAll,
                                    modifier = Modifier.animateItem(
                                        fadeInSpec = itemFadeIn,
                                        placementSpec = itemPlacement,
                                        fadeOutSpec = itemFadeOut,
                                    ),
                                )
                            }
                        } else if (g.items.isNotEmpty()) {
                            item(key = "earlier") {
                                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                    Text(
                                        "Earlier",
                                        fontSize = 12.sp,
                                        color = GlassMuted,
                                        modifier = Modifier.weight(1f),
                                    )
                                    GlassTextButton(
                                        if (open) "Collapse all" else "Expand all",
                                        toggleAll,
                                        color = GlassAccent,
                                        contentDescription = if (open) "Collapse earlier steps" else "Expand earlier steps",
                                    )
                                }
                            }
                        }
                        if (open) {
                            itemsIndexed(g.items, key = { _, idx -> "act:${keys[idx]}" }) { pos, idx ->
                                val itemKey = keys[idx]
                                MinimalActivityRow(
                                    a = acts[idx],
                                    expanded = itemKey !in collapsedItems,
                                    onToggle = {
                                        collapsedItems = if (itemKey in collapsedItems) {
                                            collapsedItems - itemKey
                                        } else {
                                            collapsedItems + itemKey
                                        }
                                    },
                                    indexInGroup = pos,
                                    reduced = reduced,
                                    onCopy = { copyText(acts[idx].text) },
                                    modifier = Modifier.animateItem(
                                        fadeInSpec = itemFadeIn,
                                        placementSpec = itemPlacement,
                                        fadeOutSpec = itemFadeOut,
                                    ),
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PullDownNotch(
    pull: Animatable<Float, AnimationVector1D>,
    scope: kotlinx.coroutines.CoroutineScope,
    onBack: () -> Unit,
    maxPull: Float = Float.MAX_VALUE,
    reduced: Boolean = false,
) {
    val density = LocalDensity.current
    val threshold = with(density) { 72.dp.toPx() }
    val src = remember { MutableInteractionSource() }
    val focused by src.collectIsFocusedAsState()
    val latestOnBack by rememberUpdatedState(onBack)
    val latestReduced by rememberUpdatedState(reduced)
    val latestMaxPull by rememberUpdatedState(maxPull)
    val shape = RoundedCornerShape(12.dp)
    Box(
        Modifier
            .padding(top = 2.dp)
            .size(width = 120.dp, height = 48.dp)
            .clip(shape)
            .then(if (focused) Modifier.border(2.dp, GlassAccent, shape) else Modifier)
            .clickable(
                interactionSource = src,
                indication = null,
                role = Role.Button,
                onClickLabel = "Close session",
                onClick = { latestOnBack() },
            )
            .semantics { contentDescription = "Close session" }
            .pointerInput(Unit) {
                var startMs = 0L
                var startValue = 0f
                detectVerticalDragGestures(
                    onDragStart = {
                        startMs = SystemClock.uptimeMillis()
                        startValue = pull.value
                    },
                    onDragEnd = {
                        val elapsed = (SystemClock.uptimeMillis() - startMs).coerceAtLeast(1L)
                        val velocity = (pull.value - startValue) / elapsed
                        scope.launch {
                            if (pull.value > threshold || velocity > 0.6f) {
                                latestOnBack()
                            } else if (latestReduced) {
                                pull.snapTo(0f)
                            } else {
                                pull.animateTo(0f, springAnim(dampingRatio = 0.72f, stiffness = 520f))
                            }
                        }
                    },
                    onDragCancel = {
                        scope.launch {
                            if (latestReduced) pull.snapTo(0f) else pull.animateTo(0f, springAnim(dampingRatio = 0.8f, stiffness = 400f))
                        }
                    },
                ) { change, amount ->
                    change.consume()
                    val next = (pull.value + amount).coerceIn(0f, latestMaxPull.coerceAtLeast(1f))
                    scope.launch(start = CoroutineStart.UNDISPATCHED) { pull.snapTo(next) }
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
private fun MinimalCard(
    modifier: Modifier = Modifier,
    strong: Boolean = false,
    dark: Boolean = false,
    content: @Composable ColumnScope.() -> Unit,
) {
    GlassSurface(
        shape = RoundedCornerShape(22.dp),
        strong = strong,
        dark = dark,
        contentPadding = PaddingValues(CardPad),
        modifier = modifier.fillMaxWidth(),
    ) {
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(ItemGap), content = content)
    }
}

@Composable
private fun MinimalInfoRow(s: Session) {
    val active = s.status == "working" || s.status == "waiting"
    val turnAnchor = parseIso(s.turnStartedAt)
    val startedAnchor = parseIso(s.startedAt)
    FlowRow(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        InfoMetric("Turn") {
            when {
                active && turnAnchor != null -> ElapsedText(turnAnchor, fontSize = 12.sp, color = GlassText.copy(alpha = 0.9f))
                turnAnchor != null -> {
                    val clock = formatClock(s.turnStartedAt).take(5)
                    Text(
                        if (clock.isNotBlank()) "Last prompt $clock" else "—",
                        fontSize = 12.sp,
                        color = GlassText.copy(alpha = 0.9f),
                        style = GlassTabularNums,
                        maxLines = 1,
                    )
                }
                else -> Text("—", fontSize = 12.sp, color = GlassMuted, maxLines = 1)
            }
        }
        InfoMetric("Session") {
            if (startedAnchor != null) {
                ElapsedText(startedAnchor, fontSize = 12.sp, color = GlassText.copy(alpha = 0.9f))
            } else {
                Text("—", fontSize = 12.sp, color = GlassMuted, maxLines = 1)
            }
        }
    }
}

@Composable
private fun InfoMetric(label: String, value: @Composable () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text("$label ", fontSize = 11.sp, color = GlassMuted, maxLines = 1)
        value()
    }
}

@Composable
private fun MinimalStats(s: Session, stacked: Boolean) {
    MinimalCard(dark = true) {
        val stats = listOf(
            Triple("Input", compact(s.usage.input), "Input tokens"),
            Triple("Output", compact(s.usage.output), "Output tokens"),
            Triple("Cache R", compact(s.usage.cacheRead), "Cache read tokens"),
            Triple("Cache W", compact(s.usage.cacheWrite), "Cache write tokens"),
        )
        if (stacked) {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                for (row in stats.chunked(2)) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        for ((label, value, semanticLabel) in row) {
                            StatCell(label, value, semanticLabel, Modifier.weight(1f))
                        }
                    }
                }
            }
        } else {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                for ((label, value, semanticLabel) in stats) {
                    StatCell(label, value, semanticLabel, Modifier.weight(1f))
                }
            }
        }
        Box(Modifier.fillMaxWidth().height(1.dp).background(GlassDivider))
        val window = s.context.window
        if (window != null && window > 0) {
            val frac = (s.context.tokens.toFloat() / window).coerceIn(0f, 1f)
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                LiquidProgress(
                    frac,
                    Modifier.fillMaxWidth().semantics {
                        contentDescription = "Context fill"
                        progressBarRangeInfo = ProgressBarRangeInfo(frac, 0f..1f)
                    },
                )
                Text(
                    "Context ${compact(s.context.tokens)} / ${compact(window)} · ${(frac * 100).toInt()}%",
                    fontSize = 11.sp,
                    color = GlassMuted,
                    style = GlassTabularNums,
                )
            }
        } else {
            Column {
                Text(
                    "Context ${compact(s.context.tokens)} tokens",
                    fontSize = 11.sp,
                    color = GlassMuted,
                    style = GlassTabularNums,
                )
            }
        }
    }
}

@Composable
private fun StatCell(label: String, value: String, semanticLabel: String, modifier: Modifier = Modifier) {
    Column(
        modifier.semantics(mergeDescendants = true) { contentDescription = "$semanticLabel $value" },
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            value,
            fontSize = 14.sp,
            fontWeight = FontWeight.SemiBold,
            color = GlassText,
            style = GlassTabularNums,
            maxLines = 1,
        )
        Text(label, fontSize = 11.sp, color = GlassMuted, maxLines = 1)
    }
}

@Composable
private fun rememberExpiryState(expiresAt: String): Boolean {
    val end = remember(expiresAt) { parseIso(expiresAt) }
    var expired by remember(expiresAt) { mutableStateOf(end != null && System.currentTimeMillis() >= end) }
    LaunchedEffect(expiresAt) {
        if (end == null) return@LaunchedEffect
        expired = System.currentTimeMillis() >= end
        if (!expired) {
            val wait = end - System.currentTimeMillis()
            if (wait > 0) delay(wait)
            expired = true
        }
    }
    return expired
}

@Composable
private fun ExpiryText(expiresAt: String) {
    val end = remember(expiresAt) { parseIso(expiresAt) } ?: return
    var now by remember(expiresAt) { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(expiresAt) {
        while (true) {
            val current = System.currentTimeMillis()
            now = current
            if (current >= end) break
            delay(minOf(1000L, (end - current).coerceAtLeast(1L)))
        }
    }
    val remaining = ((end - now) / 1000).coerceAtLeast(0)
    Text(
        if (remaining > 0) "Expires in ${remaining}s" else "Expired",
        fontSize = 11.sp,
        color = if (remaining <= 10) GlassDanger else GlassMuted,
        style = GlassTabularNums,
    )
}

@Composable
private fun MinimalPendingCard(
    p: Pending,
    modifier: Modifier = Modifier,
    onDecision: suspend (String, String?, Map<String, String>?) -> Unit,
    onSettled: (String, Boolean) -> Unit,
    onCopy: (String) -> Unit,
) {
    val expired = rememberExpiryState(p.expiresAt)
    if (p.kind == "permission") {
        MinimalPermissionCard(p, expired, modifier, onDecision, onSettled, onCopy)
    } else {
        MinimalQuestionCard(p, expired, modifier, onDecision, onSettled)
    }
}

@Composable
private fun MinimalPermissionCard(
    p: Pending,
    expired: Boolean,
    modifier: Modifier,
    onDecision: suspend (String, String?, Map<String, String>?) -> Unit,
    onSettled: (String, Boolean) -> Unit,
    onCopy: (String) -> Unit,
) {
    val scope = rememberCoroutineScope()
    var busyChoice by remember(p.id) { mutableStateOf("") }
    var decisionError by remember(p.id) { mutableStateOf("") }
    var showAll by rememberSaveable(p.id) { mutableStateOf(false) }
    val pretty = remember(p.toolInput) {
        val el = p.toolInput
        if (el == null || el is JsonNull) "" else runCatching {
            PrettyJson.encodeToString(JsonElement.serializer(), el)
        }.getOrDefault(el.toString())
    }
    val truncated = pretty.length > ToolPreviewLimit
    val shown = if (showAll || !truncated) pretty else pretty.take(ToolPreviewLimit)
    val canAct = !expired && busyChoice.isEmpty()

    fun decide(choice: String, decision: String) {
        if (!canAct) return
        busyChoice = choice
        decisionError = ""
        scope.launch {
            try {
                onDecision(p.id, decision, null)
                onSettled(p.id, true)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                busyChoice = ""
                decisionError = decisionErrorText(e)
                onSettled(p.id, false)
            }
        }
    }

    MinimalCard(strong = true, modifier = modifier) {
        Text(
            "Permission requested · ${p.toolName ?: "tool"}",
            fontSize = 16.sp,
            fontWeight = FontWeight.SemiBold,
            color = GlassDanger,
            lineHeight = 22.sp,
        )
        if (pretty.isNotEmpty()) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Box(Modifier.fillMaxWidth().heightIn(max = 220.dp).verticalScroll(rememberScrollState())) {
                    SelectionContainer {
                        Text(
                            shown,
                            fontSize = 12.sp,
                            fontFamily = FontFamily.Monospace,
                            color = GlassText,
                            lineHeight = 18.sp,
                        )
                    }
                }
                if (truncated) {
                    Text(
                        if (showAll) "Showing all ${pretty.length} characters" else "Showing ${shown.length} of ${pretty.length} characters",
                        fontSize = 11.sp,
                        color = GlassMuted,
                        style = GlassTabularNums,
                    )
                }
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    GlassTextButton("Copy JSON", { onCopy(pretty) }, color = GlassAccent, contentDescription = "Copy tool input")
                    if (truncated) {
                        GlassTextButton(
                            if (showAll) "Show less" else "Show all",
                            { showAll = !showAll },
                            color = GlassAccent,
                        )
                    }
                }
            }
        }
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            GlassButton(
                text = if (busyChoice == "allow") "Approving…" else "Approve",
                onClick = { decide("allow", "allow") },
                enabled = canAct,
                style = GlassButtonStyle.Primary,
            )
            GlassButton(
                text = if (busyChoice == "deny") "Denying…" else "Deny",
                onClick = { decide("deny", "deny") },
                enabled = canAct,
                style = GlassButtonStyle.Danger,
            )
        }
        if (decisionError.isNotBlank()) {
            Text(
                decisionError,
                color = GlassDanger,
                fontSize = 12.sp,
                lineHeight = 17.sp,
                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
            )
        }
        if (parseIso(p.expiresAt) != null) ExpiryText(p.expiresAt)
    }
}

@Composable
private fun MinimalQuestionCard(
    p: Pending,
    expired: Boolean,
    modifier: Modifier,
    onDecision: suspend (String, String?, Map<String, String>?) -> Unit,
    onSettled: (String, Boolean) -> Unit,
) {
    val scope = rememberCoroutineScope()
    var picks by remember(p.id) { mutableStateOf<Map<String, Set<String>>>(emptyMap()) }
    var other by remember(p.id) { mutableStateOf<Map<String, String>>(emptyMap()) }
    var busyChoice by remember(p.id) { mutableStateOf("") }
    var decisionError by remember(p.id) { mutableStateOf("") }
    val canInteract = !expired && busyChoice.isEmpty()
    val canSend = canInteract && canSubmit(p.questions, picks, other)

    fun submit() {
        if (!canSend) return
        busyChoice = "submit"
        decisionError = ""
        val answers = buildAnswers(p.questions, picks, other)
        scope.launch {
            try {
                onDecision(p.id, null, answers)
                onSettled(p.id, true)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                busyChoice = ""
                decisionError = decisionErrorText(e)
                onSettled(p.id, false)
            }
        }
    }

    MinimalCard(strong = true, modifier = modifier) {
        Text("Question", fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = GlassAccent2)
        for (q in p.questions) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (q.header.isNotBlank()) Text(q.header, fontSize = 11.sp, color = GlassMuted)
                Text(q.question, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = GlassText, lineHeight = 20.sp)
                if (q.options.isNotEmpty()) {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        for (opt in q.options) {
                            MinimalOptionRow(
                                opt = opt,
                                multi = q.multiSelect,
                                selected = opt.label in picks[q.question].orEmpty(),
                                enabled = canInteract,
                                onToggle = { nowSelected ->
                                    if (canInteract) {
                                        if (q.multiSelect) {
                                            val cur = picks[q.question].orEmpty()
                                            val next = if (nowSelected) cur + opt.label else cur - opt.label
                                            picks = picks + (q.question to next)
                                        } else {
                                            picks = picks + (q.question to setOf(opt.label))
                                        }
                                        other = other - q.question
                                    }
                                },
                            )
                        }
                    }
                }
                OutlinedTextField(
                    value = other[q.question].orEmpty(),
                    onValueChange = {
                        if (canInteract) {
                            other = other + (q.question to it)
                            if (it.isNotBlank()) picks = picks - q.question
                        }
                    },
                    label = { Text(if (p.questions.size > 1) "Other answer" else "Other", fontSize = 12.sp) },
                    placeholder = { Text("Type an answer", fontSize = 12.sp, color = GlassMuted) },
                    enabled = canInteract,
                    maxLines = 3,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.fillMaxWidth(),
                    colors = glassFieldColors(),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                )
            }
        }
        GlassButton(
            text = if (busyChoice == "submit") "Submitting…" else "Submit",
            onClick = { submit() },
            enabled = canSend,
            style = GlassButtonStyle.Primary,
        )
        if (decisionError.isNotBlank()) {
            Text(
                decisionError,
                color = GlassDanger,
                fontSize = 12.sp,
                lineHeight = 17.sp,
                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
            )
        }
        if (parseIso(p.expiresAt) != null) ExpiryText(p.expiresAt)
    }
}

@Composable
private fun MinimalOptionRow(
    opt: Option,
    multi: Boolean,
    selected: Boolean,
    enabled: Boolean,
    onToggle: (Boolean) -> Unit,
) {
    val reduced = rememberReducedMotion()
    val src = remember { MutableInteractionSource() }
    val pressed by src.collectIsPressedAsState()
    val focused by src.collectIsFocusedAsState()
    val shape = RoundedCornerShape(12.dp)
    val bg by animateColorAsState(
        targetValue = when {
            selected -> Color.White.copy(alpha = 0.10f)
            pressed && enabled -> Color.White.copy(alpha = 0.06f)
            else -> Color.Transparent
        },
        animationSpec = tween(if (reduced) 0 else GlassQuickMs, easing = GlassEase),
        label = "optionBg",
    )
    val interaction = if (multi) {
        Modifier.toggleable(
            value = selected,
            enabled = enabled,
            role = Role.Checkbox,
            interactionSource = src,
            indication = null,
            onValueChange = onToggle,
        )
    } else {
        Modifier.selectable(
            selected = selected,
            enabled = enabled,
            role = Role.RadioButton,
            interactionSource = src,
            indication = null,
            onClick = { onToggle(true) },
        )
    }
    val controlSemantics = Modifier.clearAndSetSemantics {}
    Row(
        Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 48.dp)
            .clip(shape)
            .background(bg, shape)
            .then(if (focused && enabled) Modifier.border(2.dp, GlassAccent, shape) else Modifier)
            .then(interaction)
            .padding(horizontal = 4.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (multi) {
            Checkbox(
                checked = selected,
                onCheckedChange = null,
                enabled = enabled,
                modifier = controlSemantics,
                colors = CheckboxDefaults.colors(
                    checkedColor = GlassAccent,
                    uncheckedColor = GlassMuted,
                    checkmarkColor = GlassOnAccent,
                    disabledCheckedColor = GlassAccent.copy(alpha = 0.35f),
                    disabledUncheckedColor = GlassMuted.copy(alpha = 0.35f),
                ),
            )
        } else {
            RadioButton(
                selected = selected,
                onClick = null,
                enabled = enabled,
                modifier = controlSemantics,
                colors = RadioButtonDefaults.colors(
                    selectedColor = GlassAccent,
                    unselectedColor = GlassMuted,
                    disabledSelectedColor = GlassAccent.copy(alpha = 0.35f),
                    disabledUnselectedColor = GlassMuted.copy(alpha = 0.35f),
                ),
            )
        }
        Column(Modifier.weight(1f).padding(start = 4.dp)) {
            Text(
                opt.label,
                fontSize = 13.sp,
                color = if (enabled) GlassText else GlassText.copy(alpha = 0.55f),
                lineHeight = 18.sp,
            )
            if (opt.description.isNotBlank()) {
                Text(
                    opt.description,
                    fontSize = 12.sp,
                    color = if (enabled) GlassMuted else GlassMuted.copy(alpha = 0.55f),
                    lineHeight = 17.sp,
                )
            }
        }
    }
}

@Composable
private fun MinimalUserBubble(
    text: String,
    hasGroup: Boolean,
    allExpanded: Boolean,
    onToggleGroup: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier.fillMaxWidth(), horizontalAlignment = Alignment.End) {
        Text("You", fontSize = 11.sp, color = GlassMuted, modifier = Modifier.padding(end = 4.dp, bottom = 4.dp))
        GlassSurface(
            shape = RoundedCornerShape(18.dp),
            strong = true,
            bright = true,
            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
            modifier = Modifier.widthIn(max = 340.dp),
        ) {
            SelectionContainer {
                Text(text, fontSize = 13.sp, color = GlassText, lineHeight = 19.sp)
            }
        }
        if (hasGroup) {
            GlassTextButton(
                if (allExpanded) "Collapse all" else "Expand all",
                onToggleGroup,
                contentDescription = if (allExpanded) "Collapse steps for this prompt" else "Expand steps for this prompt",
            )
        }
    }
}

@Composable
private fun MinimalActivityRow(
    a: Activity,
    expanded: Boolean,
    onToggle: () -> Unit,
    reduced: Boolean,
    onCopy: () -> Unit,
    modifier: Modifier = Modifier,
    indexInGroup: Int = 0,
) {
    val isMono = a.kind == "tool" || a.kind == "result"
    val labelColor = if (a.kind == "result" && a.error) GlassDanger else GlassMuted
    val chevron by animateFloatAsState(
        targetValue = if (expanded) 90f else 0f,
        animationSpec = if (reduced) snap() else spring(dampingRatio = 0.7f, stiffness = 520f),
        label = "chevron",
    )
    var shown by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { shown = true }
    val delayMs = if (reduced) 0 else minOf(indexInGroup * 28, 220)
    AnimatedVisibility(
        visible = shown,
        enter = if (reduced) {
            fadeIn(tween(GlassQuickMs, easing = GlassEase))
        } else {
            fadeIn(tween(220, delayMillis = delayMs, easing = GlassEase)) +
                expandVertically(
                    animationSpec = spring(dampingRatio = 0.8f, stiffness = 380f),
                    expandFrom = Alignment.Top,
                )
        },
    ) {
        GlassSurface(
            shape = RoundedCornerShape(16.dp),
            contentPadding = PaddingValues(CardPad),
            onClick = onToggle,
            onClickLabel = if (expanded) "Collapse details" else "Expand details",
            modifier = modifier
                .fillMaxWidth()
                .defaultMinSize(minHeight = 48.dp)
                .semantics { stateDescription = if (expanded) "Expanded" else "Collapsed" },
        ) {
            Column(Modifier.fillMaxWidth()) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(activityLabel(a), fontSize = 11.sp, color = labelColor, maxLines = 1, fontWeight = FontWeight.Medium)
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
                    } else {
                        Spacer(Modifier.weight(1f))
                    }
                    Spacer(Modifier.width(8.dp))
                    Text(
                        "▸",
                        fontSize = 12.sp,
                        color = GlassMuted,
                        modifier = Modifier.rotate(chevron).clearAndSetSemantics {},
                    )
                }
                AnimatedVisibility(
                    visible = expanded,
                    enter = if (reduced) {
                        fadeIn(tween(GlassQuickMs, easing = GlassEase))
                    } else {
                        fadeIn(tween(220, easing = GlassEase)) + expandVertically(tween(220, easing = GlassEase))
                    },
                    exit = if (reduced) {
                        fadeOut(tween(100, easing = GlassExitEase))
                    } else {
                        fadeOut(tween(GlassExitMs, easing = GlassExitEase)) +
                            shrinkVertically(tween(GlassExitMs, easing = GlassExitEase))
                    },
                ) {
                    Column(Modifier.padding(top = ItemGap), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            a.text,
                            fontSize = 12.sp,
                            fontFamily = if (isMono) FontFamily.Monospace else FontFamily.Default,
                            fontStyle = if (a.kind == "thought") FontStyle.Italic else FontStyle.Normal,
                            color = GlassText,
                            lineHeight = 18.sp,
                        )
                        GlassTextButton(
                            "Copy",
                            onCopy,
                            color = GlassAccent,
                            contentDescription = "Copy ${activityLabel(a)} text",
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun MinimalPromptBar(
    enabled: Boolean,
    draft: String,
    sending: Boolean,
    onDraft: (String) -> Unit,
    onSend: () -> Unit,
    queue: List<QueuedPrompt>,
    removingQueuedId: String?,
    onRemoveQueued: (String) -> Unit,
    feedbackText: String,
    feedbackError: Boolean,
) {
    val reduced = rememberReducedMotion()
    val canSend = enabled && draft.isNotBlank() && !sending
    val sendFactor by animateFloatAsState(
        targetValue = if (canSend) 1f else 0f,
        animationSpec = if (reduced) snap() else tween(GlassQuickMs, easing = GlassEase),
        label = "sendEnabled",
    )
    val displayMessage = when {
        sending -> "Sending…"
        feedbackText.isNotEmpty() -> feedbackText
        else -> "Sends run as a new turn and open a live log in Terminal on your Mac."
    }
    val messageColor = when {
        sending -> GlassMuted
        feedbackError -> GlassDanger
        feedbackText.isNotEmpty() -> GlassAccent
        else -> GlassMuted
    }
    GlassSurface(
        shape = RoundedCornerShape(topStart = 22.dp, topEnd = 22.dp),
        dark = true,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            Column(
                Modifier
                    .widthIn(max = ContentMaxWidth)
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .imePadding()
                    .padding(horizontal = Gutter, vertical = ItemGap),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (queue.isNotEmpty()) {
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text("Queued (${queue.size})", fontSize = 11.sp, color = GlassMuted)
                        Column(
                            Modifier.fillMaxWidth().heightIn(max = 124.dp).verticalScroll(rememberScrollState()),
                            verticalArrangement = Arrangement.spacedBy(2.dp),
                        ) {
                            queue.forEachIndexed { idx, q ->
                                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                    Text(
                                        q.text,
                                        modifier = Modifier.weight(1f),
                                        fontFamily = FontFamily.Monospace,
                                        fontSize = 11.sp,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                        color = GlassText,
                                        lineHeight = 16.sp,
                                    )
                                    GlassTextButton(
                                        "✕",
                                        { onRemoveQueued(q.id) },
                                        enabled = removingQueuedId == null,
                                        contentDescription = if (removingQueuedId == q.id) {
                                            "Removing queued prompt"
                                        } else {
                                            "Remove queued prompt ${idx + 1} of ${queue.size}"
                                        },
                                    )
                                }
                            }
                        }
                    }
                }
                Row(
                    Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.Bottom,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    OutlinedTextField(
                        value = draft,
                        onValueChange = onDraft,
                        modifier = Modifier.weight(1f),
                        enabled = enabled,
                        readOnly = sending,
                        placeholder = { Text("Prompt Claude…", fontSize = 13.sp, color = GlassMuted) },
                        maxLines = 4,
                        shape = RoundedCornerShape(16.dp),
                        colors = glassFieldColors(),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                        keyboardActions = KeyboardActions(onSend = { if (canSend) onSend() }),
                    )
                    GlassButton(
                        text = if (sending) "Sending…" else "Send",
                        onClick = onSend,
                        enabled = canSend,
                        style = GlassButtonStyle.Primary,
                        modifier = Modifier.graphicsLayer {
                            val scaleFactor = 0.96f + 0.04f * sendFactor
                            scaleX = scaleFactor
                            scaleY = scaleFactor
                            alpha = 0.86f + 0.14f * sendFactor
                        },
                    )
                }
                Crossfade(
                    targetState = displayMessage,
                    animationSpec = tween(if (reduced) 100 else 160, easing = GlassEase),
                    label = "feedback",
                ) { msg ->
                    Text(
                        msg,
                        fontSize = 12.sp,
                        color = messageColor,
                        lineHeight = 17.sp,
                        modifier = Modifier.semantics {
                            if (sending || feedbackText.isNotEmpty()) liveRegion = LiveRegionMode.Polite
                        },
                    )
                }
            }
        }
    }
}
