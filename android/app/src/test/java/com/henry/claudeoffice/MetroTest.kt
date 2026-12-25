package com.henry.claudeoffice

import com.henry.claudeoffice.ui.METRO_H
import com.henry.claudeoffice.ui.METRO_W
import com.henry.claudeoffice.ui.MRT_DEPOT
import com.henry.claudeoffice.ui.MRT_EDGES
import com.henry.claudeoffice.ui.MRT_LINES
import com.henry.claudeoffice.ui.MRT_STATIONS
import com.henry.claudeoffice.ui.metroPlacements
import com.henry.claudeoffice.ui.metroStationFor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MetroTest {
    private fun s(id: String, status: String = "working") =
        Session(id = id, title = "t-$id", cwd = "/Users/dev/Projects/x", status = status)

    @Test
    fun workingSessionsLandOnNonDepotStationsDeterministically() {
        val work = MRT_STATIONS.filter { !it.isDepot }
        for (i in 0 until 40) {
            val a = metroStationFor(s("session-$i"))
            val b = metroStationFor(s("session-$i"))
            assertEquals(a, b)
            assertFalse(a.isDepot)
            assertTrue(a in work)
        }
    }

    @Test
    fun idleAndWaitingLandAtDepot() {
        assertEquals(MRT_DEPOT, metroStationFor(s("idle-1", "idle")))
        assertEquals(MRT_DEPOT, metroStationFor(s("wait-1", "waiting")))
        assertTrue(MRT_DEPOT.isDepot)
        assertTrue(MRT_DEPOT in MRT_STATIONS)
    }

    @Test
    fun placementsStayInBoundsAndSplitBetweenStations() {
        val sessions = (1..3).map { s("idle-$it", "idle") } + (1..12).map { s("work-$it") } + (1..2).map { s("wait-$it", "waiting") }
        val placed = metroPlacements(sessions)
        assertEquals(sessions.size, placed.size)
        for (p in placed) {
            assertTrue("x=${p.x}", p.x in 0f..METRO_W)
            assertTrue("y=${p.y}", p.y in 0f..METRO_H)
        }
        assertEquals(5, placed.count { it.station.id == MRT_DEPOT.id })
        assertTrue(placed.map { it.station.id }.toSet().size > 2)
        // sessions at the same station get distinct positions
        for ((_, group) in placed.groupBy { it.station.id }) {
            assertEquals(group.size, group.map { it.x to it.y }.toSet().size)
        }
    }

    @Test
    fun differentSessionIdsSpreadAcrossStations() {
        val stations = (1..12).map { metroStationFor(s("id-$it")) }.toSet()
        assertTrue(stations.size > 1)
        val placedStations = metroPlacements((1..12).map { s("id-$it") }).map { it.station.id }.toSet()
        assertTrue(placedStations.size > 1)
    }

    @Test
    fun stationIdsAndCodesAreUnique() {
        assertEquals(MRT_STATIONS.size, MRT_STATIONS.map { it.id }.toSet().size)
        val parts = MRT_STATIONS.flatMap { it.code.split("/") }
        assertEquals(parts.size, parts.toSet().size)
        for (st in MRT_STATIONS) {
            assertTrue(st.id.isNotBlank())
            assertTrue(st.code.isNotBlank())
            assertTrue(st.name.isNotBlank())
        }
    }

    @Test
    fun edgesReferenceExistingStations() {
        val ids = MRT_STATIONS.map { it.id }.toSet()
        assertTrue(MRT_EDGES.isNotEmpty())
        for ((a, b) in MRT_EDGES) {
            assertTrue("edge $a-$b", a in ids && b in ids)
            assertNotEquals("self edge $a", a, b)
        }
    }

    @Test
    fun edgesShareALine() {
        val byId = MRT_STATIONS.associateBy { it.id }
        for ((a, b) in MRT_EDGES) {
            val shared = byId.getValue(a).lines.intersect(byId.getValue(b).lines.toSet())
            assertTrue("edge $a-$b shares no line", shared.isNotEmpty())
        }
    }

    @Test
    fun stationsReferenceKnownLines() {
        val lineCodes = MRT_LINES.map { it.code }.toSet()
        for (st in MRT_STATIONS) {
            for (l in st.lines) assertTrue("${st.id} -> $l", l in lineCodes)
            if (!st.isDepot) assertEquals("${st.id} code/line count", st.lines.size, st.code.split("/").size)
        }
    }

    @Test
    fun networkIsNonEmpty() {
        assertTrue(MRT_LINES.isNotEmpty())
        assertTrue(MRT_STATIONS.isNotEmpty())
        assertTrue(MRT_EDGES.isNotEmpty())
        assertEquals(6, MRT_LINES.size)
        assertEquals(setOf("NS", "EW", "NE", "CC", "DT", "TE"), MRT_LINES.map { it.code }.toSet())
        assertEquals(MRT_LINES.size, MRT_LINES.map { it.id }.toSet().size)
        for (l in MRT_LINES) assertTrue(l.name.isNotBlank())
        assertEquals(1, MRT_STATIONS.count { it.isDepot })
        assertTrue(MRT_STATIONS.count { it.lines.size >= 2 } >= 3)
    }
}
