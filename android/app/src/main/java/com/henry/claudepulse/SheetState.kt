package com.henry.claudepulse

/** Lifecycle of the session sheet, tracked explicitly so rotation/resize can recover it. */
enum class SheetPhase { Closed, Opening, Open, Closing }

/** What the sheet effect should do for the current screen/sheet/height combination. */
enum class SheetAction { None, RecoverOpen, SnapOpen, AnimateOpen, Close }

/**
 * Decide the sheet action from first principles on every screen, sheet, or
 * height change. This is what makes rotation safe: after recreation or a
 * resize (landscape <-> portrait), a session screen always ends with its
 * sheet visible at offset 0 instead of parked off-screen or desynced from
 * [sheetId] (which rendered only the Aurora background).
 */
fun sheetAction(
    screenSessionId: String?,
    sheetId: String?,
    phase: SheetPhase,
    heightPx: Float,
    reducedMotion: Boolean,
): SheetAction = when {
    screenSessionId != null && sheetId != screenSessionId -> SheetAction.RecoverOpen
    screenSessionId != null -> when (phase) {
        // Settled open, or desynced closed while a session screen is showing:
        // pin visible; a resize must never leave a stale offset behind.
        SheetPhase.Open, SheetPhase.Closed -> SheetAction.SnapOpen
        SheetPhase.Opening, SheetPhase.Closing -> when {
            reducedMotion -> SheetAction.SnapOpen
            heightPx > 0f -> SheetAction.AnimateOpen
            else -> SheetAction.None // parked off-screen until layout reports a height
        }
    }
    sheetId != null -> SheetAction.Close
    else -> SheetAction.None
}

/** Clamp a sheet offset into the current height; the 1_000_000f park value becomes one height. */
fun clampedSheetOffset(offsetPx: Float, heightPx: Float): Float =
    if (heightPx > 0f) offsetPx.coerceIn(0f, heightPx) else offsetPx.coerceAtLeast(0f)
