package com.henry.claudeoffice

import com.henry.claudeoffice.ui.PromptGroup
import com.henry.claudeoffice.ui.activityLabel
import com.henry.claudeoffice.ui.activitySummary
import com.henry.claudeoffice.ui.groupEnd
import com.henry.claudeoffice.ui.prettyPath
import com.henry.claudeoffice.ui.promptGroups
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
