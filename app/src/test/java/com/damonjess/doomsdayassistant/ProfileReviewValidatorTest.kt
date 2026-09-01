package com.damonjess.doomsdayassistant

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ProfileReviewValidatorTest {

    @Test
    fun `accepts a manually reviewed Bella Profile`() {
        val result = ProfileReviewValidator.validate(
            ProfileReviewValidator.Fields(
                name = "Bella",
                level = 51,
                stars = 5,
                power = 401_430,
                dmg = 2_616,
                hp = 140_958,
                def = 29_741,
                squad = 205_150
            )
        )
        assertTrue(result.valid)
    }

    @Test
    fun `rejects EXP value entered as damage above Might`() {
        val result = ProfileReviewValidator.validate(
            ProfileReviewValidator.Fields(
                name = "Bella",
                level = 51,
                stars = 5,
                power = 401_430,
                dmg = 2_681_700,
                hp = 140_958,
                def = 29_741,
                squad = 205_150
            )
        )
        assertFalse(result.valid)
    }

    @Test
    fun `requires an actual Profile name`() {
        val result = ProfileReviewValidator.validate(
            ProfileReviewValidator.Fields("", 51, 5, 401_430, 2_616, 140_958, 29_741, 205_150)
        )
        assertFalse(result.valid)
    }
}
