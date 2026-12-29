package com.henry.claudepulse

import android.content.Context
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

class SettingsStore(context: Context) {
    // App-private SharedPreferences; excluded from cloud backup and device transfer in manifest rules. Never log the token.
    private val prefs = context.getSharedPreferences("claude_pulse", Context.MODE_PRIVATE)

    var serverUrl: String
        get() = prefs.getString("serverUrl", null) ?: DEFAULT_URL
        set(value) = prefs.edit().putString("serverUrl", value).apply()

    var token: String
        get() = prefs.getString("token", null) ?: ""
        set(value) = prefs.edit().putString("token", value).apply()

    companion object {
        const val DEFAULT_URL = "http://100.64.0.1:8765" // Tailscale CGNAT example — set your Mac's `tailscale ip -4` in Settings
    }
}

data class BaseUrlCheck(val normalized: String?, val error: String?)

/** Normalize user input; unsupported schemes return "" rather than being prefixed with http://. */
fun normalizeBaseUrl(input: String): String {
    val raw = input.trim()
    if (raw.isEmpty()) return ""
    val sep = raw.indexOf("://")
    if (sep > 0) {
        val scheme = raw.substring(0, sep).lowercase()
        if (scheme != "http" && scheme != "https") return ""
        val rest = raw.substring(sep + 3).trimEnd('/')
        if (rest.isEmpty()) return ""
        return "$scheme://$rest"
    }
    if (sep == 0) return ""
    val hostPart = raw.trimEnd('/')
    if (hostPart.isEmpty() || hostPart.startsWith("//")) return ""
    if (hostPart.equals("http:", true) || hostPart.equals("https:", true)) return ""
    return "http://$hostPart"
}

/** Only Tailscale CGNAT, Tailscale IPv6, `*.ts.net`, or loopback may be used over cleartext HTTP. */
fun isTailnetOrLocalHost(host: String): Boolean {
    val h = host.lowercase().removePrefix("[").removeSuffix("]")
    if (h == "localhost" || h == "127.0.0.1" || h == "::1") return true
    if (h.endsWith(".ts.net")) return true
    val parts = h.split('.').mapNotNull { it.toIntOrNull() }
    if (parts.size == 4 && parts.all { it in 0..255 }) {
        return parts[0] == 100 && parts[1] in 64..127
    }
    return h.startsWith("fd7a:115c:a1e0:")
}

fun checkBaseUrl(input: String): BaseUrlCheck {
    val raw = input.trim()
    if (raw.isEmpty()) return BaseUrlCheck(null, "Enter a server URL.")
    if (raw.contains("://")) {
        val scheme = raw.substringBefore("://").lowercase()
        if (scheme != "http" && scheme != "https") {
            return BaseUrlCheck(null, "Use an http:// or https:// server URL.")
        }
    }
    val normalized = normalizeBaseUrl(raw)
    if (normalized.isEmpty()) {
        return BaseUrlCheck(null, "Enter a valid server URL, like http://100.x.y.z:8765.")
    }
    val parsed = normalized.toHttpUrlOrNull()
        ?: return BaseUrlCheck(null, "Enter a valid server URL, like http://100.x.y.z:8765.")
    if (parsed.username.isNotEmpty() || parsed.password.isNotEmpty()) {
        return BaseUrlCheck(null, "Server URL must not include a username or password.")
    }
    if (parsed.host.isBlank() || parsed.encodedQuery != null || parsed.fragment != null) {
        return BaseUrlCheck(null, "Enter a valid server URL, like http://100.x.y.z:8765.")
    }
    if (parsed.scheme == "http" && !isTailnetOrLocalHost(parsed.host)) {
        return BaseUrlCheck(null, "Use HTTPS unless the server is on Tailscale or localhost.")
    }
    return BaseUrlCheck(normalized, null)
}
