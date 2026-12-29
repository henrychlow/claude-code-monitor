package com.henry.claudepulse

import com.henry.claudepulse.ui.PromptGroup
import com.henry.claudepulse.ui.activityKeys
import com.henry.claudepulse.ui.activityLabel
import com.henry.claudepulse.ui.activitySummary
import com.henry.claudepulse.ui.groupEnd
import com.henry.claudepulse.ui.prettyPath
import com.henry.claudepulse.ui.promptGroups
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
    fun promptGroupsNewestFirstWithOrphansLast() {
        fun a(kind: String) = Activity(kind = kind, text = kind)
        val acts = listOf(a("thought"), a("user"), a("thought"), a("tool"), a("user"), a("text"))
        assertEquals(4, groupEnd(acts, 1))
        assertEquals(listOf(PromptGroup(4, listOf(5)), PromptGroup(1, listOf(2, 3)), PromptGroup(-1, listOf(0))), promptGroups(acts))
        assertEquals(listOf(PromptGroup(1, listOf(2)), PromptGroup(0, emptyList())), promptGroups(listOf(a("user"), a("user"), a("text"))))
        assertEquals(listOf(PromptGroup(-1, listOf(0, 1))), promptGroups(listOf(a("tool"), a("text"))))
        assertEquals(emptyList<PromptGroup>(), promptGroups(emptyList()))
    }
}
