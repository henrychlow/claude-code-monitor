package com.henry.claudeoffice.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.henry.claudeoffice.Session
import com.henry.claudeoffice.Snapshot
import com.henry.claudeoffice.visiblePending
import kotlinx.coroutines.delay

@Composable
fun OfficeScreen(snapshot: Snapshot?, connection: String, onOpen: (String) -> Unit, onArchive: () -> Unit, onSettings: () -> Unit) {
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(1000)
            now = System.currentTimeMillis()
        }
    }
    val sessions = snapshot?.sessions.orEmpty()
    val dotColor = when {
        connection == "live" -> Color(0xFF2E7D32)
        connection == "connecting" -> Color(0xFFF9A825)
        else -> AlertRed
    }

    Column(Modifier.fillMaxSize().background(OfficeWall)) {
        Row(
            Modifier.fillMaxWidth().padding(start = 10.dp, end = 2.dp, top = 4.dp, bottom = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(Modifier.size(9.dp).background(dotColor, CircleShape))
            Spacer(Modifier.width(6.dp))
            Text("Claude Office", fontWeight = FontWeight.Bold, fontSize = 15.sp)
            if (connection != "live") {
                Spacer(Modifier.width(8.dp))
                Text(connection, color = AlertRed, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                Spacer(Modifier.weight(1f))
            } else {
                Spacer(Modifier.weight(1f))
            }
            TextButton(onClick = onArchive, contentPadding = PaddingValues(horizontal = 8.dp)) { Text("Archive", fontSize = 12.sp) }
            IconButton(onClick = onSettings, modifier = Modifier.size(40.dp)) {
                Icon(Icons.Filled.Settings, contentDescription = "Settings")
            }
        }

        if (sessions.isEmpty()) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text("No sessions working right now", color = Ink.copy(alpha = 0.55f))
            }
        } else {
            BoxWithConstraints(Modifier.fillMaxSize()) {
                val n = sessions.size
                val portrait = maxWidth < maxHeight
                val cols = when {
                    n == 1 -> 1
                    portrait -> if (n <= 2) 1 else if (n <= 6) 2 else 3
                    else -> if (n <= 2) 2 else 3
                }
                val rows = (n + cols - 1) / cols
                Column(Modifier.fillMaxSize()) {
                    for (r in 0 until rows) {
                        val start = r * cols
                        val rowItems = sessions.subList(start, minOf(start + cols, n))
                        Row(Modifier.fillMaxWidth().weight(1f)) {
                            rowItems.forEach { s ->
                                Box(Modifier.weight(1f).fillMaxHeight()) {
                                    OfficeCubicle(session = s, now = now, onClick = { onOpen(s.id) })
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun OfficeCubicle(session: Session, now: Long, onClick: () -> Unit) {
    val style = remember(session.id) { styleFor(session.id) }
    Box(Modifier.fillMaxSize().background(Color.White).clickable(onClick = onClick)) {
        CubicleScene(session, style, Modifier.fillMaxSize())

        Column(
            Modifier.align(Alignment.TopStart).padding(start = 8.dp, top = 8.dp, end = 8.dp)
                .background(Color.White.copy(alpha = 0.84f), RoundedCornerShape(10.dp))
                .padding(horizontal = 8.dp, vertical = 5.dp),
        ) {
            Text(
                session.title.ifBlank { session.project.ifBlank { "session" } },
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (session.project.isNotBlank()) {
                Text(session.project, fontSize = 10.sp, color = Ink.copy(alpha = 0.6f), maxLines = 1)
            }
        }

        Row(Modifier.align(Alignment.BottomStart).fillMaxWidth().padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
            val statusColor = when (session.status) {
                "working" -> Color(0xFF2E7D32)
                "waiting" -> AlertRed
                else -> Ink.copy(alpha = 0.65f)
            }
            val statusLabel = when (session.status) {
                "working" -> "working"
                "waiting" -> "needs you"
                else -> "idle"
            }
            Text(
                statusLabel,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                color = statusColor,
                modifier = Modifier.background(Color.White.copy(alpha = 0.84f), RoundedCornerShape(6.dp)).padding(horizontal = 6.dp, vertical = 2.dp),
            )
            Spacer(Modifier.weight(1f))
            val anchor = parseIso(session.turnStartedAt) ?: parseIso(session.lastActivity)
            val elapsed = anchor?.let { formatElapsed(now - it) }
            val pending = visiblePending(session.pending).size
            val total = session.usage.input + session.usage.output
            Text(
                buildString {
                    if (pending > 0) append("$pending waiting · ")
                    if (elapsed != null) append("$elapsed · ")
                    append("${compact(total)} tok")
                },
                fontSize = 10.sp,
                color = Ink,
                maxLines = 1,
                modifier = Modifier.background(Color.White.copy(alpha = 0.84f), RoundedCornerShape(6.dp)).padding(horizontal = 6.dp, vertical = 2.dp),
            )
        }
    }
}
