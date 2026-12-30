@file:OptIn(
    androidx.compose.foundation.layout.ExperimentalLayoutApi::class,
    androidx.compose.material3.ExperimentalMaterial3Api::class,
)

package com.henry.claudepulse.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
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
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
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
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.henry.claudepulse.ActionViewModel
import com.henry.claudepulse.Activity
import com.henry.claudepulse.ApiException
import com.henry.claudepulse.Option
import com.henry.claudepulse.Pending
import com.henry.claudepulse.QueuedPrompt
import com.henry.claudepulse.R
import com.henry.claudepulse.Repository
import com.henry.claudepulse.Session
import com.henry.claudepulse.buildAnswersByIndex
import com.henry.claudepulse.canSubmitByIndex
import com.henry.claudepulse.decisionKey
import com.henry.claudepulse.loadErrorText
import com.henry.claudepulse.mergeSession
import com.henry.claudepulse.queueErrorText
import com.henry.claudepulse.sessionTitle
import com.henry.claudepulse.visiblePending
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull

private const val MaxSavedDraftChars = 8_000
private val PrettyJson = Json { prettyPrint = true }
private val StringSetSaver = Saver<Set<String>, ArrayList<String>>(
    save = { ArrayList(it) },
    restore = { it.toSet() },
)
// Large prompts are intentionally not written to saved instance state (TransactionTooLargeException guard).
private val DraftSaver = Saver<String, String>(
    save = { if (it.length <= MaxSavedDraftChars) it else null },
    restore = { it },
)

private data class QuestionDraft(
    val picks: Map<Int, Set<Int>> = emptyMap(),
    val other: Map<Int, String> = emptyMap(),
)

private val QuestionDraftSaver = Saver<QuestionDraft, ArrayList<String>>(
    save = { draft ->
        val out = ArrayList<String>()
        for ((qi, sel) in draft.picks) {
            if (sel.isNotEmpty()) out.add("p:$qi:${sel.sorted().joinToString(",")}")
        }
        for ((qi, txt) in draft.other) {
            if (txt.isNotEmpty()) out.add("o:$qi:$txt")
        }
        if (out.sumOf { it.length } > MaxSavedDraftChars) null else out
    },
    restore = { list ->
        var picks = emptyMap<Int, Set<Int>>()
        var other = emptyMap<Int, String>()
        for (line in list) {
            val parts = line.split(":", limit = 3)
            if (parts.size < 3) continue
            val qi = parts[1].toIntOrNull() ?: continue
            when (parts[0]) {
                "p" -> picks = picks + (qi to parts[2].split(",").mapNotNull { it.toIntOrNull() }.toSet())
                "o" -> other = other + (qi to parts[2])
            }
        }
        QuestionDraft(picks, other)
    },
)

