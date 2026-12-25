package com.henry.claudeoffice

import com.henry.claudeoffice.ui.cubicleCols
import com.henry.claudeoffice.ui.cubicleStyleFor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CubicleTest {
    @Test
    fun styleIsDeterministicAndInRange() {
        val ids = listOf("s1", "session-2", "", "abc", "another-id", "x", "00c7a1e2-1234", "zzz", "🥔")
        for (id in ids) {
            val a = cubicleStyleFor(id)
            val b = cubicleStyleFor(id)
            assertEquals(a, b)
            assertTrue(a.accessory in 0..7)
            assertTrue(a.wallIndex in 0..5)
            assertTrue(a.deskIndex in 0..3)
            assertTrue(a.floorIndex in 0..2)
            assertTrue(a.accentIndex in 0..4)
            assertEquals(2, a.items.size)
            assertEquals(2, a.items.toSet().size)
            assertTrue(a.items.all { it in 0..7 })
        }
    }

    @Test
    fun styleVariesAcrossIds() {
        val styles = (1..40).map { cubicleStyleFor("session-$it") }
        assertTrue(styles.map { it.accessory }.toSet().size > 1)
        assertTrue(styles.map { it.wallIndex }.toSet().size > 1)
        assertTrue(styles.map { it.deskIndex }.toSet().size > 1)
        assertTrue(styles.map { it.floorIndex }.toSet().size > 1)
        assertTrue(styles.map { it.accentIndex }.toSet().size > 1)
        assertTrue(styles.map { it.items.toSet() }.toSet().size > 1)
        assertNotEquals(styles.first(), styles.last())
    }

    @Test
    fun colsForPortraitAndLandscape() {
        assertEquals(1, cubicleCols(1, true))
        assertEquals(1, cubicleCols(1, false))
        assertEquals(1, cubicleCols(2, true))
        assertEquals(2, cubicleCols(2, false))
        assertEquals(2, cubicleCols(3, true))
        assertEquals(2, cubicleCols(5, true))
        assertEquals(3, cubicleCols(7, true))
        assertEquals(3, cubicleCols(4, false))
        assertEquals(3, cubicleCols(9, false))
    }
}
