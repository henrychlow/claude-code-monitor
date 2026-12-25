package com.henry.claudeoffice.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.henry.claudeoffice.ArchiveEntry
import com.henry.claudeoffice.Repository

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ArchiveScreen(repo: Repository, onOpen: (String) -> Unit, onBack: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    var items by remember { mutableStateOf<List<ArchiveEntry>?>(null) }
    var err by remember { mutableStateOf<String?>(null) }
    var attempt by remember { mutableStateOf(0) }
    LaunchedEffect(attempt) {
        runCatching { repo.archive() }.onSuccess { items = it; err = null }.onFailure { err = it.message ?: "Failed" }
    }
    Scaffold(
        containerColor = cs.background,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        topBar = {
            TopAppBar(
                windowInsets = WindowInsets(0, 0, 0, 0),
                colors = TopAppBarDefaults.topAppBarColors(containerColor = cs.background, titleContentColor = cs.onSurface),
                title = { Text("Archive", fontWeight = FontWeight.SemiBold) },
                navigationIcon = { TextButton(onClick = onBack) { Text("Back", color = cs.onSurfaceVariant) } },
            )
        },
    ) { pad ->
        when {
            err != null -> Column(Modifier.padding(pad).padding(16.dp)) {
                Text("Failed: $err", color = cs.error, fontSize = 13.sp)
                TextButton(onClick = { items = null; err = null; attempt++ }) { Text("Retry", color = cs.primary) }
            }
            items == null -> Text("Loading…", color = cs.onSurfaceVariant, modifier = Modifier.padding(pad).padding(16.dp))
            items!!.isEmpty() -> Text("No archived sessions", color = cs.onSurfaceVariant, modifier = Modifier.padding(pad).padding(16.dp))
            else -> LazyColumn(Modifier.fillMaxSize().padding(pad).navigationBarsPadding()) {
                items(items!!, key = { it.id }) { e ->
                    Row(
                        Modifier.fillMaxWidth().clickable { onOpen(e.id) }.padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(Modifier.size(7.dp).background(cs.onSurfaceVariant, CircleShape))
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(
                                e.title.ifBlank { e.id.take(8) },
                                color = cs.onSurface,
                                fontWeight = FontWeight.Medium,
                                fontSize = 14.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                prettyPath(e.cwd).ifBlank { e.project },
                                fontFamily = FontFamily.Monospace,
                                fontSize = 11.sp,
                                color = cs.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                    HorizontalDivider(color = cs.outline)
                }
            }
        }
    }
}
