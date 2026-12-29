package com.henry.claudepulse.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.henry.claudepulse.ActionViewModel
import com.henry.claudepulse.ApiException
import com.henry.claudepulse.ArchiveEntry
import com.henry.claudepulse.Repository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.collect

private fun archiveError(e: Throwable): String = when {
    e is ApiException && e.code == 401 -> "Token was rejected."
    else -> e.shortMessage("Couldn't load archive.")
}

@Composable
fun ArchiveScreen(repo: Repository, actions: ActionViewModel, onOpen: (String) -> Unit, onBack: () -> Unit) {
    var items by remember { mutableStateOf(actions.archiveItems) }
    var err by remember { mutableStateOf(if (actions.archiveItems == null) actions.archiveError else null) }
    var attempt by rememberSaveable { mutableIntStateOf(0) }
    val listState = rememberLazyListState(
        initialFirstVisibleItemIndex = actions.archiveScrollIndex,
        initialFirstVisibleItemScrollOffset = actions.archiveScrollOffset,
    )
    LaunchedEffect(listState) {
        snapshotFlow { listState.firstVisibleItemIndex to listState.firstVisibleItemScrollOffset }
            .collect { (index, offset) ->
                actions.archiveScrollIndex = index
                actions.archiveScrollOffset = offset
            }
    }
    LaunchedEffect(attempt) {
        try {
            val fresh = repo.archive()
            items = fresh
            err = null
            actions.archiveItems = fresh
            actions.archiveError = null
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            // Keep cached rows visible if a background refresh fails; only surface error when empty.
            if (items == null) {
                val message = archiveError(e)
                err = message
                actions.archiveError = message
            }
        }
    }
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
                        GlassTextButton(
                            "Back",
                            onBack,
                            color = GlassText.copy(alpha = 0.9f),
                            fontSize = 13.sp,
                            contentDescription = "Back to sessions",
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            "Archive",
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 20.sp,
                            color = GlassText,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        },
    ) { pad ->
        Box(
            Modifier.fillMaxSize().padding(pad).navigationBarsPadding(),
            contentAlignment = Alignment.TopCenter,
        ) {
            val loaded = items
            when {
                err != null -> Box(
                    Modifier.fillMaxSize().padding(horizontal = Gutter, vertical = 24.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    GlassStateView(
                        title = "Couldn't load archive",
                        body = err.orEmpty(),
                        modifier = Modifier.widthIn(max = 360.dp).fillMaxWidth(),
                        dotColor = GlassDanger,
                        animateDot = false,
                        actionLabel = "Retry",
                        onAction = {
                            items = null
                            err = null
                            actions.archiveError = null
                            attempt += 1
                        },
                    )
                }
                loaded == null -> Box(
                    Modifier.fillMaxSize().padding(horizontal = Gutter, vertical = 24.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    GlassStateView(
                        title = "Loading archive…",
                        body = "Reading session history from your Mac.",
                        modifier = Modifier.widthIn(max = 360.dp).fillMaxWidth(),
                        dotColor = GlassAccent,
                    )
                }
                loaded.isEmpty() -> Box(
                    Modifier.fillMaxSize().padding(horizontal = Gutter, vertical = 24.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    GlassStateView(
                        title = "No archived sessions",
                        body = "Older sessions appear here after 30 minutes of inactivity.",
                        modifier = Modifier.widthIn(max = 360.dp).fillMaxWidth(),
                        dotColor = GlassMuted,
                        animateDot = false,
                    )
                }
                else -> LazyColumn(
                    Modifier.fillMaxHeight().widthIn(max = ContentMaxWidth).fillMaxWidth(),
                    state = listState,
                    contentPadding = PaddingValues(horizontal = Gutter, vertical = ItemGap),
                    verticalArrangement = Arrangement.spacedBy(ItemGap),
                ) {
                    items(loaded, key = { it.id }) { entry ->
                        ArchiveRow(entry, onOpen = { onOpen(entry.id) })
                    }
                }
            }
        }
    }
}

@Composable
private fun ArchiveRow(entry: ArchiveEntry, onOpen: () -> Unit) {
    val title = entry.title.ifBlank { entry.id.take(8) }
    val path = prettyPath(entry.cwd).ifBlank { entry.project }
    val date = formatArchiveDate(entry.lastActivity)
    val cardLabel = listOfNotNull(title, path.ifBlank { null }, date.ifBlank { null }, "Idle").joinToString(", ")
    GlassSurface(
        shape = RoundedCornerShape(22.dp),
        contentPadding = PaddingValues(CardPad),
        onClick = onOpen,
        modifier = Modifier.fillMaxWidth().semantics { contentDescription = cardLabel },
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(
                    title,
                    color = GlassText,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 16.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (path.isNotBlank()) {
                    Text(
                        path,
                        fontFamily = FontFamily.Monospace,
                        fontSize = 11.sp,
                        color = GlassMuted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            Spacer(Modifier.width(12.dp))
            Column(horizontalAlignment = Alignment.End) {
                if (date.isNotBlank()) {
                    Text(date, fontSize = 11.sp, color = GlassMuted, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                Text("Idle", fontSize = 11.sp, color = GlassMuted, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}
