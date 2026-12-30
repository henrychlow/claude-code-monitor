package com.henry.claudepulse

import com.henry.claudepulse.ui.PromptGroup
import com.henry.claudepulse.ui.activityKeys
import com.henry.claudepulse.ui.activityLabel
import com.henry.claudepulse.ui.activitySummary
import com.henry.claudepulse.ui.previewText
import com.henry.claudepulse.ui.prettyPath
import com.henry.claudepulse.ui.promptGroups
import com.henry.claudepulse.ui.stableItemKeys
import com.henry.claudepulse.ui.staggerDelayMs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ActivityTextTest {
    @Test
    fun prettyPathShortensHome() {
        assertEquals("~", prettyPath("/Users/dev"))
        assertEquals("~/Projects/x", prettyPath("/Users/dev/Projects/x"))
        assertEquals("~", prettyPath("/home/dev"))
        assertEquals("~/work", prettyPath("/home/dev/work"))
        assertEquals("/opt/x", prettyPath("/opt/x"))
    }

    @Test
    fun summariesAndLabels() {
        assertTrue(activitySummary(Activity(kind = "thought", text = "line1\nline2")).startsWith("Thought · line1 line2"))
        assertEquals("Bash: {\"command\":\"ls\"}", activitySummary(Activity(kind = "tool", tool = "Bash", text = "{\"command\":\"ls\"}")))
        assertTrue(activitySummary(Activity(kind = "result", error = true, text = "boom")).startsWith("Error · "))
        assertEquals("Thinking", activityLabel(Activity(kind = "thought", text = "x")))
        assertEquals("Bash", activityLabel(Activity(kind = "tool", tool = "Bash", text = "")))
        val long = activitySummary(Activity(kind = "text", text = "x".repeat(200)))
        assertEquals(70, long.length)
        assertTrue(long.endsWith("…"))
    }

    @Test
    fun activityKeysAreUniqueAndStableAcrossSlices() {
        fun a(kind: String, text: String, at: String = "t") = Activity(at = at, kind = kind, text = text)
        val acts = listOf(a("user", "hello"), a("tool", "ls", "t2"), a("tool", "ls", "t2"))
        val keys = activityKeys(acts)
        assertEquals(3, keys.toSet().size)
        assertTrue(keys[1] != keys[2])
        val shifted = activityKeys(acts.drop(1))
        assertEquals(keys[1], shifted[0])
        assertEquals(keys[2], shifted[1])
    }

    @Test
    fun activityKeysSurviveStreamingGrowthAndDuplicateBlocks() {
        fun a(kind: String, text: String, at: String = "t") = Activity(at = at, kind = kind, text = text)
        val short = activityKeys(listOf(a("text", "hel")))
        val grown = activityKeys(listOf(a("text", "hello streaming world")))
        assertEquals(short, grown)

        val dup1 = activityKeys(listOf(a("tool", "x", "t1"), a("tool", "x", "t1"), a("text", "y", "t2")))
        assertEquals(3, dup1.toSet().size)
        val dup2 = activityKeys(listOf(a("tool", "x", "t1"), a("tool", "x", "t1"), a("text", "y", "t2"), a("text", "y", "t2")))
        assertEquals(dup1[0], dup2[0])
        assertEquals(dup1[1], dup2[1])
        assertEquals(dup1[2], dup2[2])

        val tail = activityKeys(listOf(a("text", "later", "t3")))
        assertEquals(activityKeys(listOf(a("text", "older", "t0"), a("text", "later", "t3")))[1], tail[0])
    }

    @Test
    fun previewTextCapsPreviewAndExpandedText() {
        val short = previewText("hello", expanded = false)
        assertEquals("hello", short.text)
        assertEquals(false, short.isTruncated)
        assertEquals(false, short.canToggle)

        val preview = previewText("x".repeat(3500), expanded = false)
        assertEquals(3000, preview.shownChars)
        assertEquals(3000, preview.text.length)
        assertEquals(3500, preview.totalChars)
        assertEquals(true, preview.isTruncated)
        assertEquals(true, preview.canToggle)

        val expanded = previewText("x".repeat(3500), expanded = true)
        assertEquals(3500, expanded.shownChars)
        assertEquals(false, expanded.isTruncated)
        assertEquals(true, expanded.canToggle)

        val capped = previewText("x".repeat(20_000), expanded = true)
        assertEquals(12_000, capped.shownChars)
        assertEquals(true, capped.isTruncated)
        assertEquals(true, capped.canToggle)
    }

    @Test
    fun promptGroupsNewestFirstWithOrphansLast() {
        fun a(kind: String) = Activity(kind = kind, text = kind)
        val acts = listOf(a("thought"), a("user"), a("thought"), a("tool"), a("user"), a("text"))
        assertEquals(listOf(PromptGroup(4, listOf(5)), PromptGroup(1, listOf(2, 3)), PromptGroup(-1, listOf(0))), promptGroups(acts))
        assertEquals(listOf(PromptGroup(1, listOf(2)), PromptGroup(0, emptyList())), promptGroups(listOf(a("user"), a("user"), a("text"))))
        assertEquals(listOf(PromptGroup(-1, listOf(0, 1))), promptGroups(listOf(a("tool"), a("text"))))
        assertEquals(emptyList<PromptGroup>(), promptGroups(emptyList()))
    }

    @Test
    fun stableItemKeysHandleDuplicatesAndBlankIds() {
        val keys = stableItemKeys("session", listOf("a", "a", "", "", "b", "c"))
        assertEquals(6, keys.toSet().size)
        assertEquals("session:idx:0", keys[0])
        assertEquals("session:idx:1", keys[1])
        assertEquals("session:idx:2", keys[2])
        assertEquals("session:id:b", keys[4])
        assertEquals("session:id:c", keys[5])
        assertEquals(keys, stableItemKeys("session", listOf("a", "a", "", "", "b", "c")))
    }

    @Test
    fun staggerIsCapped() {
        assertEquals(0, staggerDelayMs(0))
        assertEquals(28, staggerDelayMs(1))
        assertEquals(220, staggerDelayMs(100))
    }
}
