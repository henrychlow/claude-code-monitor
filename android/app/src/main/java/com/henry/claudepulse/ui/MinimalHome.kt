package com.henry.claudepulse.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.henry.claudepulse.R
import com.henry.claudepulse.Session
import com.henry.claudepulse.Snapshot
import com.henry.claudepulse.sessionTitle
import com.henry.claudepulse.visiblePending

@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
fun MinimalHomeScreen(
    snapshot: Snapshot?,
    connection: String,
    onOpen: (String) -> Unit,
    onArchive: () -> Unit,
    onSettings: () -> Unit,
    animateEntrance: Boolean = true,
    animated: Boolean = true,
    interactive: Boolean = true,
    listState: LazyListState = rememberLazyListState(),
    onEntranceDone: () -> Unit = {},
) {
    val sessions = snapshot?.sessions.orEmpty()
    val reduced = rememberReducedMotion()
    val sessionKeys = remember(sessions) { stableItemKeys("session", sessions.map { it.id }) }
    // Stagger only the first visible batch once; cards scrolled into view later appear immediately.
    val entranceActive = animateEntrance && sessions.isNotEmpty()
    LaunchedEffect(entranceActive) {
        if (entranceActive) {
            withFrameNanos { }
            onEntranceDone()
        }
    }

    GlassScreenScaffold(
        modifier = Modifier.fillMaxSize().navigationBarsPadding(),
        header = {
            GlassHeaderRow {
                Column(Modifier.weight(1f)) {
                    Text(
                        "Sessions",
                        style = MaterialTheme.typography.displaySmall,
                        color = GlassText,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.semantics { heading() },
                    )
                    ConnectionLine(connection, animated = animated, announce = interactive)
                }
                GlassTextButton(
                    "Archive",
                    onArchive,
                    color = GlassText.copy(alpha = 0.9f),
                    enabled = interactive,
                )
                Spacer(Modifier.width(6.dp))
                GlassSurface(
                    shape = CircleShape,
                    contentPadding = PaddingValues(15.dp),
                    onClick = if (interactive) onSettings else null,
                    modifier = Modifier.size(48.dp),
                ) {
                    Icon(
                        painterResource(R.drawable.ic_settings),
                        contentDescription = if (interactive) "Settings" else null,
                        tint = if (interactive) GlassText else GlassText.copy(alpha = 0.5f),
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
        },
    ) { pad ->
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
            when {
                snapshot == null -> HomeConnectionState(
                    connection = connection,
                    animated = animated,
                    interactive = interactive,
                    onSettings = onSettings,
                    modifier = Modifier.padding(top = pad.calculateTopPadding()),
                )
                sessions.isEmpty() -> HomeEmptyState(
                    connection = connection,
                    animated = animated,
                    modifier = Modifier.padding(top = pad.calculateTopPadding()),
                )
                else -> LazyColumn(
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
                    if (connection != "live") {
                        item(key = "connection-banner") {
                            HomeConnectionBanner(connection = connection, animated = animated)
                        }
                    }
                    itemsIndexed(sessions, key = { idx, _ -> sessionKeys[idx] }) { idx, s ->
                        MinimalSessionCard(
                            s = s,
                            index = idx,
                            animateEntrance = animateEntrance,
                            animated = animated,
                            interactive = interactive,
                            reduced = reduced,
                            modifier = Modifier.animateItem(),
                        ) { onOpen(s.id) }
                    }
                }
            }
        }
    }
}

@Composable
private fun HomeConnectionState(
    connection: String,
    animated: Boolean,
    interactive: Boolean,
    onSettings: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val offline = isOfflineConnection(connection)
    val noToken = connection == "no token"
    val title = when {
        noToken -> "No token saved"
        offline -> "Can't reach your Mac"
        connection == "reconnecting" -> "Reconnecting…"
        else -> "Connecting…"
    }
    val body = when {
        noToken -> "Add your Mac's server URL and token in Settings to connect."
        offline -> "${offlineReason(connection)}\nCheck Tailscale and that the server is running. Retrying automatically."
        connection == "reconnecting" -> "Waiting for the server connection to come back."
        else -> "Waiting for session state from your Mac."
    }
    val dotColor = when {
        noToken -> GlassMuted
        offline -> GlassDanger
        else -> GlassAccent
    }
    val showAction = interactive && noToken
    Box(
        modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = Gutter, vertical = 24.dp),
        contentAlignment = Alignment.Center,
    ) {
        GlassStateView(
            title = title,
            body = body,
            modifier = Modifier.widthIn(max = 360.dp).fillMaxWidth(),
            dotColor = dotColor,
            animateDot = animated && !offline && !noToken,
            actionLabel = if (showAction) "Open settings" else null,
            actionStyle = GlassButtonStyle.Primary,
            onAction = if (showAction) onSettings else null,
        )
    }
}

@Composable
private fun HomeConnectionBanner(connection: String, animated: Boolean) {
    val offline = isOfflineConnection(connection)
    val title = when {
        connection.startsWith("offline") -> "Offline — showing last known sessions"
        connection == "disconnected" -> "Disconnected — showing last known sessions"
        connection == "reconnecting" -> "Reconnecting — showing last known sessions"
        else -> "Connecting — showing last known sessions"
    }
    val detail = when {
        connection.startsWith("offline") -> "${offlineReason(connection)} Retrying automatically."
        connection == "disconnected" -> "Connection stopped. Open Settings to reconnect."
        connection == "reconnecting" -> "Trying the server again."
        else -> "Waiting for the server."
    }
    val color = if (offline) GlassDanger else GlassAccent
    val pulse = !offline && (connection == "reconnecting" || connection == "connecting")
    GlassSurface(
        shape = RoundedCornerShape(RadiusLg),
        strong = offline,
        contentPadding = PaddingValues(horizontal = CardPad, vertical = ItemGap),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            PulsingDot(color, pulse = pulse, size = 8, animated = animated)
            Spacer(Modifier.width(ItemGap))
            Column(Modifier.weight(1f)) {
                Text(
                    title,
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = if (offline) GlassDanger else GlassText,
                )
                Text(detail, style = MaterialTheme.typography.bodySmall, color = GlassMuted)
            }
        }
    }
}

