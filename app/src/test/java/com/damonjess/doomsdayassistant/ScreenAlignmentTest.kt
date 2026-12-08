package com.damonjess.doomsdayassistant

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ScreenAlignmentTest {

    @Test
    fun alignedWhenCaptureMatchesTheDisplay() {
        val alignment = ScreenAlignment(1080, 2400, 1080, 2400, 0)
        assertTrue(alignment.aligned)
        assertTrue(alignment.sameSize)
        assertFalse(alignment.rotatedMismatch)
        assertEquals("capture matches the display", alignment.summary)
    }

    @Test
    fun flagsRotationWhileCaptureIsRunning() {
        val alignment = ScreenAlignment(1080, 2400, 2400, 1080, 1)
        assertFalse(alignment.aligned)
        assertTrue(alignment.rotatedMismatch)
        assertTrue(alignment.summary.contains("rotated"))
    }

    @Test
    fun flagsDifferentCaptureSize() {
        val alignment = ScreenAlignment(720, 1600, 1080, 2400, 0)
        assertFalse(alignment.aligned)
        assertFalse(alignment.rotatedMismatch)
        assertTrue(alignment.summary.contains("taps will land off target"))
    }
}
