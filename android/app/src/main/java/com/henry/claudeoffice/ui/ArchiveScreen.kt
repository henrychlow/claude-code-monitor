package com.henry.claudeoffice.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.henry.claudeoffice.ArchiveEntry
import com.henry.claudeoffice.Repository

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ArchiveScreen(repo: Repository, onOpen: (String) -> Unit, onBack: () -> Unit) {
    var items by remember { mutableStateOf<List<ArchiveEntry>?>(null) }
    var err by remember { mutableStateOf<String?>(null) }
    var attempt by remember { mutableStateOf(0) }
    LaunchedEffect(attempt) {
        runCatching { repo.archive() }.onSuccess { items = it; err = null }.onFailure { err = it.message ?: "Failed" }
    }
    Scaffold(
        containerColor = OfficeWall,
        topBar = {
            TopAppBar(
                title = { Text("Archive") },
                navigationIcon = { TextButton(onClick = onBack) { Text("Back") } },
            )
        },
    ) { pad ->
        when {
            err != null -> Column(Modifier.padding(pad).padding(16.dp)) {
                Text("Failed: $err", color = AlertRed)
                TextButton(onClick = { items = null; err = null; attempt++ }) { Text("Retry") }
            }
            items == null -> Text("Loading…", Modifier.padding(pad).padding(16.dp))
            items!!.isEmpty() -> Text("No archived sessions", Modifier.padding(pad).padding(16.dp), color = Ink.copy(alpha = 0.6f))
            else -> LazyColumn(Modifier.fillMaxSize().padding(pad)) {
                items(items!!, key = { it.id }) { e ->
                    Column(Modifier.fillMaxWidth().clickable { onOpen(e.id) }.padding(horizontal = 16.dp, vertical = 10.dp)) {
                        Text(e.title.ifBlank { e.id.take(8) }, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text("${e.project} · ${e.lastActivity ?: ""}", fontSize = 11.sp, color = Ink.copy(alpha = 0.6f))
                    }
                    HorizontalDivider()
                }
            }
        }
    }
}
