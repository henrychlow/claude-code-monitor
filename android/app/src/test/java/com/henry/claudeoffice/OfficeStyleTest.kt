package com.henry.claudeoffice

import com.henry.claudeoffice.ui.OFFICE_ACCESSORY_COUNT
import com.henry.claudeoffice.ui.OFFICE_ITEM_COUNT
import com.henry.claudeoffice.ui.styleFor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class OfficeStyleTest {
    @Test
    fun styleIsStableAndInRange() {
        val a = styleFor("session-abc")
        val b = styleFor("session-abc")
        assertEquals(a, b)
        assertTrue(a.accessory in 0 until OFFICE_ACCESSORY_COUNT)
        assertTrue(a.wallIndex in 0..5)
        assertTrue(a.deskIndex in 0..3)
        assertTrue(a.floorIndex in 0..2)
        assertEquals(2, a.items.toSet().size)
        assertTrue(a.items.all { it in 0 until OFFICE_ITEM_COUNT })
    }

    @Test
    fun differentSessionsGetDifferentLooks() {
        val styles = listOf("aaa", "bbb", "ccc", "ddd", "eee", "fff").map { styleFor(it) }
        assertTrue(styles.map { it.accessory }.toSet().size > 1)
        assertTrue(styles.map { it.wallIndex to it.deskIndex }.toSet().size > 1)
        assertNotEquals(styleFor("aaa"), styleFor("bbb"))
    }
}
