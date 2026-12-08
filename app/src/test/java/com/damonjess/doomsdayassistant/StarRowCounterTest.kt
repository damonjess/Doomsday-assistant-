package com.damonjess.doomsdayassistant

import org.junit.Assert.assertEquals
import org.junit.Test

class StarRowCounterTest {

    private val width = 200
    private val height = 40

    private fun mask(vararg starStarts: Int): BooleanArray {
        val mask = BooleanArray(width * height)
        starStarts.forEach { start ->
            for (y in 10 until 30) {
                for (x in start until start + 20) {
                    mask[y * width + x] = true
                }
            }
        }
        return mask
    }

    @Test
    fun `counts five gold stars`() {
        val result = StarRowCounter.count(mask(10, 50, 90, 130, 170), width, height)
        assertEquals(5, result)
    }

    @Test
    fun `ignores a wide ornament such as the level ring`() {
        val withRing = mask(10, 50, 90, 130, 170)
        for (y in 34 until 37) {
            for (x in 0 until width) {
                withRing[y * width + x] = true
            }
        }

        assertEquals(5, StarRowCounter.count(withRing, width, height))
    }

    @Test
    fun `an empty row counts zero`() {
        assertEquals(0, StarRowCounter.count(BooleanArray(width * height), width, height))
    }
}
