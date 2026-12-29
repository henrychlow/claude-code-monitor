package com.henry.claudepulse.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.material3.Text
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.TextUnit
import kotlinx.coroutines.delay
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

fun parseIso(ts: String?): Long? =
    ts?.let { runCatching { Instant.parse(it).toEpochMilli() }.getOrNull() }

private val ClockFormatter = DateTimeFormatter.ofPattern("HH:mm:ss", Locale.ROOT)

fun formatClock(ts: String?): String {
    val ms = parseIso(ts) ?: return ""
    return runCatching {
        Instant.ofEpochMilli(ms).atZone(ZoneId.systemDefault()).toLocalTime().format(ClockFormatter)
    }.getOrDefault("")
}

private val CompactUnits = listOf(
    1_000_000_000_000.0 to "T",
    1_000_000_000.0 to "B",
    1_000_000.0 to "M",
    1_000.0 to "k",
)

/** Locale-stable compact token counts: 999, 1.0k, 1.2M. Negative and huge values stay readable. */
fun compact(n: Long): String {
    if (n < 0) return if (n == Long.MIN_VALUE) "-9.2e18" else "-" + compact(-n)
    if (n == 0L) return "0"
    if (n < 1000) return n.toString()
    for ((unit, suffix) in CompactUnits) {
        if (n >= unit * 0.9995) {
            return String.format(Locale.ROOT, "%.1f%s", n / unit, suffix)
        }
    }
    return n.toString()
}

/** Elapsed duration: 12s, 3m 4s, 2h 5m, 4d 3h. */
fun formatElapsed(ms: Long): String {
    if (ms <= 0) return "0s"
    val s = ms / 1000
    val days = s / 86_400
    val h = (s % 86_400) / 3600
    val m = (s % 3600) / 60
    val sec = s % 60
    return when {
        days > 0 -> "${days}d ${h}h"
        h > 0 -> "${h}h ${m}m"
        m > 0 -> "${m}m ${sec}s"
        else -> "${sec}s"
    }
}

/** Archive timestamp: "Today, 10:05", "Yesterday, 22:10", "Dec 25", or "Dec 25, 2025". */
fun formatArchiveDate(
    ts: String?,
    nowMs: Long = System.currentTimeMillis(),
    zone: ZoneId = ZoneId.systemDefault(),
): String {
    val ms = parseIso(ts) ?: return ""
    val stamp = Instant.ofEpochMilli(ms).atZone(zone)
    val now = Instant.ofEpochMilli(nowMs).atZone(zone)
    val date = stamp.toLocalDate()
    val today = now.toLocalDate()
    return when {
        date == today -> "Today, " + stamp.toLocalTime().format(DateTimeFormatter.ofPattern("HH:mm", Locale.ROOT))
        date == today.minusDays(1) -> "Yesterday, " + stamp.toLocalTime().format(DateTimeFormatter.ofPattern("HH:mm", Locale.ROOT))
        date.year == today.year -> stamp.format(DateTimeFormatter.ofPattern("MMM d", Locale.ROOT))
        else -> stamp.format(DateTimeFormatter.ofPattern("MMM d, yyyy", Locale.ROOT))
    }
}

/**
 * Formatted elapsed time that only recomposes its own caller when the rendered text changes.
 * Keeps per-second ticking out of list/card composition.
 */
@Composable
fun rememberElapsedText(anchorMs: Long?, running: Boolean = true): String {
    if (anchorMs == null) return "—"
    var text by remember(anchorMs) {
        mutableStateOf(formatElapsed((System.currentTimeMillis() - anchorMs).coerceAtLeast(0)))
    }
    LaunchedEffect(anchorMs, running) {
        fun update() {
            val next = formatElapsed((System.currentTimeMillis() - anchorMs).coerceAtLeast(0))
            if (next != text) text = next
        }
        update()
        if (!running) return@LaunchedEffect
        while (true) {
            delay(1000)
            update()
        }
    }
    return text
}

/** Single-row tabular elapsed text; only this label recomposes when a second ticks. */
@Composable
fun ElapsedText(
    anchorMs: Long?,
    fontSize: TextUnit,
    color: Color,
    modifier: Modifier = Modifier,
    running: Boolean = true,
) {
    val text = rememberElapsedText(anchorMs, running)
    Text(
        text,
        modifier = modifier,
        fontSize = fontSize,
        color = color,
        style = GlassTabularNums,
        maxLines = 1,
    )
}
