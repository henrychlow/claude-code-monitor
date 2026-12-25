package com.henry.claudeoffice

import com.henry.claudeoffice.ui.CrewColors
import com.henry.claudeoffice.ui.ROOMS
import com.henry.claudeoffice.ui.activitySummary
import com.henry.claudeoffice.ui.crewColorFor
import com.henry.claudeoffice.ui.crewPlacements
import com.henry.claudeoffice.ui.groupEnd
import com.henry.claudeoffice.ui.prettyPath
import com.henry.claudeoffice.ui.roomIdFor
import com.henry.claudeoffice.ui.PromptGroup
import com.henry.claudeoffice.ui.promptGroups
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AmongUsTest {
    @Test
    fun idleAndWaitingChillInCafeteriaWorkingDoesTasks() {
        val idle = Session(id = "s-idle", title = "a", cwd = "/Users/dev", status = "idle")
        val waiting = Session(id = "s-wait", title = "b", cwd = "/Users/dev", status = "waiting")
        val working = Session(id = "s-work", title = "c", cwd = "/Users/dev", status = "working")
        assertEquals("cafeteria", roomIdFor(idle))
        assertEquals("cafeteria", roomIdFor(waiting))
        assertNotEquals("cafeteria", roomIdFor(working))
        assertTrue(roomIdFor(working) != "cafeteria")
        assertEquals(roomIdFor(working), roomIdFor(working))
        val taskIds = ROOMS.map { it.id }.toSet() - "cafeteria"
        assertTrue(roomIdFor(working) in taskIds)
    }

    @Test
    fun placementsStayInsideTheirRoom() {
        val sessions = (1..5).map { Session(id = "s$it", title = "t$it", cwd = "/Users/dev", status = if (it <= 3) "idle" else "working") }
        val placed = crewPlacements(sessions)
        assertEquals(5, placed.size)
        for (p in placed) {
            assertTrue(p.room.contains(p.x, p.y) || p.room.id == "cafeteria")
            assertTrue(p.x >= p.room.x - 30f && p.x <= p.room.x + p.room.w + 30f)
        }
        assertEquals(3, placed.count { it.room.id == "cafeteria" })
    }

    @Test
    fun crewColorsStableAndInPalette() {
        val c = crewColorFor("session-1")
        assertEquals(c, crewColorFor("session-1"))
        assertTrue(c in CrewColors)
    }

    @Test
    fun prettyPathShortensHome() {
        assertEquals("~", prettyPath("/Users/dev"))
        assertEquals("~/Projects/x", prettyPath("/Users/dev/Projects/x"))
        assertEquals("/opt/x", prettyPath("/opt/x"))
    }

    @Test
    fun promptGroupEndStopsAtNextUserPrompt() {
        val acts = listOf(
            Activity(kind = "user", text = "first"),
            Activity(kind = "thought", text = "thinking"),
            Activity(kind = "tool", tool = "Bash", text = "{\"command\":\"ls\"}"),
            Activity(kind = "user", text = "second"),
            Activity(kind = "text", text = "reply"),
        )
        assertEquals(3, groupEnd(acts, 0))
        assertEquals(5, groupEnd(acts, 3))
        assertEquals(5, groupEnd(acts, 4))
    }

    @Test
    fun activitySummaryShapes() {
        assertTrue(activitySummary(Activity(kind = "thought", text = "line1\nline2")).startsWith("Thought · line1 line2"))
        assertEquals("Bash: {\"command\":\"ls\"}", activitySummary(Activity(kind = "tool", tool = "Bash", text = "{\"command\":\"ls\"}")))
        assertTrue(activitySummary(Activity(kind = "result", error = true, text = "boom")).startsWith("Error · "))
    }
}

class PromptGroupsTest {
    private fun a(kind: String) = Activity(kind = kind, text = kind)

    @Test
    fun newestPromptFirstItemsChronologicalOrphansLast() {
        val acts = listOf(a("thought"), a("user"), a("thought"), a("tool"), a("user"), a("text"))
        val groups = promptGroups(acts)
        assertEquals(listOf(PromptGroup(4, listOf(5)), PromptGroup(1, listOf(2, 3)), PromptGroup(-1, listOf(0))), groups)
    }

    @Test
    fun emptyPromptGroupAndNoPrompts() {
        assertEquals(listOf(PromptGroup(1, listOf(2)), PromptGroup(0, emptyList())), promptGroups(listOf(a("user"), a("user"), a("text"))))
        assertEquals(listOf(PromptGroup(-1, listOf(0, 1))), promptGroups(listOf(a("tool"), a("text"))))
        assertEquals(emptyList<PromptGroup>(), promptGroups(emptyList()))
    }
}