@Composable
fun MinimalSessionScreen(
    sessionId: String,
    live: Session?,
    repo: Repository,
    actions: ActionViewModel,
    connection: String,
    onBack: () -> Unit,
    pull: Animatable<Float, AnimationVector1D>,
    maxPull: Float = Float.MAX_VALUE,
    onBackWithVelocity: ((Float) -> Unit)? = null,
) {
    val reduced = rememberReducedMotion()
    val sessionHeaderHeight = adaptiveHeaderHeight(PullNotchHeight + HeaderHeight)
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }
    val clipboard = LocalClipboardManager.current
    val focusManager = LocalFocusManager.current
    val haptic = LocalHapticFeedback.current
    val sheetFocusRequester = remember { FocusRequester() }
    val listState = rememberLazyListState()
    val liveConnection = connection == "live"
    val decisionInFlight by actions.decisionInFlight.collectAsStateWithLifecycle()
    val decisionErrors by actions.decisionErrors.collectAsStateWithLifecycle()
    val resolvedActions by actions.resolvedActions.collectAsStateWithLifecycle()
    val promptInFlight by actions.promptInFlight.collectAsStateWithLifecycle()
    val promptOutcomes by actions.promptOutcomes.collectAsStateWithLifecycle()
    val revisions by actions.revisions.collectAsStateWithLifecycle()
    val sending = sessionId in promptInFlight
    val revision = revisions[sessionId] ?: 0

    LaunchedEffect(Unit) {
        withFrameNanos { }
        runCatching { sheetFocusRequester.requestFocus() }
    }
    DisposableEffect(Unit) {
        onDispose { focusManager.clearFocus() }
    }

    var detail by remember(sessionId) { mutableStateOf<Session?>(null) }
    var loadError by remember(sessionId) { mutableStateOf<String?>(null) }
    var refreshError by remember(sessionId) { mutableStateOf<String?>(null) }
    var hasLoaded by remember(sessionId) { mutableStateOf(false) }
    var loadAttempt by rememberSaveable(sessionId) { mutableIntStateOf(0) }
    var refreshTick by rememberSaveable(sessionId) { mutableIntStateOf(0) }
    var draft by rememberSaveable(sessionId, stateSaver = DraftSaver) { mutableStateOf("") }
    var feedbackText by rememberSaveable(sessionId) { mutableStateOf("") }
    var feedbackError by rememberSaveable(sessionId) { mutableStateOf(false) }
    var removingQueuedId by remember(sessionId) { mutableStateOf<String?>(null) }
    // Expansion state is keyed by stable activity content identities, not list indices.
    var openGroups by rememberSaveable(sessionId, stateSaver = StringSetSaver) { mutableStateOf(emptySet<String>()) }
    var collapsedItems by rememberSaveable(sessionId, stateSaver = StringSetSaver) { mutableStateOf(emptySet<String>()) }
    var removedQueueIds by rememberSaveable(sessionId, stateSaver = StringSetSaver) { mutableStateOf(emptySet<String>()) }
    // Kept composed briefly after collapse so row exit animations finish symmetrically.
    var closingGroups by remember(sessionId) { mutableStateOf(emptySet<String>()) }
    val closeSequences = remember(sessionId) { mutableMapOf<String, Int>() }

    fun toast(msg: String) {
        scope.launch {
            snackbar.currentSnackbarData?.dismiss()
            snackbar.showSnackbar(msg, duration = SnackbarDuration.Short)
        }
    }

    fun sendPrompt() {
        val text = draft.trim()
        if (text.isEmpty() || sending) return
        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        feedbackText = ""
        feedbackError = false
        actions.sendPrompt(repo, sessionId, text)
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

    // Coalesce streaming updates: wait for a quiet 300ms before refetching the full detail.
    LaunchedEffect(
        sessionId,
        loadAttempt,
        refreshTick,
        revision,
        live?.status,
        live?.lastActivity,
        live?.pending,
        live?.queue,
        live?.activity?.size,
        live?.startedAt,
        live?.turnStartedAt,
    ) {
        if (hasLoaded) delay(300)
        try {
            detail = repo.session(sessionId)
            loadError = null
            refreshError = null
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            val message = loadErrorText(e)
            if (detail == null) loadError = message
            refreshError = message
        }
        hasLoaded = true
    }

    val outcome = promptOutcomes[sessionId]
    LaunchedEffect(outcome) {
        if (outcome != null) {
            if (outcome.error == null) {
                if (draft.trim() == outcome.text) draft = ""
                feedbackText = if (outcome.queued) "Queued for the next turn." else "Sent to Claude."
                feedbackError = false
            } else {
                feedbackText = outcome.error ?: "Couldn't send prompt."
                feedbackError = true
            }
            actions.consumePromptOutcome(sessionId)
        }
    }

    val s = mergeSession(detail, live, sessionId)
    val copyText: (String) -> Unit = { text -> clipboard.setText(AnnotatedString(text)) }
    val density = LocalDensity.current
    val dismissThresholdPx = with(density) { 72.dp.toPx() }
    val dismissVelocityPx = with(density) { 220.dp.toPx() }
    val latestDismissThreshold by rememberUpdatedState(dismissThresholdPx)
    val latestDismissVelocity by rememberUpdatedState(dismissVelocityPx)
    val latestMaxPull by rememberUpdatedState(maxPull)
    val latestReduced by rememberUpdatedState(reduced)
    val latestHaptic by rememberUpdatedState(haptic)
    val currentDismiss = rememberUpdatedState<(Float) -> Unit> { velocity ->
        if (onBackWithVelocity != null) onBackWithVelocity(velocity) else onBack()
    }
    val headerPullModifier = Modifier.pointerInput(Unit) {
        val tracker = VelocityTracker()
        var crossed = false
        detectVerticalDragGestures(
            onDragStart = {
                tracker.resetTracking()
                crossed = false
            },
            onDragEnd = {
                val velocity = tracker.calculateVelocity().y
                scope.launch {
                    if (pull.value > latestDismissThreshold || velocity > latestDismissVelocity) {
                        currentDismiss.value(velocity)
                    } else if (latestReduced) {
                        pull.snapTo(0f)
                    } else {
                        pull.animateTo(0f, GlassSheetSpring)
                    }
                }
            },
            onDragCancel = {
                scope.launch {
                    if (latestReduced) pull.snapTo(0f) else pull.animateTo(0f, GlassSheetSpring)
                }
            },
        ) { change, amount ->
            tracker.addPosition(change.uptimeMillis, change.position)
            change.consume()
            val next = (pull.value + amount).coerceIn(0f, latestMaxPull.coerceAtLeast(1f))
            if (!crossed && next >= latestDismissThreshold) {
                crossed = true
                latestHaptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            } else if (next < latestDismissThreshold) {
                crossed = false
            }
            scope.launch(start = CoroutineStart.UNDISPATCHED) { pull.snapTo(next) }
        }
    }

    GlassScreenScaffold(
        modifier = Modifier
            .fillMaxSize()
            .focusRequester(sheetFocusRequester)
            .focusable()
            .semantics { paneTitle = "Session" },
        headerHeight = PullNotchHeight + HeaderHeight,
        snackbarHost = {
            SnackbarHost(snackbar, modifier = Modifier.padding(horizontal = Gutter)) { data ->
                GlassSurface(
                    shape = RoundedCornerShape(RadiusLg),
                    dark = true,
                    contentPadding = PaddingValues(horizontal = CardPad, vertical = ItemGap),
                    modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                ) {
                    Text(
                        data.visuals.message,
                        style = MaterialTheme.typography.bodyLarge,
                        color = GlassText,
                    )
                }
            }
        },
        header = {
            Column(
                Modifier
                    .fillMaxWidth()
                    .height(sessionHeaderHeight)
                    .then(headerPullModifier),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                PullDownNotch(onBack = onBack)
                GlassHeaderRow {
                    Column(Modifier.weight(1f)) {
                        val title = s?.let {
                            sessionTitle(it.title, it.project, sessionId.take(8).ifBlank { "Session" })
                        } ?: sessionId.take(8).ifBlank { "Session" }
                        Text(
                            title,
                            style = MaterialTheme.typography.titleLarge,
                            color = GlassText,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.semantics { heading() },
                        )
                        val path = sessionPath(s?.cwd, s?.project)
                        if (path.isNotBlank()) {
                            Text(
                                path,
                                style = GlassMonoSmall,
                                color = GlassMuted,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                    val status = s?.status
                    if (status != null) {
                        val tint = if (liveConnection) sessionStatusColor(status) else GlassMuted
                        val pulse = liveConnection && (status == "working" || status == "waiting")
                        Spacer(Modifier.width(RowGap))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            PulsingDot(tint, pulse = pulse, animated = true)
                            Spacer(Modifier.width(RowGap))
                            Text(
                                sessionStatusLabel(status, s?.waitingFor),
                                style = MaterialTheme.typography.labelLarge,
                                color = tint,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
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
                queue = s?.queue.orEmpty().filter { it.id !in removedQueueIds },
                removingQueuedId = removingQueuedId,
                onRemoveQueued = { removeQueued(it) },
                feedbackText = feedbackText,
                feedbackError = feedbackError,
            )
        },
    ) { pad ->
        Box(
            Modifier.fillMaxSize(),
            contentAlignment = Alignment.TopCenter,
        ) {
            val session = s
            if (session == null) {
                Box(
                    Modifier.fillMaxSize()
                        .verticalScroll(rememberScrollState())
                        .padding(top = pad.calculateTopPadding())
                        .padding(horizontal = Gutter, vertical = 24.dp),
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
                                refreshError = null
                                hasLoaded = false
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
                return@GlassScreenScaffold
            }

            val acts = session.activity
            val keys = remember(acts) { activityKeys(acts) }
            val grouped = remember(acts) { promptGroups(acts) }
            val pending = visiblePending(session.pending).filter { decisionKey(sessionId, it.id) !in resolvedActions }
            val pendingKeys = remember(pending) { stableItemKeys("pending", pending.map { it.id }) }
            val itemFadeIn: FiniteAnimationSpec<Float> =
                if (reduced) tween(GlassQuickMs, easing = GlassEase) else tween(GlassStandardMs, easing = GlassEase)
            val itemFadeOut: FiniteAnimationSpec<Float> =
                if (reduced) tween(GlassQuickMs, easing = GlassExitEase) else tween(GlassExitMs, easing = GlassExitEase)

            LazyColumn(
                Modifier.fillMaxHeight().widthIn(max = ContentMaxWidth).fillMaxWidth(),
                state = listState,
                contentPadding = PaddingValues(
                    start = Gutter,
                    end = Gutter,
                    top = pad.calculateTopPadding() + ItemGap,
                    bottom = ItemGap,
                ),
                verticalArrangement = Arrangement.spacedBy(ItemGap),
            ) {
                if (connection != "live" || refreshError != null) {
                    item(key = "session-banner") {
                        SessionConnectionBanner(
                            connection = connection,
                            refreshError = refreshError,
                            onRetry = {
                                refreshError = null
                                hasLoaded = false
                                loadAttempt += 1
                            },
                        )
                    }
                }
                item(key = "info") { MinimalInfoRow(session, liveConnection) }
                item(key = "stats") { MinimalStats(session) }
                itemsIndexed(pending, key = { idx, _ -> pendingKeys[idx] }) { _, p ->
                    val key = decisionKey(sessionId, p.id)
                    MinimalPendingCard(
                        p = p,
                        busyChoice = decisionInFlight[key].orEmpty(),
                        decisionError = decisionErrors[key].orEmpty(),
                        modifier = Modifier.animateItem(
                            fadeInSpec = itemFadeIn,
                            placementSpec = null,
                            fadeOutSpec = itemFadeOut,
                        ),
                        onDecide = { choice, decision, answers ->
                            actions.decide(repo, sessionId, p.id, choice, decision, answers)
                        },
                        onCopy = copyText,
                    )
                }
                item(key = "activity-header") {
                    Text(
                        "Activity",
                        style = MaterialTheme.typography.titleMedium,
                        color = GlassText,
                        modifier = Modifier.semantics { heading() },
                    )
                }
                if (acts.isEmpty()) {
                    item(key = "activity-empty") {
                        GlassSurface(
                            shape = RoundedCornerShape(RadiusLg),
                            contentPadding = PaddingValues(CardPad),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text(
                                "No activity yet. Prompts and steps will appear here.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = GlassMuted,
                            )
                        }
                    }
                } else {
                    for (g in grouped) {
                        val groupKey = if (g.promptIndex >= 0) keys[g.promptIndex] else "earlier"
                        val open = groupKey in openGroups
                        val closing = groupKey in closingGroups
                        val groupItemKeys = g.items.map { keys[it] }.toSet()
                        val toggleAll = {
                            if (open) {
                                openGroups = openGroups - groupKey
                                if (groupItemKeys.isNotEmpty()) {
                                    collapsedItems = collapsedItems - groupItemKeys
                                    closingGroups = closingGroups + groupKey
                                    val sequence = (closeSequences[groupKey] ?: 0) + 1
                                    closeSequences[groupKey] = sequence
                                    val exitDelay = (if (reduced) GlassQuickMs else GlassExitMs).toLong() + 20L
                                    scope.launch {
                                        delay(exitDelay)
                                        if (closeSequences[groupKey] == sequence) {
                                            closingGroups = closingGroups - groupKey
                                        }
                                    }
                                }
                            } else {
                                openGroups = openGroups + groupKey
                                closeSequences[groupKey] = (closeSequences[groupKey] ?: 0) + 1
                                closingGroups = closingGroups - groupKey
                            }
                        }
                        if (g.promptIndex >= 0) {
                            item(key = "prompt:$groupKey") {
                                MinimalUserBubble(
                                    text = acts[g.promptIndex].text,
                                    stateKey = groupKey,
                                    hasGroup = g.items.isNotEmpty(),
                                    allExpanded = open,
                                    onToggleGroup = toggleAll,
                                )
                            }
                        } else if (g.items.isNotEmpty()) {
                            item(key = "earlier") {
                                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                    Text(
                                        "Earlier",
                                        style = MaterialTheme.typography.bodyMedium,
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
                        if (open || closing) {
                            itemsIndexed(g.items, key = { _, idx -> "act:${keys[idx]}" }) { pos, idx ->
                                val itemKey = keys[idx]
                                MinimalActivityRow(
                                    a = acts[idx],
                                    visible = open,
                                    itemKey = itemKey,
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
private fun PullDownNotch(onBack: () -> Unit) {
    val src = remember { MutableInteractionSource() }
    val focused by src.collectIsFocusedAsState()
    val latestOnBack by rememberUpdatedState(onBack)
    val shape = RoundedCornerShape(RadiusMd)
    Box(
        Modifier
            .size(width = 120.dp, height = PullNotchHeight)
            .then(if (focused) Modifier.border(2.dp, GlassAccent, shape) else Modifier)
            .clip(shape)
            .clickable(
                interactionSource = src,
                indication = null,
                role = Role.Button,
                onClick = { latestOnBack() },
            )
            .semantics { contentDescription = "Close session" },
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
private fun SessionConnectionBanner(
    connection: String,
    refreshError: String?,
    onRetry: () -> Unit,
) {
    val offline = isOfflineConnection(connection)
    val title = when {
        connection.startsWith("offline") -> "Offline — showing cached session state"
        connection == "disconnected" -> "Disconnected — showing cached session state"
        connection == "reconnecting" -> "Reconnecting — session state may be stale"
        connection == "connecting" -> "Connecting — session state may be stale"
        connection == "no token" -> "No token — showing cached session state"
        refreshError != null -> "Couldn't refresh session"
        else -> "Session state may be stale"
    }
    val detail = when {
        connection.startsWith("offline") -> {
            val base = offlineReason(connection)
            if (refreshError != null) "$base $refreshError" else "$base Retrying automatically."
        }
        connection == "disconnected" -> "Connection stopped. Open Settings to reconnect."
        connection == "no token" -> "Add your token in Settings to reconnect."
        connection == "reconnecting" || connection == "connecting" -> "Showing the last known state."
        else -> refreshError.orEmpty()
    }
    val danger = offline || refreshError != null
    val color = if (danger) GlassDanger else GlassAccent
    val pulse = connection == "reconnecting" || connection == "connecting"
    GlassSurface(
        shape = RoundedCornerShape(RadiusLg),
        strong = danger,
        contentPadding = PaddingValues(horizontal = CardPad, vertical = ItemGap),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            PulsingDot(color, pulse = pulse, size = 8, animated = true)
            Spacer(Modifier.width(ItemGap))
            Column(Modifier.weight(1f)) {
                Text(
                    title,
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = if (danger) GlassDanger else GlassText,
                )
                if (detail.isNotBlank()) {
                    Text(detail, style = MaterialTheme.typography.bodySmall, color = GlassMuted)
                }
            }
            if (refreshError != null) {
                Spacer(Modifier.width(RowGap))
                GlassTextButton("Retry", onRetry, color = GlassAccent)
            }
        }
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
        shape = RoundedCornerShape(RadiusXxl),
        strong = strong,
        dark = dark,
        contentPadding = PaddingValues(CardPad),
        modifier = modifier.fillMaxWidth(),
    ) {
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(ItemGap), content = content)
    }
}

@Composable
private fun MinimalInfoRow(s: Session, liveConnection: Boolean) {
    val active = liveConnection && (s.status == "working" || s.status == "waiting")
    val turnAnchor = parseIso(s.turnStartedAt)
    val startedAnchor = parseIso(s.startedAt)
    FlowRow(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalArrangement = Arrangement.spacedBy(TightGap),
    ) {
        InfoMetric("Turn") {
            when {
                active && turnAnchor != null ->
                    ElapsedText(turnAnchor, style = MaterialTheme.typography.bodyMedium, color = GlassText.copy(alpha = 0.9f))
                turnAnchor != null -> {
                    val clock = formatClock(s.turnStartedAt).take(5)
                    Text(
                        if (clock.isNotBlank()) "Last prompt $clock" else "—",
                        style = MaterialTheme.typography.bodyMedium.tabular(),
                        color = GlassText.copy(alpha = 0.9f),
                        maxLines = 1,
                    )
                }
                else -> Text("—", style = MaterialTheme.typography.bodyMedium, color = GlassMuted, maxLines = 1)
            }
        }
        InfoMetric("Session") {
            if (startedAnchor != null) {
                ElapsedText(startedAnchor, style = MaterialTheme.typography.bodyMedium, color = GlassText.copy(alpha = 0.9f))
            } else {
                Text("—", style = MaterialTheme.typography.bodyMedium, color = GlassMuted, maxLines = 1)
            }
        }
    }
}

@Composable
private fun InfoMetric(label: String, value: @Composable () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text("$label ", style = MaterialTheme.typography.bodySmall, color = GlassMuted, maxLines = 1)
        value()
    }
}

@Composable
private fun MinimalStats(s: Session) {
    MinimalCard(dark = true) {
        val stats = listOf(
            Triple("Input", compact(s.usage.input), "Input tokens"),
            Triple("Output", compact(s.usage.output), "Output tokens"),
            Triple("Cache R", compact(s.usage.cacheRead), "Cache read tokens"),
            Triple("Cache W", compact(s.usage.cacheWrite), "Cache write tokens"),
        )
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val stacked = maxWidth < StatStackWidth || LocalDensity.current.fontScale >= 1.3f
            if (stacked) {
                Column(verticalArrangement = Arrangement.spacedBy(ItemGap)) {
                    for (row in stats.chunked(2)) {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(ItemGap)) {
                            for ((label, value, semanticLabel) in row) {
                                StatCell(label, value, semanticLabel, Modifier.weight(1f))
                            }
                        }
                    }
                }
            } else {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(RowGap)) {
                    for ((label, value, semanticLabel) in stats) {
                        StatCell(label, value, semanticLabel, Modifier.weight(1f))
                    }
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
                    style = MaterialTheme.typography.bodySmall.tabular(),
                    color = GlassMuted,
                )
            }
        } else {
            Text(
                "Context ${compact(s.context.tokens)} tokens",
                style = MaterialTheme.typography.bodySmall.tabular(),
                color = GlassMuted,
            )
        }
    }
}

@Composable
private fun StatCell(label: String, value: String, semanticLabel: String, modifier: Modifier = Modifier) {
    Column(
        modifier.clearAndSetSemantics { contentDescription = "$semanticLabel $value" },
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            value,
            style = MaterialTheme.typography.titleSmall.tabular(),
            color = GlassText,
            maxLines = 1,
        )
        Text(
            label,
            style = MaterialTheme.typography.bodySmall,
            color = GlassMuted,
            textAlign = TextAlign.Center,
        )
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
        style = MaterialTheme.typography.bodySmall.tabular(),
        color = if (remaining <= 10) GlassDanger else GlassMuted,
    )
}

@Composable
private fun MinimalPendingCard(
    p: Pending,
    busyChoice: String,
    decisionError: String,
    modifier: Modifier = Modifier,
    onDecide: (String, String?, Map<String, String>?) -> Unit,
    onCopy: (String) -> Unit,
) {
    val expired = rememberExpiryState(p.expiresAt)
    if (p.kind == "permission") {
        MinimalPermissionCard(p, expired, busyChoice, decisionError, modifier, onDecide, onCopy)
    } else {
        MinimalQuestionCard(p, expired, busyChoice, decisionError, modifier, onDecide)
    }
}

@Composable
private fun MinimalPermissionCard(
    p: Pending,
    expired: Boolean,
    busyChoice: String,
    decisionError: String,
    modifier: Modifier,
    onDecide: (String, String?, Map<String, String>?) -> Unit,
    onCopy: (String) -> Unit,
) {
    var showAll by rememberSaveable(p.id) { mutableStateOf(false) }
    val pretty = remember(p.toolInput) {
        val el = p.toolInput
        if (el == null || el is JsonNull) "" else runCatching {
            PrettyJson.encodeToString(JsonElement.serializer(), el)
        }.getOrDefault(el.toString())
    }
    val preview = remember(pretty, showAll) { previewText(pretty, showAll) }
    val canAct = !expired && busyChoice.isEmpty()
    val haptic = LocalHapticFeedback.current

    fun decide(choice: String, decision: String) {
        if (!canAct) return
        if (choice == "allow" || choice == "deny") {
            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        }
        onDecide(choice, decision, null)
    }

    MinimalCard(strong = true, modifier = modifier) {
        Text(
            "Permission requested · ${p.toolName ?: "tool"}",
            style = MaterialTheme.typography.titleMedium,
            color = GlassDanger,
            modifier = Modifier.semantics {
                heading()
                liveRegion = LiveRegionMode.Polite
            },
        )
        if (pretty.isNotEmpty()) {
            Column(verticalArrangement = Arrangement.spacedBy(RowGap)) {
                SelectionContainer {
                    Text(
                        preview.text,
                        style = GlassMonoCode,
                        color = GlassText,
                    )
                }
                if (preview.isTruncated) {
                    Text(
                        "Showing ${preview.shownChars} of ${preview.totalChars} characters",
                        style = MaterialTheme.typography.bodySmall.tabular(),
                        color = GlassMuted,
                    )
                }
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(RowGap),
                    verticalArrangement = Arrangement.spacedBy(TightGap),
                ) {
                    GlassTextButton("Copy JSON", { onCopy(pretty) }, color = GlassAccent, contentDescription = "Copy tool input")
                    if (preview.canToggle) {
                        GlassTextButton(
                            if (showAll) "Show less" else "Show more",
                            { showAll = !showAll },
                            color = GlassAccent,
                        )
                    }
                }
            }
        }
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(ItemGap),
            verticalArrangement = Arrangement.spacedBy(RowGap),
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
                style = MaterialTheme.typography.bodyMedium,
                color = GlassDanger,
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
    busyChoice: String,
    decisionError: String,
    modifier: Modifier,
    onDecide: (String, String?, Map<String, String>?) -> Unit,
) {
    var draft by rememberSaveable(p.id, stateSaver = QuestionDraftSaver) { mutableStateOf(QuestionDraft()) }
    val canInteract = !expired && busyChoice.isEmpty()
    val canSend = canInteract && canSubmitByIndex(p.questions, draft.picks, draft.other)

    fun submit() {
        if (!canSend) return
        onDecide("submit", null, buildAnswersByIndex(p.questions, draft.picks, draft.other))
    }

    MinimalCard(strong = true, modifier = modifier) {
        Text(
            "Question",
            style = MaterialTheme.typography.titleMedium,
            color = GlassAccent2,
            modifier = Modifier.semantics {
                heading()
                liveRegion = LiveRegionMode.Polite
            },
        )
        p.questions.forEachIndexed { qi, q ->
            Column(verticalArrangement = Arrangement.spacedBy(RowGap)) {
                if (q.header.isNotBlank()) Text(q.header, style = MaterialTheme.typography.bodySmall, color = GlassMuted)
                Text(q.question, style = MaterialTheme.typography.titleSmall, color = GlassText)
                if (q.options.isNotEmpty()) {
                    Column(
                        modifier = if (!q.multiSelect) Modifier.selectableGroup() else Modifier,
                        verticalArrangement = Arrangement.spacedBy(TightGap),
                    ) {
                        q.options.forEachIndexed { oi, opt ->
                            MinimalOptionRow(
                                opt = opt,
                                multi = q.multiSelect,
                                selected = oi in draft.picks[qi].orEmpty(),
                                enabled = canInteract,
                                onToggle = { nowSelected ->
                                    if (canInteract) {
                                        val cur = draft.picks[qi].orEmpty()
                                        val next = if (q.multiSelect) {
                                            if (nowSelected) cur + oi else cur - oi
                                        } else {
                                            setOf(oi)
                                        }
                                        draft = draft.copy(picks = draft.picks + (qi to next))
                                    }
                                },
                            )
                        }
                    }
                }
                OutlinedTextField(
                    value = draft.other[qi].orEmpty(),
                    onValueChange = {
                        if (canInteract) draft = draft.copy(other = draft.other + (qi to it))
                    },
                    label = {
                        Text(
                            if (p.questions.size > 1) "Other answer" else "Other",
                            style = MaterialTheme.typography.labelLarge,
                        )
                    },
                    placeholder = {
                        Text(
                            "Type an answer",
                            style = MaterialTheme.typography.bodyMedium,
                            color = GlassMuted,
                        )
                    },
                    enabled = canInteract,
                    maxLines = 3,
                    shape = RoundedCornerShape(RadiusLg),
                    modifier = Modifier.fillMaxWidth().semantics {
                        contentDescription = "Other answer for: ${q.question}"
                    },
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
                style = MaterialTheme.typography.bodyMedium,
                color = GlassDanger,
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
    val shape = RoundedCornerShape(RadiusMd)
    val bg by animateColorAsState(
        targetValue = when {
            selected -> GlassAccent.copy(alpha = 0.12f)
            pressed && enabled -> Color.White.copy(alpha = 0.06f)
            else -> Color.Transparent
        },
        animationSpec = if (reduced) snap() else tween(GlassQuickMs, easing = GlassEase),
        label = "optionBg",
    )
    val borderModifier = when {
        focused && enabled -> Modifier.border(2.dp, GlassAccent, shape)
        selected -> Modifier.border(1.dp, GlassAccent.copy(alpha = 0.65f), shape)
        else -> Modifier
    }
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
            .then(borderModifier)
            .clip(shape)
            .background(bg, shape)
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
                    disabledCheckedColor = GlassAccent.copy(alpha = 0.55f),
                    disabledUncheckedColor = GlassMuted.copy(alpha = 0.55f),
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
                    disabledSelectedColor = GlassAccent.copy(alpha = 0.55f),
                    disabledUnselectedColor = GlassMuted.copy(alpha = 0.55f),
                ),
            )
        }
        Column(Modifier.weight(1f).padding(start = 4.dp)) {
            Text(
                opt.label,
                style = MaterialTheme.typography.bodyLarge,
                color = if (enabled) GlassText else GlassText.copy(alpha = 0.85f),
            )
            if (opt.description.isNotBlank()) {
                Text(
                    opt.description,
                    style = MaterialTheme.typography.bodyMedium,
                    color = when {
                        !enabled -> GlassMuted
                        selected -> GlassText.copy(alpha = 0.86f)
                        else -> GlassMuted
                    },
                )
            }
        }
    }
}

@Composable
private fun MinimalUserBubble(
    text: String,
    stateKey: String,
    hasGroup: Boolean,
    allExpanded: Boolean,
    onToggleGroup: () -> Unit,
) {
    var showAll by rememberSaveable(stateKey) { mutableStateOf(false) }
    val preview = remember(text, showAll) { previewText(text, showAll) }
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.End) {
        Text(
            "You",
            style = MaterialTheme.typography.bodySmall,
            color = GlassMuted,
            modifier = Modifier.padding(end = 4.dp, bottom = 4.dp),
        )
        GlassSurface(
            shape = RoundedCornerShape(RadiusXl),
            strong = true,
            bright = true,
            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
            modifier = Modifier.widthIn(max = 340.dp),
        ) {
            SelectionContainer {
                Text(preview.text, style = MaterialTheme.typography.bodyLarge, color = GlassText)
            }
        }
        if (preview.isTruncated) {
            Text(
                "Showing ${preview.shownChars} of ${preview.totalChars} characters",
                style = MaterialTheme.typography.bodySmall.tabular(),
                color = GlassMuted,
                modifier = Modifier.padding(end = 4.dp, top = 4.dp),
            )
        }
        if (preview.canToggle) {
            GlassTextButton(
                if (showAll) "Show less" else "Show more",
                { showAll = !showAll },
                color = GlassAccent,
            )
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
    visible: Boolean,
    itemKey: String,
    expanded: Boolean,
    onToggle: () -> Unit,
    reduced: Boolean,
    onCopy: () -> Unit,
    indexInGroup: Int = 0,
) {
    val isMono = a.kind == "tool" || a.kind == "result"
    val labelColor = if (a.kind == "result" && a.error) GlassDanger else GlassMuted
    val chevronState = animateFloatAsState(
        targetValue = if (expanded) 90f else 0f,
        animationSpec = if (reduced) snap() else GlassRevealSpring,
        label = "chevron",
    )
    val headerSource = remember { MutableInteractionSource() }
    val headerPressed by headerSource.collectIsPressedAsState()
    val headerFocused by headerSource.collectIsFocusedAsState()
    var shown by remember { mutableStateOf(false) }
    var showAll by rememberSaveable(itemKey) { mutableStateOf(false) }
    LaunchedEffect(Unit) { shown = true }
    val delayMs = if (reduced) 0 else staggerDelayMs(indexInGroup)
    val preview = remember(a.text, showAll) { previewText(a.text, showAll) }
    AnimatedVisibility(
        visible = visible && shown,
        modifier = Modifier.fillMaxWidth(),
        enter = if (reduced) {
            fadeIn(tween(GlassQuickMs, easing = GlassEase))
        } else {
            fadeIn(tween(GlassStandardMs, delayMillis = delayMs, easing = GlassEase)) +
                expandVertically(
                    animationSpec = GlassRevealSizeSpring,
                    expandFrom = Alignment.Top,
                )
        },
        exit = if (reduced) {
            fadeOut(tween(GlassQuickMs, easing = GlassExitEase))
        } else {
            fadeOut(tween(GlassExitMs, easing = GlassExitEase)) +
                shrinkVertically(tween(GlassExitMs, easing = GlassExitEase))
        },
    ) {
        GlassSurface(
            shape = RoundedCornerShape(RadiusLg),
            contentPadding = PaddingValues(0.dp),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(Modifier.fillMaxWidth()) {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = 48.dp)
                        .then(if (headerPressed) Modifier.background(Color.White.copy(alpha = 0.05f)) else Modifier)
                        .then(
                            if (headerFocused) {
                                Modifier.border(2.dp, GlassAccent, RoundedCornerShape(RadiusLg))
                            } else {
                                Modifier
                            },
                        )
                        .clickable(
                            interactionSource = headerSource,
                            indication = null,
                            role = Role.Button,
                            onClickLabel = if (expanded) "Collapse details" else "Expand details",
                            onClick = onToggle,
                        )
                        .semantics { stateDescription = if (expanded) "Expanded" else "Collapsed" }
                        .padding(CardPad),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        activityLabel(a),
                        style = MaterialTheme.typography.bodySmall,
                        color = labelColor,
                        maxLines = 1,
                        fontWeight = FontWeight.Medium,
                    )
                    Spacer(Modifier.width(ItemGap))
                    if (!expanded) {
                        Text(
                            activitySummary(a),
                            style = MaterialTheme.typography.bodyMedium,
                            color = GlassMuted,
                            modifier = Modifier.weight(1f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    } else {
                        Spacer(Modifier.weight(1f))
                    }
                    Spacer(Modifier.width(RowGap))
                    Icon(
                        painterResource(R.drawable.ic_chevron_right),
                        contentDescription = null,
                        tint = GlassMuted,
                        modifier = Modifier
                            .size(16.dp)
                            .graphicsLayer { rotationZ = chevronState.value }
                            .clearAndSetSemantics {},
                    )
                }
                AnimatedVisibility(
                    visible = expanded,
                    enter = if (reduced) {
                        fadeIn(tween(GlassQuickMs, easing = GlassEase))
                    } else {
                        fadeIn(tween(GlassStandardMs, easing = GlassEase)) +
                            expandVertically(tween(GlassStandardMs, easing = GlassEase))
                    },
                    exit = if (reduced) {
                        fadeOut(tween(GlassQuickMs, easing = GlassExitEase))
                    } else {
                        fadeOut(tween(GlassExitMs, easing = GlassExitEase)) +
                            shrinkVertically(tween(GlassExitMs, easing = GlassExitEase))
                    },
                ) {
                    Column(
                        Modifier.padding(start = CardPad, end = CardPad, bottom = CardPad),
                        verticalArrangement = Arrangement.spacedBy(RowGap),
                    ) {
                        Text(
                            preview.text,
                            style = if (isMono) GlassMonoCode else MaterialTheme.typography.bodyMedium,
                            fontStyle = if (a.kind == "thought") FontStyle.Italic else FontStyle.Normal,
                            color = GlassText,
                        )
                        if (preview.isTruncated) {
                            Text(
                                "Showing ${preview.shownChars} of ${preview.totalChars} characters",
                                style = MaterialTheme.typography.bodySmall.tabular(),
                                color = GlassMuted,
                            )
                        }
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(RowGap),
                            verticalArrangement = Arrangement.spacedBy(TightGap),
                        ) {
                            if (preview.canToggle) {
                                GlassTextButton(
                                    if (showAll) "Show less" else "Show more",
                                    { showAll = !showAll },
                                    color = GlassAccent,
                                )
                            }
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
    val compact = WindowInsets.ime.getBottom(LocalDensity.current) > 0 ||
        LocalConfiguration.current.screenHeightDp < 480
    var showAllQueue by rememberSaveable { mutableStateOf(false) }
    val maxQueue = if (compact) 1 else 3
    val visibleQueue = if (showAllQueue) queue else queue.take(maxQueue)
    val canSend = enabled && draft.isNotBlank() && !sending
    val sendFactorState = animateFloatAsState(
        targetValue = if (canSend) 1f else 0f,
        animationSpec = if (reduced) snap() else tween(GlassQuickMs, easing = GlassEase),
        label = "sendEnabled",
    )
    val displayMessage = when {
        sending -> "Sending…"
        feedbackText.isNotEmpty() -> feedbackText
        else -> "Sends run as a new turn and open a live log in Terminal on your Mac."
    }
    val showHelper = !compact || sending || feedbackText.isNotEmpty() || feedbackError
    val messageColor = when {
        sending -> GlassMuted
        feedbackError -> GlassDanger
        feedbackText.isNotEmpty() -> GlassAccent
        else -> GlassMuted
    }
    GlassSurface(
        shape = RoundedCornerShape(topStart = RadiusXxl, topEnd = RadiusXxl),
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
                    .padding(horizontal = Gutter, vertical = if (compact) RowGap else ItemGap),
                verticalArrangement = Arrangement.spacedBy(RowGap),
            ) {
                if (queue.isNotEmpty()) {
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text("Queued (${queue.size})", style = MaterialTheme.typography.bodySmall, color = GlassMuted)
                        visibleQueue.forEachIndexed { idx, q ->
                            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    q.text,
                                    modifier = Modifier.weight(1f),
                                    style = GlassMonoSmall,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                    color = GlassText,
                                )
                                GlassIconButton(
                                    icon = painterResource(R.drawable.ic_close),
                                    contentDescription = if (removingQueuedId == q.id) {
                                        "Removing queued prompt"
                                    } else {
                                        "Remove queued prompt ${idx + 1} of ${queue.size}"
                                    },
                                    onClick = { onRemoveQueued(q.id) },
                                    enabled = removingQueuedId == null,
                                )
                            }
                        }
                        if (queue.size > maxQueue) {
                            GlassTextButton(
                                if (showAllQueue) "Show fewer" else "Show all (${queue.size})",
                                { showAllQueue = !showAllQueue },
                                color = GlassAccent,
                            )
                        }
                    }
                }
                Row(
                    Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.Bottom,
                    horizontalArrangement = Arrangement.spacedBy(ItemGap),
                ) {
                    OutlinedTextField(
                        value = draft,
                        onValueChange = onDraft,
                        modifier = Modifier.weight(1f),
                        enabled = enabled,
                        readOnly = sending,
                        placeholder = {
                            Text(
                                "Prompt Claude…",
                                style = MaterialTheme.typography.bodyLarge,
                                color = GlassMuted,
                            )
                        },
                        maxLines = if (compact) 2 else 4,
                        shape = RoundedCornerShape(RadiusLg),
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
                            val sendFactor = sendFactorState.value
                            val scaleFactor = 0.96f + 0.04f * sendFactor
                            scaleX = scaleFactor
                            scaleY = scaleFactor
                            alpha = 0.86f + 0.14f * sendFactor
                        },
                    )
                }
                if (showHelper) {
                    Crossfade(
                        targetState = displayMessage,
                        animationSpec = if (reduced) snap() else tween(GlassQuickMs, easing = GlassEase),
                        label = "feedback",
                    ) { msg ->
                        Text(
                            msg,
                            style = MaterialTheme.typography.bodyMedium,
                            color = messageColor,
                            modifier = Modifier.semantics {
                                if (sending || feedbackText.isNotEmpty()) liveRegion = LiveRegionMode.Polite
                            },
                        )
                    }
                }
            }
        }
    }
}
