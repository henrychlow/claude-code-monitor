package com.henry.claudepulse.ui

import com.henry.claudepulse.Activity

// Pure text/history helpers shared by the home, session and archive screens.
private val HomePrefix = Regex("^/(?:Users|home)/[^/]+")

// Shorten a macOS/Linux home directory prefix (/Users/<name> or /home/<name>) to ~.
fun prettyPath(p: String): String {
    val home = HomePrefix.find(p)?.value ?: return p
    return if (p == home) "~" else "~" + p.removePrefix(home)
}

fun sessionPath(cwd: String?, project: String?): String =
    prettyPath(cwd.orEmpty()).ifBlank { project.orEmpty() }

/** Unique stable LazyColumn keys even when ids are blank or duplicated. */
fun stableItemKeys(prefix: String, ids: List<String>): List<String> {
    val counts = ids.groupingBy { it }.eachCount()
    return ids.mapIndexed { index, id ->
        if (id.isNotBlank() && counts[id] == 1) "$prefix:id:$id" else "$prefix:idx:$index"
    }
}

private const val SummaryLimit = 70

private fun preview(s: String, limit: Int = SummaryLimit): String {
    if (s.length <= limit) return s
    var cut = limit - 1
    if (cut > 0 && s[cut - 1].isHighSurrogate()) cut--
    return s.substring(0, cut).trimEnd() + "…"
}

fun activitySummary(a: Activity): String {
    val flat = a.text.replace(Regex("\\s+"), " ").trim()
    return when (a.kind) {
        "tool" -> "${a.tool ?: "tool"}: ${preview(flat)}"
        "thought" -> "Thought · ${preview(flat)}"
        "result" -> (if (a.error) "Error · " else "Result · ") + preview(flat)
        else -> preview(flat)
    }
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

/**
 * Stable per-item identities for expansion state. Keys depend only on transcript anchor metadata
 * (timestamp, kind, tool) plus a per-anchor ordinal, never on streaming text content, so growing
 * text keeps its key and duplicate blocks stay distinct.
 */
fun activityKeys(activity: List<Activity>): List<String> {
    val seen = HashMap<String, Int>()
    return activity.map { a ->
        val tool = a.tool.orEmpty()
        val base = "${a.at}|${a.kind}|${tool.length}:${tool.hashCode()}"
        val count = (seen[base] ?: 0) + 1
        seen[base] = count
        "$base#$count"
    }
}

const val PreviewTextLimit = 3000
const val ExpandedTextLimit = 12000

data class TextPreview(
    val text: String,
    val shownChars: Int,
    val totalChars: Int,
    val isTruncated: Boolean,
    val canToggle: Boolean,
)

/** Bounded preview for expanded transcript/permission prose; keeps huge payloads out of text layout. */
fun previewText(
    full: String,
    expanded: Boolean,
    previewLimit: Int = PreviewTextLimit,
    expandedLimit: Int = ExpandedTextLimit,
): TextPreview {
    val limit = if (expanded) expandedLimit else previewLimit
    if (full.length <= limit) {
        return TextPreview(full, full.length, full.length, isTruncated = false, canToggle = full.length > previewLimit)
    }
    var cut = limit
    if (cut > 0 && full[cut - 1].isHighSurrogate()) cut -= 1
    return TextPreview(full.substring(0, cut), cut, full.length, isTruncated = true, canToggle = full.length > previewLimit)
}
