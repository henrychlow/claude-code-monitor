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

    var themeKey: String
        get() = prefs.getString("theme", null) ?: AppTheme.MINIMAL.key
        set(value) = prefs.edit().putString("theme", value).apply()

    companion object {
        const val DEFAULT_URL = "http://100.x.y.z:8765"
    }
}

fun normalizeBaseUrl(input: String): String {
    val t = input.trim().trimEnd('/')
    return if (t.startsWith("http://") || t.startsWith("https://")) t else "http://$t"
}

enum class AppTheme(val key: String, val label: String, val blurb: String) {
    MINIMAL("minimal", "Minimal", "Clean session list with subtle motion — no cartoons"),
    METRO("metro", "Train network", "Singapore MRT — trains run tasks, idle at the depot"),
    SPACESHIP("spaceship", "Among Us spaceship", "Crewmates do tasks on the Skeld, idle in the cafeteria"),
    CUBICLES("cubicles", "Office cubicles", "Claude mascots at their desks with accessories"),
    ;

    companion object {
        fun fromKey(k: String?): AppTheme = entries.firstOrNull { it.key == k } ?: MINIMAL
    }
}
