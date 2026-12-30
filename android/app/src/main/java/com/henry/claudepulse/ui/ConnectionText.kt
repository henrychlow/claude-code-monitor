package com.henry.claudepulse.ui

fun isOfflineConnection(connection: String): Boolean =
    connection.startsWith("offline") || connection == "disconnected"

fun offlineReason(connection: String): String =
    connection.removePrefix("offline:").trim().ifEmpty { "Connection failed." }

fun connectionStatusLabel(connection: String): String = when {
    connection == "live" -> "Live"
    connection == "connecting" -> "Connecting…"
    connection == "reconnecting" -> "Reconnecting…"
    connection == "no token" -> "No token saved"
    connection == "disconnected" -> "Disconnected"
    connection.startsWith("offline") -> "Offline — " + connection.removePrefix("offline:").trim().ifEmpty { "connection failed" }
    else -> connection
}
