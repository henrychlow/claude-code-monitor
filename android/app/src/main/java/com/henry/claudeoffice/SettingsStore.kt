package com.henry.claudeoffice

import android.content.Context

class SettingsStore(context: Context) {
    private val prefs = context.getSharedPreferences("claude_office", Context.MODE_PRIVATE)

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
    return if (t.startsWith("http://") || t.startsWith("https://")) t else "http://$t"
}
