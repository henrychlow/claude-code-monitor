package com.henry.claudeoffice.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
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

@Composable
fun OfficeScreen(snapshot: Snapshot?, connection: String, onOpen: (String) -> Unit, onArchive: () -> Unit, onSettings: () -> Unit) {
    val sessions = snapshot?.sessions.orEmpty()
    var chooser by remember { mutableStateOf<Pair<String, List<Session>>?>(null) }
    val dotColor = when {
        connection == "live" -> Color(0xFF4CD964)
        connection == "connecting" -> Color(0xFFF5C542)
        else -> AlertRed
    }

    Box(Modifier.fillMaxSize().background(SpaceDark)) {
        SkeldMap(sessions = sessions, onPickRoom = { roomLabel, list ->
            if (list.size == 1) onOpen(list[0].id) else chooser = roomLabel to list
        })

        Row(
            Modifier.align(Alignment.TopStart).fillMaxWidth().padding(horizontal = 10.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(
                Modifier.background(SpaceDark.copy(alpha = 0.72f), RoundedCornerShape(16.dp)).padding(horizontal = 10.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(Modifier.size(9.dp).background(dotColor, CircleShape))
                Spacer(Modifier.width(6.dp))
                Text("THE SKELD", fontWeight = FontWeight.ExtraBold, fontSize = 13.sp, color = InkLight)
                if (connection != "live") {
                    Spacer(Modifier.width(8.dp))
                    Text(
                        connection,
                        color = AlertRed,
                        fontSize = 11.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            Spacer(Modifier.weight(1f))
            TextButton(
                onClick = onArchive,
                contentPadding = PaddingValues(horizontal = 8.dp),
                modifier = Modifier.background(SpaceDark.copy(alpha = 0.72f), RoundedCornerShape(14.dp)),
            ) { Text("Archive", fontSize = 12.sp, color = InkLight) }
            Spacer(Modifier.width(6.dp))
            IconButton(
                onClick = onSettings,
                modifier = Modifier.size(40.dp).background(SpaceDark.copy(alpha = 0.72f), CircleShape),
            ) {
                Icon(Icons.Filled.Settings, contentDescription = "Settings", tint = InkLight, modifier = Modifier.size(20.dp))
            }
        }

        if (snapshot != null && sessions.isEmpty()) {
            Text(
                "No crew aboard — no active Claude sessions",
                color = Muted,
                fontSize = 13.sp,
                modifier = Modifier.align(Alignment.Center).background(SpaceDark.copy(alpha = 0.75f), RoundedCornerShape(10.dp))
                    .padding(horizontal = 14.dp, vertical = 8.dp),
            )
        }

        Text(
            "Drag to pan · pinch to zoom · tap a room",
            color = Muted.copy(alpha = 0.8f),
            fontSize = 10.sp,
            modifier = Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(bottom = 8.dp)
                .background(SpaceDark.copy(alpha = 0.6f), RoundedCornerShape(10.dp)).padding(horizontal = 10.dp, vertical = 4.dp),
        )
    }

    chooser?.let { (room, list) ->
        AlertDialog(
            onDismissRequest = { chooser = null },
            containerColor = PanelDark,
            titleContentColor = InkLight,
            textContentColor = InkLight,
            title = { Text("$room — pick a crewmate") },
            confirmButton = { TextButton(onClick = { chooser = null }) { Text("Close", color = CrewCyan) } },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    for (s in list) {
                        Row(
                            Modifier.fillMaxWidth().clickable {
                                chooser = null
                                onOpen(s.id)
                            }.padding(vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Box(Modifier.size(14.dp).background(crewColorFor(s.id), CircleShape))
                            Spacer(Modifier.width(10.dp))
                            Column(Modifier.weight(1f)) {
                                Text(s.title.ifBlank { s.project.ifBlank { "session" } }, color = InkLight, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(prettyPath(s.cwd), color = Muted, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }
                }
            },
        )
    }
}
