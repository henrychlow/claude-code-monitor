package com.henry.claudeoffice.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.henry.claudeoffice.Session
import com.henry.claudeoffice.Snapshot
import kotlinx.coroutines.delay

fun compact(n: Long): String = when {
    n >= 1_000_000 -> String.format("%.1fM", n / 1_000_000.0)
    n >= 1000 -> String.format("%.1fk", n / 1000.0)
    else -> n.toString()
}

fun formatElapsed(ms: Long): String {
    if (ms <= 0) return "0s"
    val s = ms / 1000
    val h = s / 3600
    val m = (s % 3600) / 60
    val sec = s % 60
    return if (h > 0) "${h}h ${m}m" else if (m > 0) "${m}m ${sec}s" else "${sec}s"
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun OfficeScreen(snapshot: Snapshot?, connection: String, onOpen: (String) -> Unit, onArchive: () -> Unit, onSettings: () -> Unit) {
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) { while (true) { delay(1000); now = System.currentTimeMillis() } }
    val sessions = snapshot?.sessions.orEmpty()

    Scaffold(
        containerColor = OfficeWall,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(containerColor = OfficeWall),
                title = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Claude Office", fontWeight = FontWeight.Bold)
                        val dot = when {
                            connection == "live" -> Color(0xFF2E7D32)
                            connection == "connecting" -> Color(0xFFF9A825)
                            else -> AlertRed
                        }
                        Canvas(Modifier.padding(start = 8.dp).height(10.dp).fillMaxWidth(0.03f)) { drawCircle(dot) }
                    }
                },
                actions = {
                    TextButton(onClick = onArchive) { Text("Archive") }
                    IconButton(onClick = onSettings) { Icon(Icons.Filled.Settings, contentDescription = "Settings") }
                },
            )
        },
    ) { pad ->
        Column(Modifier.fillMaxSize().padding(pad)) {
            if (connection != "live") {
                Text(connection, color = AlertRed, modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp), fontSize = 12.sp)
            }
            if (sessions.isEmpty()) {
                Text("No sessions working right now", modifier = Modifier.padding(24.dp), color = Ink.copy(alpha = 0.6f))
            } else {
                LazyVerticalGrid(
                    columns = GridCells.Adaptive(minSize = 160.dp),
                    modifier = Modifier.fillMaxSize().padding(8.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    items(sessions, key = { it.id }) { s ->
                        Cubicle(session = s, now = now, onClick = { onOpen(s.id) })
                    }
                }
            }
        }
    }
}

@Composable
fun Cubicle(session: Session, now: Long, onClick: () -> Unit) {
    Card(onClick = onClick) {
        Column(Modifier.fillMaxWidth().background(OfficeWallAlt)) {
            CubicleCanvas(session)
            Column(Modifier.padding(8.dp)) {
                Text(session.title, maxLines = 1, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                Text(session.project, fontSize = 11.sp, color = Ink.copy(alpha = 0.6f), maxLines = 1)
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(
                        when (session.status) { "working" -> "working"; "waiting" -> "needs you"; else -> "idle" },
                        fontSize = 11.sp,
                        color = if (session.status == "waiting") AlertRed else Ink.copy(alpha = 0.7f),
                    )
                    val anchor = parseIso(session.turnStartedAt) ?: parseIso(session.lastActivity)
                    if (anchor != null) Text(formatElapsed(now - anchor), fontSize = 11.sp, color = Ink.copy(alpha = 0.6f))
                }
                val total = session.usage.input + session.usage.output
                Text("${compact(session.usage.input)} in · ${compact(total)} tok", fontSize = 11.sp, color = Ink.copy(alpha = 0.6f))
                if (session.pending.isNotEmpty()) {
                    Text("${session.pending.size} waiting", fontSize = 11.sp, color = AlertRed, fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

@Composable
private fun CubicleCanvas(session: Session) {
    val transition = rememberInfiniteTransition(label = "blob")
    val phase by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(if (session.status == "waiting") 300 else 550), RepeatMode.Reverse),
        label = "bob",
    )
    val measurer = rememberTextMeasurer()
    Canvas(Modifier.fillMaxWidth().height(130.dp)) {
        // wall + cubicle back panel
        drawRect(OfficeWall)
        drawRoundRect(
            color = CubiclePanel,
            topLeft = Offset(size.width * 0.12f, size.height * 0.08f),
            size = Size(size.width * 0.76f, size.height * 0.62f),
            cornerRadius = CornerRadius(8.dp.toPx()),
        )
        // desk
        drawRect(
            color = DeskWood,
            topLeft = Offset(0f, size.height * 0.74f),
            size = Size(size.width, size.height * 0.26f),
        )
        // monitor
        drawRoundRect(
            color = Color(0xFF2B2A28),
            topLeft = Offset(size.width * 0.58f, size.height * 0.44f),
            size = Size(size.width * 0.26f, size.height * 0.26f),
            cornerRadius = CornerRadius(3.dp.toPx()),
        )
        if (session.status == "working") {
            val glow = (0.35f + 0.35f * phase)
            drawRect(
                color = Color(0xFF7FE3A1).copy(alpha = glow),
                topLeft = Offset(size.width * 0.60f, size.height * 0.46f),
                size = Size(size.width * 0.22f, size.height * 0.22f),
            )
        }
        // orange Claude blob
        val bobAmp = when (session.status) { "working" -> 5.dp.toPx(); "waiting" -> 12.dp.toPx(); else -> 0f }
        val dy = -bobAmp * phase
        val cx = size.width * 0.36f
        val cy = size.height * 0.55f
        translate(top = dy) {
            drawRoundRect(
                color = ClaudeOrange,
                topLeft = Offset(cx - 22.dp.toPx(), cy - 26.dp.toPx()),
                size = Size(44.dp.toPx(), 44.dp.toPx()),
                cornerRadius = CornerRadius(14.dp.toPx()),
            )
            // eyes
            drawCircle(Ink, radius = 3.dp.toPx(), center = Offset(cx - 8.dp.toPx(), cy - 6.dp.toPx()))
            drawCircle(Ink, radius = 3.dp.toPx(), center = Offset(cx + 8.dp.toPx(), cy - 6.dp.toPx()))
            // mouth
            drawLine(
                color = Ink,
                start = Offset(cx - 6.dp.toPx(), cy + 8.dp.toPx()),
                end = Offset(cx + 6.dp.toPx(), cy + 8.dp.toPx()),
                strokeWidth = 2.dp.toPx(),
            )
        }
        when (session.status) {
            "waiting" -> {
                drawCircle(AlertRed, radius = 13.dp.toPx(), center = Offset(size.width * 0.80f, size.height * 0.18f))
                drawText(measurer, "!", topLeft = Offset(size.width * 0.80f - 4.dp.toPx(), size.height * 0.18f - 16.dp.toPx()), style = TextStyle(color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold))
            }
            "idle" -> {
                drawText(measurer, "z Z", topLeft = Offset(cx + 18.dp.toPx(), cy - 46.dp.toPx()), style = TextStyle(color = Ink.copy(alpha = 0.55f), fontSize = 14.sp))
            }
        }
    }
}