@Composable
private fun HomeEmptyState(connection: String, animated: Boolean, modifier: Modifier = Modifier) {
    val live = connection == "live"
    val offline = isOfflineConnection(connection)
    val title = when {
        offline -> "Offline — no cached sessions"
        !live -> "Connecting…"
        else -> "No active sessions"
    }
    val body = when {
        offline -> "${offlineReason(connection)} Check Tailscale and that the server is running."
        !live -> "Waiting for session state from your Mac."
        else -> "Sessions appear here when Claude Code is running on your Mac."
    }
    Box(
        modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = Gutter, vertical = 24.dp),
        contentAlignment = Alignment.Center,
    ) {
        GlassStateView(
            title = title,
            body = body,
            modifier = Modifier.widthIn(max = 360.dp).fillMaxWidth(),
            dotColor = when {
                offline -> GlassDanger
                live -> GlassTeal
                else -> GlassMuted
            },
            animateDot = animated && live,
        )
    }
}

@Composable
private fun ConnectionLine(connection: String, animated: Boolean, announce: Boolean) {
    val reduced = rememberReducedMotion()
    val label = connectionStatusLabel(connection)
    val dotColor = when {
        connection == "live" -> GlassTeal
        isOfflineConnection(connection) -> GlassDanger
        connection == "no token" -> GlassMuted
        else -> GlassAccent
    }
    val pulse = connection == "live" || connection == "connecting" || connection == "reconnecting"
    Row(
        Modifier.fillMaxWidth().then(
            if (announce) Modifier.semantics { liveRegion = LiveRegionMode.Polite } else Modifier,
        ),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        PulsingDot(dotColor, pulse = pulse, animated = animated)
        Spacer(Modifier.width(6.dp))
        Crossfade(
            targetState = label,
            animationSpec = if (reduced || !animated) snap() else tween(GlassStandardMs, easing = GlassEase),
            label = "connection",
            modifier = Modifier.weight(1f),
        ) { text ->
            Text(
                text,
                style = MaterialTheme.typography.bodySmall,
                color = GlassMuted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun MinimalSessionCard(
    s: Session,
    index: Int,
    animateEntrance: Boolean,
    animated: Boolean,
    interactive: Boolean,
    reduced: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val animate = remember(s.id) { animateEntrance && animated && !reduced }
    var visible by remember(s.id) { mutableStateOf(!animate) }
    LaunchedEffect(s.id) {
        if (!visible) visible = true
    }
    val title = sessionTitle(s.title, s.project)
    val path = sessionPath(s.cwd, s.project)
    val statusLabel = sessionStatusLabel(s.status, s.waitingFor)
    val statusColor = sessionStatusColor(s.status)
    val pendingCount = visiblePending(s.pending).size
    val usageLine = "${compact(s.usage.input)} in · ${compact(s.usage.output)} out"
    val window = s.context.window
    val fraction = if (window != null && window > 0) {
        (s.context.tokens.toFloat() / window).coerceIn(0f, 1f)
    } else {
        null
    }
    val contextLine = if (window != null && fraction != null) {
        "Context ${compact(s.context.tokens)} / ${compact(window)} · ${(fraction * 100).toInt()}%"
    } else {
        null
    }
    val delayMs = if (animate) staggerDelayMs(index) else 0
    val anchor = parseIso(s.turnStartedAt) ?: parseIso(s.lastActivity)
    val pillShape = RoundedCornerShape(RadiusSm)

    AnimatedVisibility(
        visible = visible,
        enter = if (!animate) {
            fadeIn(tween(GlassInstantMs))
        } else {
            fadeIn(tween(GlassEnterMs, delayMillis = delayMs, easing = GlassEase)) +
                slideInVertically(tween(GlassEnterMs, delayMillis = delayMs, easing = GlassEase)) { it / 8 }
        },
    ) {
        GlassSurface(
            shape = RoundedCornerShape(RadiusXxl),
            contentPadding = PaddingValues(CardPad),
            onClick = if (interactive) onClick else null,
            onClickLabel = if (interactive) "Open session" else null,
            modifier = modifier
                .fillMaxWidth()
                .animateContentSize(
                    animationSpec = if (reduced || !animated) snap() else GlassLayoutSizeSpring,
                ),
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(ItemGap)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    PulsingDot(statusColor, pulse = s.status != "idle", size = 8, animated = animated)
                    Spacer(Modifier.width(ItemGap))
                    Column(Modifier.weight(1f)) {
                        Text(
                            title,
                            style = MaterialTheme.typography.titleMedium,
                            color = GlassText,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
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
                    if (anchor != null || pendingCount > 0) {
                        Spacer(Modifier.width(RowGap))
                        Column(
                            horizontalAlignment = Alignment.End,
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            if (anchor != null) {
                                ElapsedText(anchor, style = MaterialTheme.typography.bodySmall, color = GlassMuted, running = animated)
                            }
                            AnimatedVisibility(
                                visible = pendingCount > 0,
                                enter = fadeIn(tween(if (reduced || !animated) GlassInstantMs else GlassStandardMs, easing = GlassEase)),
                                exit = fadeOut(tween(if (reduced || !animated) GlassInstantMs else GlassExitMs, easing = GlassExitEase)),
                            ) {
                                Box(
                                    Modifier
                                        .background(GlassDanger.copy(alpha = 0.16f), pillShape)
                                        .border(1.dp, GlassDanger.copy(alpha = 0.5f), pillShape)
                                        .padding(horizontal = RowGap, vertical = 3.dp),
                                ) {
                                    Text(
                                        "$pendingCount pending",
                                        style = MaterialTheme.typography.labelSmall.tabular(),
                                        color = GlassDanger,
                                        maxLines = 1,
                                    )
                                }
                            }
                        }
                    }
                }
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(ItemGap),
                    verticalArrangement = Arrangement.spacedBy(TightGap),
                ) {
                    Text(
                        statusLabel,
                        style = MaterialTheme.typography.labelLarge,
                        color = statusColor,
                    )
                    Text(
                        usageLine,
                        style = MaterialTheme.typography.bodySmall.tabular(),
                        color = GlassMuted,
                    )
                }
                if (fraction != null && contextLine != null) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        LiquidProgress(fraction, Modifier.fillMaxWidth(), animated = animated)
                        Text(
                            contextLine,
                            style = MaterialTheme.typography.bodySmall.tabular(),
                            color = GlassMuted,
                        )
                    }
                }
            }
        }
    }
}
