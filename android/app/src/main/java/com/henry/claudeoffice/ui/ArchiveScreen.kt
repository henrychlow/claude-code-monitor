package com.henry.claudeoffice.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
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
import androidx.compose.ui.graphics.Color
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
    var items by remember { mutableStateOf<List<ArchiveEntry>?>(null) }
    var err by remember { mutableStateOf<String?>(null) }
    var attempt by remember { mutableStateOf(0) }
    LaunchedEffect(attempt) {
        runCatching { repo.archive() }.onSuccess { items = it; err = null }.onFailure { err = it.message ?: "Failed" }
    }
    Scaffold(
        containerColor = Color.Transparent,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        topBar = {
            TopAppBar(
                windowInsets = WindowInsets(0, 0, 0, 0),
                colors = TopAppBarDefaults.topAppBarColors(containerColor = Color.Transparent, titleContentColor = GlassText),
                title = { Text("Archive", fontWeight = FontWeight.SemiBold, color = GlassText) },
                navigationIcon = { GlassTextButton("Back", onBack, modifier = Modifier.padding(start = 6.dp), color = GlassText.copy(alpha = 0.85f), fontSize = 13.sp) },
            )
        },
    ) { pad ->
        when {
            err != null -> Column(Modifier.padding(pad).padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Failed: $err", color = MaterialTheme.colorScheme.error, fontSize = 13.sp)
                GlassButton(text = "Retry", style = GlassButtonStyle.Secondary, onClick = { items = null; err = null; attempt++ })
            }
            items == null -> Text("Loading…", color = GlassMuted, modifier = Modifier.padding(pad).padding(16.dp))
            items!!.isEmpty() -> Text("No archived sessions", color = GlassMuted, modifier = Modifier.padding(pad).padding(16.dp))
            else -> LazyColumn(
                Modifier.fillMaxSize().padding(pad).navigationBarsPadding(),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                items(items!!, key = { it.id }) { e ->
                    GlassSurface(
                        shape = RoundedCornerShape(18.dp),
                        contentPadding = PaddingValues(14.dp),
                        onClick = { onOpen(e.id) },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(Modifier.width(2.dp))
                            Column(Modifier.weight(1f)) {
                                Text(
                                    e.title.ifBlank { e.id.take(8) },
                                    color = GlassText,
                                    fontWeight = FontWeight.Medium,
                                    fontSize = 14.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    prettyPath(e.cwd).ifBlank { e.project },
                                    fontFamily = FontFamily.Monospace,
                                    fontSize = 11.sp,
                                    color = GlassMuted,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            Spacer(Modifier.width(8.dp))
                        }
                    }
                }
            }
        }
    }
}
