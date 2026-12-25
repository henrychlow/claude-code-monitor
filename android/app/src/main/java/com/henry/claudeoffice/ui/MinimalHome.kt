package com.henry.claudeoffice.ui

import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.fadeIn
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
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
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.henry.claudeoffice.Session
import com.henry.claudeoffice.Snapshot
import com.henry.claudeoffice.visiblePending
import kotlinx.coroutines.delay

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun MinimalHomeScreen(
    snapshot: Snapshot?,
    connection: String,
    onOpen: (String) -> Unit,
    onArchive: () -> Unit,
    onSettings: () -> Unit,
) {
    val cs = MaterialTheme.colorScheme
    val sessions = snapshot?.sessions.orEmpty()
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(1000)
            now = System.currentTimeMillis()
        }
    }

    Scaffold(
        containerColor = cs.background,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        topBar = {
            TopAppBar(
                windowInsets = WindowInsets(0, 0, 0, 0),
                colors = TopAppBarDefaults.topAppBarColors(containerColor = cs.background, titleContentColor = cs.onSurface),
                title = {
                    Column {
                        Text("Sessions", fontWeight = FontWeight.SemiBold, fontSize = 20.sp)
                        ConnectionLine(connection)
                    }
                },
                actions = {
                    TextButton(onClick = onArchive) { Text("Archive", color = cs.onSurfaceVariant, fontSize = 13.sp) }
                    IconButton(onClick = onSettings) {
                        Icon(Icons.Filled.Settings, contentDescription = "Settings", tint = cs.onSurfaceVariant)
                    }
                },
            )
        },
    ) { pad ->
        if (snapshot != null && sessions.isEmpty()) {
            Box(Modifier.fillMaxSize().padding(pad), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    BreathingDot()
                    Spacer(Modifier.height(16.dp))
                    Text("No active sessions", color = cs.onSurface, fontSize = 16.sp, fontWeight = FontWeight.Medium)
                    Spacer(Modifier.height(4.dp))
                    Text("Sessions appear here when Claude Code is running", color = cs.onSurfaceVariant, fontSize = 12.sp)
                }
            }
        } else {
            LazyColumn(
                Modifier.fillMaxSize().padding(pad),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                itemsIndexed(sessions, key = { _, s -> s.id }) { idx, s ->
                    MinimalSessionCard(s, idx, now, Modifier.animateItemPlacement()) { onOpen(s.id) }
                }
            }
        }
    }
}

@Composable
private fun ConnectionLine(connection: String) {
    val cs = MaterialTheme.colorScheme
    val label = when {
        connection == "live" -> "Live"
        connection == "connecting" -> "Connecting…"
        connection.startsWith("offline") -> "Offline — ${connection.removePrefix("offline: ")}"
        else -> "Disconnected"
    }
    Crossfade(targetState = label, label = "connection") { text ->
        Row(verticalAlignment = Alignment.CenterVertically) {
            PulsingDot(if (connection == "live") cs.primary else cs.error, pulse = connection == "live" || connection == "connecting")
            Spacer(Modifier.width(6.dp))
            Text(text, color = cs.onSurfaceVariant, fontSize = 11.sp)
        }
    }
}

@Composable
private fun PulsingDot(color: Color, pulse: Boolean, size: Int = 7) {
    val trans = rememberInfiniteTransition(label = "dot")
    val alpha by trans.animateFloat(
        initialValue = 0.35f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(1200), RepeatMode.Reverse),
        label = "pulse",
    )
    Box(Modifier.size(size.dp).background(color.copy(alpha = if (pulse) alpha else 1f), CircleShape))
}

@Composable
private fun BreathingDot() {
    val cs = MaterialTheme.colorScheme
    val trans = rememberInfiniteTransition(label = "empty")
    val a by trans.animateFloat(0.25f, 1f, infiniteRepeatable(tween(1600), RepeatMode.Reverse), label = "a")
    Box(Modifier.size(10.dp).background(cs.primary.copy(alpha = a), CircleShape))
}

@Composable
private fun MinimalSessionCard(s: Session, index: Int, now: Long, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    var visible by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { visible = true }
    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(tween(280, delayMillis = index * 40)) +
            slideInVertically(spring(stiffness = 300f, dampingRatio = 0.85f)) { it / 8 },
    ) {
        Surface(
            shape = RoundedCornerShape(14.dp),
            color = cs.surface,
            border = BorderStroke(1.dp, cs.outline),
            modifier = modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).clickable(onClick = onClick)
                .animateContentSize(),
        ) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    val statusColor = when (s.status) {
                        "working" -> cs.primary
                        "waiting" -> cs.error
                        else -> cs.onSurfaceVariant
                    }
                    PulsingDot(statusColor, pulse = s.status != "idle", size = 8)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(
                            s.title.ifBlank { s.project.ifBlank { "session" } },
                            fontSize = 16.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = cs.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            prettyPath(s.cwd),
                            fontSize = 11.sp,
                            color = cs.onSurfaceVariant,
                            fontFamily = FontFamily.Monospace,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    val anchor = parseIso(s.turnStartedAt) ?: parseIso(s.lastActivity)
                    if (anchor != null) {
                        Text(formatElapsed(now - anchor), fontSize = 11.sp, color = cs.onSurfaceVariant)
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(
                        when (s.status) { "working" -> "Working"; "waiting" -> "Needs you"; else -> "Idle" },
                        fontSize = 12.sp,
                        color = when (s.status) { "working" -> cs.primary; "waiting" -> cs.error; else -> cs.onSurfaceVariant },
                    )
                    Text("${compact(s.usage.input)} in · ${compact(s.usage.output)} out", fontSize = 11.sp, color = cs.onSurfaceVariant)
                    Spacer(Modifier.weight(1f))
                    val pending = visiblePending(s.pending).size
                    AnimatedVisibility(visible = pending > 0) {
                        Surface(shape = RoundedCornerShape(6.dp), color = cs.error.copy(alpha = 0.12f), border = BorderStroke(1.dp, cs.error.copy(alpha = 0.4f))) {
                            Text(
                                "$pending needs you",
                                fontSize = 10.sp,
                                color = cs.error,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                            )
                        }
                    }
                }
                val w = s.context.window
                if (w != null && w > 0) {
                    val frac by androidx.compose.animation.core.animateFloatAsState(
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
                    Text("context ${compact(s.context.tokens)} / ${compact(w)} · ${(frac * 100).toInt()}%", fontSize = 10.sp, color = cs.onSurfaceVariant)
                }
            }
        }
    }
}
