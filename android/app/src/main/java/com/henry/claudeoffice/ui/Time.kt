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

fun compact(n: Long): String = when {
    n >= 1_000_000 -> String.format("%.1fM", n / 1_000_000.0)
    n >= 1000 -> String.format("%.1fk", n / 1000.0)
    else -> n.toString()
}

fun formatElapsed(ms: Long): String {
    if (ms <= 0) return "0s"
    val s = ms / 1000
    val h = s / 3600
    val m = (s % 3600) / 60
    val sec = s % 60
    return if (h > 0) "${h}h ${m}m" else if (m > 0) "${m}m ${sec}s" else "${sec}s"
}
