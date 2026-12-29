package com.henry.claudepulse

import android.content.Context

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

fun normalizeBaseUrl(input: String): String {
    val t = input.trim().trimEnd('/')
    if (t.isEmpty()) return ""
    val sep = t.indexOf("://")
    if (sep > 0) {
        val scheme = t.substring(0, sep).lowercase()
        if (scheme == "http" || scheme == "https") {
            return "$scheme://${t.substring(sep + 3)}"
        }
        return "http://$t"
    }
    return "http://$t"
}
