package com.henry.claudeoffice.ui

import com.henry.claudeoffice.Activity

// Pure text/history helpers shared by the home, session and archive screens.
// Shorten a macOS/Linux home directory prefix (/Users/<name> or /home/<name>) to ~.
fun prettyPath(p: String): String {
    val home = Regex("^/(?:Users|home)/[^/]+").find(p)?.value ?: return p
    return if (p == home) "~" else "~" + p.removePrefix(home)
}

fun activitySummary(a: Activity): String {
    val flat = a.text.replace(Regex("\\s+"), " ").trim()
    return when (a.kind) {
        "tool" -> "${a.tool ?: "tool"}: ${flat.take(70)}"
        "thought" -> "Thought · ${flat.take(70)}"
        "result" -> (if (a.error) "Error · " else "Result · ") + flat.take(70)
        else -> flat.take(70)
    }
}

// Exclusive end index of the activity items that belong to the user prompt at userIndex.
fun groupEnd(activity: List<Activity>, userIndex: Int): Int {
    var i = userIndex + 1
    while (i < activity.size && activity[i].kind != "user") i++
    return i
}

fun activityLabel(a: Activity): String = when (a.kind) {
    "tool" -> a.tool ?: "tool"
    "result" -> "result"
    "thought" -> "Thinking"
    "user" -> "you"
    else -> "claude"
}

data class PromptGroup(val promptIndex: Int, val items: List<Int>)

// Each user prompt with the activity that follows it until the next prompt; groups newest prompt first,
// items inside a group stay chronological. Leading orphan items (when the transcript slice cuts a prompt) come last.
fun promptGroups(activity: List<Activity>): List<PromptGroup> {
    val prompts = activity.indices.filter { activity[it].kind == "user" }
    if (prompts.isEmpty()) return if (activity.isEmpty()) emptyList() else listOf(PromptGroup(-1, activity.indices.toList()))
    val groups = mutableListOf<PromptGroup>()
    for ((i, p) in prompts.withIndex()) {
        val end = prompts.getOrNull(i + 1) ?: activity.size
        groups.add(PromptGroup(p, (p + 1 until end).toList()))
    }
    groups.reverse()
    if (prompts.first() > 0) groups.add(PromptGroup(-1, (0 until prompts.first()).toList()))
    return groups
}
