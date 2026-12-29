package com.henry.claudepulse.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.spring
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
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.henry.claudepulse.Session
import com.henry.claudepulse.Snapshot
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
) {
    val sessions = snapshot?.sessions.orEmpty()
    val seenIds = remember { mutableSetOf<String>() }
    val reduced = rememberReducedMotion()

    Scaffold(
        containerColor = Color.Transparent,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        topBar = {
            Box(Modifier.fillMaxWidth()) {
                HeaderScrim(Modifier.matchParentSize())
                Box(
                    Modifier.fillMaxWidth().padding(horizontal = Gutter, vertical = 10.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Row(
                        Modifier.widthIn(max = ContentMaxWidth).fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                "Sessions",
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 22.sp,
                                lineHeight = 26.sp,
                                color = GlassText,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            ConnectionLine(connection, animated = animated, announce = interactive)
                        }
                        GlassTextButton(
                            "Archive",
                            onArchive,
                            color = GlassText.copy(alpha = 0.9f),
                            fontSize = 13.sp,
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
                                Icons.Filled.Settings,
                                contentDescription = if (interactive) "Settings" else null,
                                tint = if (interactive) GlassText else GlassText.copy(alpha = 0.5f),
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    }
                }
            }
        },
    ) { pad ->
        Box(
            Modifier.fillMaxSize().padding(pad).navigationBarsPadding(),
            contentAlignment = Alignment.TopCenter,
        ) {
            when {
                snapshot == null -> HomeConnectionState(
                    connection = connection,
                    animated = animated,
                    interactive = interactive,
                    onSettings = onSettings,
                )
                sessions.isEmpty() -> HomeEmptyState(connection = connection, animated = animated)
                else -> LazyColumn(
                    Modifier.fillMaxHeight().widthIn(max = ContentMaxWidth).fillMaxWidth(),
                    contentPadding = PaddingValues(horizontal = Gutter, vertical = ItemGap),
                    verticalArrangement = Arrangement.spacedBy(ItemGap),
                ) {
                    if (connection != "live") {
                        item(key = "connection-banner") {
                            HomeConnectionBanner(connection = connection, animated = animated)
                        }
                    }
                    itemsIndexed(sessions, key = { _, s -> s.id }) { idx, s ->
                        MinimalSessionCard(
                            s = s,
                            index = idx,
                            animateEntrance = animateEntrance,
                            animated = animated,
                            interactive = interactive,
                            reduced = reduced,
                            seenIds = seenIds,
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
) {
    val offline = connection.startsWith("offline") || connection == "disconnected"
    val noToken = connection == "no token"
    val title = when {
        noToken -> "No token saved"
        offline -> "Can't reach your Mac"
        connection == "reconnecting" -> "Reconnecting…"
        else -> "Connecting…"
    }
    val body = when {
        noToken -> "Add your Mac's server URL and token in Settings to connect."
        offline -> {
            val detail = connection.removePrefix("offline:").trim().ifEmpty { "Connection failed." }
            "$detail\nCheck Tailscale and that the server is running. Retrying automatically."
        }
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
        Modifier.fillMaxSize().padding(horizontal = Gutter, vertical = 24.dp),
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
    val offline = connection.startsWith("offline") || connection == "disconnected"
    val title = when {
        connection.startsWith("offline") -> "Offline — showing last known sessions"
        connection == "disconnected" -> "Disconnected — showing last known sessions"
        connection == "reconnecting" -> "Reconnecting — showing last known sessions"
        else -> "Connecting — showing last known sessions"
    }
    val detail = when {
        connection.startsWith("offline") -> {
            val reason = connection.removePrefix("offline:").trim().ifEmpty { "Connection failed." }
            "$reason Retrying automatically."
        }
        connection == "disconnected" -> "Connection stopped. Open Settings to reconnect."
        connection == "reconnecting" -> "Trying the server again."
        else -> "Waiting for the server."
    }
    val color = if (offline) GlassDanger else GlassAccent
    val pulse = !offline && (connection == "reconnecting" || connection == "connecting")
    GlassSurface(
        shape = RoundedCornerShape(16.dp),
        strong = offline,
        contentPadding = PaddingValues(horizontal = CardPad, vertical = 12.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            PulsingDot(color, pulse = pulse, size = 8, animated = animated)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    title,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = if (offline) GlassDanger else GlassText,
                )
                Text(detail, fontSize = 11.sp, color = GlassMuted, lineHeight = 15.sp)
            }
        }
    }
}

@Composable
private fun HomeEmptyState(connection: String, animated: Boolean) {
    val live = connection == "live"
    val offline = connection.startsWith("offline") || connection == "disconnected"
    val title = when {
        offline -> "Offline — no cached sessions"
        !live -> "Connecting…"
        else -> "No active sessions"
    }
    val body = when {
        offline -> {
            val reason = connection.removePrefix("offline:").trim().ifEmpty { "Connection failed." }
            "$reason Check Tailscale and that the server is running."
        }
        !live -> "Waiting for session state from your Mac."
        else -> "Sessions appear here when Claude Code is running on your Mac."
    }
    Box(
        Modifier.fillMaxSize().padding(horizontal = Gutter, vertical = 24.dp),
        contentAlignment = Alignment.Center,
    ) {
        GlassStateView(
            title = title,
            body = body,
            modifier = Modifier.widthIn(max = 360.dp).fillMaxWidth(),
            dotColor = when {
                offline -> GlassDanger
                live -> GlassAccent
                else -> GlassMuted
            },
            animateDot = animated && live,
        )
    }
}

@Composable
private fun ConnectionLine(connection: String, animated: Boolean, announce: Boolean) {
    val reduced = rememberReducedMotion()
    val label = when {
        connection == "live" -> "Live"
        connection == "connecting" -> "Connecting…"
        connection == "reconnecting" -> "Reconnecting…"
        connection == "no token" -> "No token saved"
        connection == "disconnected" -> "Disconnected"
        connection.startsWith("offline") ->
            "Offline — " + connection.removePrefix("offline:").trim().ifEmpty { "connection failed" }
        else -> connection
    }
    val dotColor = when {
        connection == "live" -> GlassTeal
        connection.startsWith("offline") || connection == "disconnected" -> GlassDanger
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
            animationSpec = if (reduced || !animated) tween(0) else tween(GlassStandardMs, easing = GlassEase),
            label = "connection",
            modifier = Modifier.weight(1f),
        ) { text ->
            Text(
                text,
                color = GlassMuted,
                fontSize = 11.sp,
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
    seenIds: MutableSet<String>,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val alreadySeen = s.id in seenIds
    var visible by remember(s.id) { mutableStateOf(alreadySeen || !animateEntrance || !animated) }
    LaunchedEffect(s.id) {
        seenIds.add(s.id)
        if (!visible) visible = true
    }
    val title = s.title.ifBlank { s.project.ifBlank { "Session" } }
    val path = prettyPath(s.cwd).ifBlank { s.project }
    val statusLabel = sessionStatusLabel(s.status)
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
    val cardLabel = buildList {
        add(title)
        if (path.isNotBlank()) add(path)
        add(statusLabel)
        if (pendingCount > 0) add("$pendingCount pending")
        add(usageLine)
        contextLine?.let { add(it) }
    }.joinToString(", ")
    val delayMs = if (reduced || !animated) 0 else minOf(index, GlassStaggerMaxSteps) * GlassStaggerStepMs
    val anchor = parseIso(s.turnStartedAt) ?: parseIso(s.lastActivity)
    val pillShape = RoundedCornerShape(10.dp)

    AnimatedVisibility(
        visible = visible,
        enter = if (reduced || !animated) {
            fadeIn(tween(if (reduced) GlassQuickMs else 0))
        } else {
            fadeIn(tween(280, delayMillis = delayMs, easing = GlassEase)) +
                slideInVertically(tween(280, delayMillis = delayMs, easing = GlassEase)) { it / 8 }
        },
    ) {
        GlassSurface(
            shape = RoundedCornerShape(22.dp),
            contentPadding = PaddingValues(CardPad),
            onClick = if (interactive) onClick else null,
            modifier = modifier
                .fillMaxWidth()
                .semantics { contentDescription = cardLabel }
                .animateContentSize(
                    animationSpec = if (reduced || !animated) {
                        snap()
                    } else {
                        spring(stiffness = 380f, dampingRatio = 0.85f)
                    },
                ),
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(ItemGap)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    PulsingDot(statusColor, pulse = s.status != "idle", size = 8, animated = animated)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(
                            title,
                            fontSize = 16.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = GlassText,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        if (path.isNotBlank()) {
                            Text(
                                path,
                                fontSize = 11.sp,
                                color = GlassMuted,
                                fontFamily = FontFamily.Monospace,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                    if (anchor != null || pendingCount > 0) {
                        Spacer(Modifier.width(8.dp))
                        Column(
                            horizontalAlignment = Alignment.End,
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            if (anchor != null) {
                                ElapsedText(anchor, fontSize = 11.sp, color = GlassMuted, running = animated)
                            }
                            AnimatedVisibility(
                                visible = pendingCount > 0,
                                enter = fadeIn(tween(if (reduced || !animated) 0 else 200, easing = GlassEase)),
                                exit = fadeOut(tween(if (reduced || !animated) 0 else GlassExitMs, easing = GlassExitEase)),
                            ) {
                                Box(
                                    Modifier
                                        .background(GlassDanger.copy(alpha = 0.16f), pillShape)
                                        .border(1.dp, GlassDanger.copy(alpha = 0.5f), pillShape)
                                        .padding(horizontal = 8.dp, vertical = 3.dp),
                                ) {
                                    Text(
                                        "$pendingCount pending",
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Medium,
                                        color = GlassDanger,
                                        style = GlassTabularNums,
                                        maxLines = 1,
                                    )
                                }
                            }
                        }
                    }
                }
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Text(
                        statusLabel,
                        fontSize = 12.sp,
                        color = statusColor,
                        fontWeight = FontWeight.Medium,
                    )
                    Text(
                        usageLine,
                        fontSize = 11.sp,
                        color = GlassMuted,
                        style = GlassTabularNums,
                    )
                }
                if (fraction != null && contextLine != null) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        LiquidProgress(fraction, Modifier.fillMaxWidth(), animated = animated)
                        Text(
                            contextLine,
                            fontSize = 11.sp,
                            color = GlassMuted,
                            style = GlassTabularNums,
                        )
                    }
                }
            }
        }
    }
}
