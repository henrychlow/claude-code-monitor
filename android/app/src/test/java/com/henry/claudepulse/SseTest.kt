package com.henry.claudepulse

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SseTest {
    @Test
    fun ignoresCommentsAndParsesEventOnBlankLine() {
        val r = SseReader()
        assertNull(r.feed(": ping"))
        assertNull(r.feed(""))
        assertNull(r.feed("event: state"))
        assertNull(r.feed("data: {\"a\":1}"))
        val e = r.feed("")
        assertEquals("state", e!!.event)
        assertEquals("{\"a\":1}", e.data)
    }

    @Test
    fun multilineDataJoinedWithNewlineAndDefaultEventName() {
        val r = SseReader()
        r.feed("data: a")
        r.feed("data: b")
        val e = r.feed("")
        assertEquals("message", e!!.event)
        assertEquals("a\nb", e.data)
    }

    @Test
    fun consecutiveEventsAndResetAfterEach() {
        val r = SseReader()
        r.feed("event: state")
        r.feed("data: 1")
        assertEquals("1", r.feed("")!!.data)
        assertNull(r.feed("event: state"))
        r.feed("data: 2")
        assertEquals("2", r.feed("")!!.data)
    }

    @Test
    fun stripsOnlyOneOptionalSpaceAfterDataColon() {
        val r = SseReader()
        r.feed("event: state")
        r.feed("data:  {\"a\":1}")
        val e = r.feed("")!!
        assertEquals("state", e.event)
        assertEquals(" {\"a\":1}", e.data)
    }
}
