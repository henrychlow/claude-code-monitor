package com.henry.claudeoffice.ui

import java.time.Instant

fun parseIso(ts: String?): Long? =
    ts?.let { runCatching { Instant.parse(it).toEpochMilli() }.getOrNull() }

fun formatClock(ts: String?): String {
    val ms = parseIso(ts) ?: return ""
    return runCatching {
        java.time.Instant.ofEpochMilli(ms).atZone(java.time.ZoneId.systemDefault()).toLocalTime()
            .format(java.time.format.DateTimeFormatter.ofPattern("HH:mm:ss"))
    }.getOrDefault("")
}
