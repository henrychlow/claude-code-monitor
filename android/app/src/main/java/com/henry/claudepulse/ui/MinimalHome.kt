package com.henry.claudepulse.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.henry.claudepulse.Session
import com.henry.claudepulse.Snapshot
import com.henry.claudepulse.visiblePending
import kotlinx.coroutines.delay

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun MinimalHomeScreen(
    snapshot: Snapshot?,
    connection: String,
    onOpen: (String) -> Unit,
    onArchive: () -> Unit,
    onSettings: () -> Unit,
    animateEntrance: Boolean = true,
) {
    val sessions = snapshot?.sessions.orEmpty()
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(1000)
            now = System.currentTimeMillis()
        }
    }

    Scaffold(
        containerColor = Color.Transparent,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        topBar = {
            Box(Modifier.fillMaxWidth()) {
                HeaderScrim(Modifier.matchParentSize())
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = Gutter, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                Column(Modifier.weight(1f)) {
                    Text("Sessions", fontWeight = FontWeight.SemiBold, fontSize = 22.sp, color = GlassText)
                    ConnectionLine(connection)
                }
                GlassTextButton("Archive", onArchive, color = GlassText.copy(alpha = 0.85f), fontSize = 13.sp)
                Spacer(Modifier.width(6.dp))
                GlassSurface(
                    shape = CircleShape,
                    contentPadding = PaddingValues(15.dp),
                    onClick = onSettings,
                    modifier = Modifier.size(48.dp),
                ) {
                    Icon(Icons.Filled.Settings, contentDescription = "Settings", tint = GlassText, modifier = Modifier.size(18.dp))
                }
                }
            }
        },
    ) { pad ->
        if (snapshot != null && sessions.isEmpty()) {
            Box(Modifier.fillMaxSize().padding(pad), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    BreathingDot()
                    Spacer(Modifier.height(16.dp))
                    Text("No active sessions", color = GlassText, fontSize = 16.sp, fontWeight = FontWeight.Medium)
                    Spacer(Modifier.height(4.dp))
                    Text("Sessions appear here when Claude Code is running", color = GlassMuted, fontSize = 12.sp)
                }
            }
        } else {
            LazyColumn(
                Modifier.fillMaxSize().padding(pad),
                contentPadding = PaddingValues(horizontal = Gutter, vertical = ItemGap),
                verticalArrangement = Arrangement.spacedBy(ItemGap),
            ) {
                itemsIndexed(sessions, key = { _, s -> s.id }) { idx, s ->
                    MinimalSessionCard(s, idx, now, animateEntrance, Modifier.animateItemPlacement()) { onOpen(s.id) }
                }
            }
        }
    }
}

@Composable
private fun ConnectionLine(connection: String) {
    val label = when {
        connection == "live" -> "Live"
        connection == "connecting" -> "Connecting…"
        connection.startsWith("offline") -> "Offline — ${connection.removePrefix("offline: ")}"
        else -> "Disconnected"
    }
    Crossfade(targetState = label, label = "connection") { text ->
        Row(verticalAlignment = Alignment.CenterVertically) {
            PulsingDot(if (connection == "live") GlassTeal else GlassDanger, pulse = connection == "live" || connection == "connecting")
            Spacer(Modifier.width(6.dp))
            Text(text, color = GlassMuted, fontSize = 11.sp)
        }
    }
}

@Composable
private fun PulsingDot(color: Color, pulse: Boolean, size: Int = 7) {
    val reduced = rememberReducedMotion()
    val trans = rememberInfiniteTransition(label = "dot")
    val alpha by trans.animateFloat(
        initialValue = 0.35f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(1200), RepeatMode.Reverse),
        label = "pulse",
    )
    val eff = if (pulse && !reduced) alpha else 1f
    Box(Modifier.size(size.dp).background(color.copy(alpha = eff), CircleShape))
}

@Composable
private fun BreathingDot() {
    val reduced = rememberReducedMotion()
    val trans = rememberInfiniteTransition(label = "empty")
    val a by trans.animateFloat(0.25f, 1f, infiniteRepeatable(tween(1600), RepeatMode.Reverse), label = "a")
    Box(Modifier.size(10.dp).background(GlassAccent.copy(alpha = if (reduced) 0.8f else a), CircleShape))
}

@Composable
private fun MinimalSessionCard(s: Session, index: Int, now: Long, animateEntrance: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val reduced = rememberReducedMotion()
    var visible by remember { mutableStateOf(!animateEntrance) }
    LaunchedEffect(Unit) { visible = true }
    AnimatedVisibility(
        visible = visible,
        enter = if (reduced) fadeIn(tween(120)) else
            fadeIn(tween(280, delayMillis = index * 40)) +
                slideInVertically(spring(stiffness = 300f, dampingRatio = 0.85f)) { it / 8 },
    ) {
        GlassSurface(
            shape = RoundedCornerShape(22.dp),
            contentPadding = PaddingValues(CardPad),
            onClick = onClick,
            modifier = modifier.fillMaxWidth().animateContentSize(),
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    val statusColor = when (s.status) {
                        "working" -> GlassAccent
                        "waiting" -> GlassDanger
                        else -> GlassMuted
                    }
                    PulsingDot(statusColor, pulse = s.status != "idle", size = 8)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(
                            s.title.ifBlank { s.project.ifBlank { "session" } },
                            fontSize = 16.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = GlassText,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            prettyPath(s.cwd),
                            fontSize = 11.sp,
                            color = GlassMuted,
                            fontFamily = FontFamily.Monospace,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    val anchor = parseIso(s.turnStartedAt) ?: parseIso(s.lastActivity)
                    if (anchor != null) {
                        Text(formatElapsed(now - anchor), fontSize = 11.sp, color = GlassMuted)
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(
                        when (s.status) { "working" -> "Working"; "waiting" -> "Needs you"; else -> "Idle" },
                        fontSize = 12.sp,
                        color = when (s.status) { "working" -> GlassAccent; "waiting" -> GlassDanger; else -> GlassMuted },
                    )
                    Text("${compact(s.usage.input)} in · ${compact(s.usage.output)} out", fontSize = 11.sp, color = GlassMuted)
                    Spacer(Modifier.weight(1f))
                    val pending = visiblePending(s.pending).size
                    AnimatedVisibility(visible = pending > 0) {
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = GlassDanger.copy(alpha = 0.14f),
                            border = androidx.compose.foundation.BorderStroke(1.dp, GlassDanger.copy(alpha = 0.45f)),
                        ) {
                            Text(
                                "$pending needs you",
                                fontSize = 10.sp,
                                color = GlassDanger,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                            )
                        }
                    }
                }
                val w = s.context.window
                if (w != null && w > 0) {
                    val frac = (s.context.tokens.toFloat() / w).coerceIn(0f, 1f)
                    LiquidProgress(frac, Modifier.fillMaxWidth())
                    Text("context ${compact(s.context.tokens)} / ${compact(w)} · ${(frac * 100).toInt()}%", fontSize = 10.sp, color = GlassMuted)
                }
            }
        }
    }
}
