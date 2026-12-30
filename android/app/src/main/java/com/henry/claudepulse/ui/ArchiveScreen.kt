package com.henry.claudepulse.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.henry.claudepulse.ActionViewModel
import com.henry.claudepulse.ArchiveEntry
import com.henry.claudepulse.Repository
import com.henry.claudepulse.apiErrorText
import com.henry.claudepulse.sessionTitle
import kotlinx.coroutines.CancellationException

private fun archiveError(e: Throwable): String =
    apiErrorText(e, "Couldn't load archive.", mapOf(401 to "Token was rejected."))

@Composable
fun ArchiveScreen(
    repo: Repository,
    actions: ActionViewModel,
    onOpen: (String) -> Unit,
    onBack: () -> Unit,
    listState: LazyListState = rememberLazyListState(),
) {
    var items by remember { mutableStateOf(actions.archiveItems) }
    var err by remember { mutableStateOf(if (actions.archiveItems == null) actions.archiveError else null) }
    var attempt by rememberSaveable { mutableIntStateOf(0) }
    LaunchedEffect(attempt) {
        // Cached archive rows are shown immediately on re-entry; only fetch when empty or on explicit retry.
        if (items != null) return@LaunchedEffect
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
    val loaded = items
    val keys = remember(loaded) { stableItemKeys("archive", loaded.orEmpty().map { it.id }) }
    GlassScreenScaffold(
        modifier = Modifier.fillMaxSize().navigationBarsPadding(),
        header = {
            GlassHeaderRow {
                GlassTextButton(
                    "Back",
                    onBack,
                    color = GlassText.copy(alpha = 0.9f),
                    contentDescription = "Back to sessions",
                    contentPadding = PaddingValues(horizontal = 0.dp, vertical = RowGap),
                    alignStart = true,
                )
                Spacer(Modifier.width(RowGap))
                GlassHeaderTitle("Archive")
            }
        },
    ) { pad ->
        Box(
            Modifier.fillMaxSize(),
            contentAlignment = Alignment.TopCenter,
        ) {
            when {
                err != null -> Box(
                    Modifier.fillMaxSize()
                        .verticalScroll(rememberScrollState())
                        .padding(top = pad.calculateTopPadding())
                        .padding(horizontal = Gutter, vertical = 24.dp),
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
                    Modifier.fillMaxSize()
                        .verticalScroll(rememberScrollState())
                        .padding(top = pad.calculateTopPadding())
                        .padding(horizontal = Gutter, vertical = 24.dp),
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
                    Modifier.fillMaxSize()
                        .verticalScroll(rememberScrollState())
                        .padding(top = pad.calculateTopPadding())
                        .padding(horizontal = Gutter, vertical = 24.dp),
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
                    contentPadding = PaddingValues(
                        start = Gutter,
                        end = Gutter,
                        top = pad.calculateTopPadding() + ItemGap,
                        bottom = ItemGap,
                    ),
                    verticalArrangement = Arrangement.spacedBy(ItemGap),
                ) {
                    itemsIndexed(loaded, key = { idx, _ -> keys[idx] }) { _, entry ->
                        ArchiveRow(entry, onOpen = { onOpen(entry.id) })
                    }
                }
            }
        }
    }
}

@Composable
private fun ArchiveRow(entry: ArchiveEntry, onOpen: () -> Unit) {
    val title = sessionTitle(entry.title, entry.project, entry.id.take(8).ifBlank { "Session" })
    val path = sessionPath(entry.cwd, entry.project)
    val date = formatArchiveDate(entry.lastActivity)
    GlassSurface(
        shape = RoundedCornerShape(RadiusXxl),
        contentPadding = PaddingValues(CardPad),
        onClick = onOpen,
        onClickLabel = "Open session",
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(
                    title,
                    color = GlassText,
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (path.isNotBlank()) {
                    Text(
                        path,
                        style = GlassMonoSmall,
                        color = GlassMuted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            Spacer(Modifier.width(ItemGap))
            Column(horizontalAlignment = Alignment.End) {
                if (date.isNotBlank()) {
                    Text(
                        date,
                        style = MaterialTheme.typography.bodySmall,
                        color = GlassMuted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Text(
                    "Idle",
                    style = MaterialTheme.typography.bodySmall,
                    color = GlassMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}
