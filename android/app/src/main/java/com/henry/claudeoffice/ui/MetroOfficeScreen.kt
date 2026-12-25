package com.henry.claudeoffice.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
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
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.henry.claudeoffice.Snapshot

@Composable
fun MetroOfficeScreen(
    snapshot: Snapshot?,
    connection: String,
    mapState: MapViewState,
    onOpen: (String) -> Unit,
    onArchive: () -> Unit,
    onSettings: () -> Unit,
) {
    val sessions = snapshot?.sessions.orEmpty()
    val placed = remember(sessions) { metroPlacements(sessions) }
    var focusStation by remember { mutableStateOf<MrtStation?>(null) }
    var pendingStation by remember { mutableStateOf<MrtStation?>(null) }
    var pickerStation by remember { mutableStateOf<MrtStation?>(null) }

    Box(Modifier.fillMaxSize().background(SpaceDark)) {
        MetroMap(
            sessions = sessions,
            state = mapState,
            focusStation = focusStation,
            onStationTap = { station, _ ->
                pendingStation = station
                focusStation = station
            },
            onFocusSettled = { pickerStation = pendingStation },
            modifier = Modifier.fillMaxSize().then(if (pickerStation != null) Modifier.blur(18.dp) else Modifier),
        )

        Row(
            Modifier.align(Alignment.TopStart).fillMaxWidth().padding(horizontal = 10.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (connection != "live") {
                Text(
                    connection,
                    color = Color(0xFFFF6B6B),
                    fontSize = 11.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.background(SpaceDark.copy(alpha = 0.72f), RoundedCornerShape(12.dp)).padding(horizontal = 10.dp, vertical = 6.dp),
                )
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
                "No trains running — no active Claude sessions",
                color = Muted,
                fontSize = 13.sp,
                modifier = Modifier.align(Alignment.Center).background(SpaceDark.copy(alpha = 0.75f), RoundedCornerShape(10.dp))
                    .padding(horizontal = 14.dp, vertical = 8.dp),
            )
        }

        if (pickerStation == null) {
            Text(
                "Drag to pan · pinch to zoom · tap a station",
                color = Muted.copy(alpha = 0.8f),
                fontSize = 10.sp,
                modifier = Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(bottom = 8.dp)
                    .background(SpaceDark.copy(alpha = 0.6f), RoundedCornerShape(10.dp)).padding(horizontal = 10.dp, vertical = 4.dp),
            )
        }

        pickerStation?.let { station ->
            val crew = placed.filter { it.station.id == station.id }.map { it.session }
            fun close() {
                pickerStation = null
                focusStation = null
            }
            Box(
                Modifier.matchParentSize().background(Color(0x99060A18)).clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                ) { close() },
                contentAlignment = Alignment.Center,
            ) {
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = PanelDark,
                    modifier = Modifier.fillMaxWidth(0.88f)
                        .border(2.dp, CrewCyan, RoundedCornerShape(20.dp))
                        .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {},
                ) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text("${station.code} · ${station.name}", color = CrewCyan, fontWeight = FontWeight.ExtraBold, fontSize = 13.sp)
                        Text("Pick a train", color = InkLight, fontWeight = FontWeight.Bold, fontSize = 19.sp)
                        Spacer(Modifier.size(6.dp))
                        if (crew.isEmpty()) {
                            Text("No trains at this station right now.", color = Muted, fontSize = 13.sp)
                        }
                        for (s in crew) {
                            Row(
                                Modifier.fillMaxWidth().clickable {
                                    close()
                                    onOpen(s.id)
                                }.padding(vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Box(Modifier.size(16.dp).background(crewColorFor(s.id), CircleShape))
                                Spacer(Modifier.width(12.dp))
                                Column(Modifier.weight(1f)) {
                                    Text(
                                        s.title.ifBlank { s.project.ifBlank { "session" } },
                                        color = InkLight,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Text(
                                        prettyPath(s.cwd),
                                        color = Muted,
                                        fontSize = 11.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                                val statusLabel = when (s.status) {
                                    "working" -> "running"
                                    "waiting" -> "held"
                                    else -> "parked"
                                }
                                Text(
                                    statusLabel,
                                    color = when (s.status) {
                                        "waiting" -> Color(0xFFFF6B6B)
                                        "working" -> CrewCyan
                                        else -> Muted
                                    },
                                    fontSize = 11.sp,
                                )
                            }
                            HorizontalDivider(color = PanelBorder)
                        }
                        Spacer(Modifier.size(4.dp))
                        TextButton(onClick = { close() }, modifier = Modifier.align(Alignment.End)) {
                            Text("Close", color = CrewCyan)
                        }
                    }
                }
            }
        }
    }
}
