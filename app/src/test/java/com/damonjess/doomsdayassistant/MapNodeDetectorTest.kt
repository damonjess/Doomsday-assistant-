package com.damonjess.doomsdayassistant

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MapNodeDetectorTest {

    @Test
    fun `cyan and magenta crystals match the gem palette`() {
        assertTrue(MapNodeDetector.isGemColor(190f, 0.8f, 0.9f))
        assertTrue(MapNodeDetector.isGemColor(310f, 0.7f, 0.8f))
    }

    @Test
    fun `alliance blue and dull colours do not match`() {
        assertFalse(MapNodeDetector.isGemColor(225f, 0.9f, 0.9f))
        assertFalse(MapNodeDetector.isGemColor(190f, 0.2f, 0.9f))
        assertFalse(MapNodeDetector.isGemColor(190f, 0.9f, 0.3f))
    }

    @Test
    fun `hud strips are excluded and open map is scanned`() {
        assertTrue(MapNodeDetector.isHud(0.5f, 0.02f))
        assertTrue(MapNodeDetector.isHud(0.95f, 0.5f))
        assertTrue(MapNodeDetector.isHud(0.9f, 0.2f))
        assertTrue(MapNodeDetector.isHud(0.02f, 0.5f))
        assertTrue(MapNodeDetector.isHud(0.1f, 0.9f))
        assertFalse(MapNodeDetector.isHud(0.5f, 0.5f))
    }
}
