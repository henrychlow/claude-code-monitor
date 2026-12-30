package com.henry.claudepulse

import org.junit.Assert.assertEquals
import org.junit.Test

class SheetStateTest {
    @Test
    fun `session screen with desynced sheet recovers open`() {
        // The blank-Aurora state: screen says session, sheetId lost on recreation.
        assertEquals(
            SheetAction.RecoverOpen,
            sheetAction("abc", null, SheetPhase.Closed, 800f, reducedMotion = false),
        )
        assertEquals(
            SheetAction.RecoverOpen,
            sheetAction("abc", "other", SheetPhase.Open, 800f, reducedMotion = false),
        )
    }

    @Test
    fun `settled open sheet snaps visible on resize`() {
        // Rotation portrait -> landscape -> portrait: height changes re-run the
        // effect and the settled sheet is pinned at offset 0 both ways.
        assertEquals(
            SheetAction.SnapOpen,
            sheetAction("abc", "abc", SheetPhase.Open, 400f, reducedMotion = false),
        )
        assertEquals(
            SheetAction.SnapOpen,
            sheetAction("abc", "abc", SheetPhase.Open, 900f, reducedMotion = false),
        )
        // Desynced closed phase on a session screen also recovers.
        assertEquals(
            SheetAction.SnapOpen,
            sheetAction("abc", "abc", SheetPhase.Closed, 900f, reducedMotion = false),
        )
    }

    @Test
    fun `opening sheet animates once height is known and waits while parked`() {
        assertEquals(
            SheetAction.None,
            sheetAction("abc", "abc", SheetPhase.Opening, 0f, reducedMotion = false),
        )
        assertEquals(
            SheetAction.AnimateOpen,
            sheetAction("abc", "abc", SheetPhase.Opening, 800f, reducedMotion = false),
        )
        assertEquals(
            SheetAction.SnapOpen,
            sheetAction("abc", "abc", SheetPhase.Opening, 800f, reducedMotion = true),
        )
    }

    @Test
    fun `closing and idle states`() {
        assertEquals(
            SheetAction.Close,
            sheetAction(null, "abc", SheetPhase.Open, 800f, reducedMotion = false),
        )
        assertEquals(
            SheetAction.Close,
            sheetAction(null, "abc", SheetPhase.Closing, 400f, reducedMotion = false),
        )
        assertEquals(
            SheetAction.None,
            sheetAction(null, null, SheetPhase.Closed, 800f, reducedMotion = false),
        )
        // Reopening a session mid-close animates back instead of vanishing.
        assertEquals(
            SheetAction.AnimateOpen,
            sheetAction("abc", "abc", SheetPhase.Closing, 800f, reducedMotion = false),
        )
    }

    @Test
    fun `offset clamps into the current height`() {
        assertEquals(400f, clampedSheetOffset(1_000_000f, 400f), 0f)
        assertEquals(900f, clampedSheetOffset(1_000_000f, 900f), 0f)
        assertEquals(120f, clampedSheetOffset(120f, 400f), 0f)
        assertEquals(0f, clampedSheetOffset(-5f, 400f), 0f)
        assertEquals(120f, clampedSheetOffset(120f, 0f), 0f)
    }
}
