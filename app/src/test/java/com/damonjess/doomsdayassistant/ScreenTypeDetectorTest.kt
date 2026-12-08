package com.damonjess.doomsdayassistant

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ScreenTypeDetectorTest {

    @Test
    fun routesVisibleHeroProfileBeforeDependentPages() {
        val visibleProfileText = """
            Miyamoto Doichi
            Hero Talent Skill Chronicles Skin
            LV 60 EXP 3,100,000/3,100,000
            DMG 5,233 HP 488,159
            DEF 37,882 Squad 220,000
            Might 1,872,430
        """.trimIndent()

        assertEquals(ScreenType.HERO_PROFILE, ScreenTypeDetector.classifyLandmarks(visibleProfileText))
    }

    @Test
    fun recognisesTheBeastScreenThatHasNoBeastInfoTitle() {
        val beastDetailText = """
            Support
            Gene
            Chip
            Attributes
            Volcano Rhino
            Lv.93
            CRIT DMG
            CRIT
            Rank up
            Index
        """.trimIndent()

        assertEquals(ScreenType.BEAST_INFO, ScreenTypeDetector.classifyLandmarks(beastDetailText))
    }

    @Test
    fun keepsTalentTreeAsADependentPage() {
        val talentText = "Talent Points: 0 Talent Reset Recommended Infantry General"
        assertEquals(ScreenType.TALENT_TREE, ScreenTypeDetector.classifyLandmarks(talentText))
    }

    @Test
    fun genericBattleHudStatsDoNotTripTheAutoPlayGuard() {
        val battleHud = """
            Wave 3 / 10
            Might 1,872,430
            Squad 220,000
            Level 60
            DMG 5,233 HP 488,159 DEF 37,882
            Next Battle Skip
        """.trimIndent()

        // The broad score still sees a profile page here, which is why Auto-Play used to stop
        // before the planner ran. The guard requires a distinctive landmark instead.
        assertEquals(ScreenType.HERO_PROFILE, ScreenTypeDetector.classifyLandmarks(battleHud))
        assertNull(ScreenTypeDetector.profilePageEvidence(battleHud))
    }

    @Test
    fun heroProfileLandmarkStillStopsTheGuard() {
        assertEquals(
            "hero talent",
            ScreenTypeDetector.profilePageEvidence("Hero Talent Skill Chronicles Skin")
        )
    }

    @Test
    fun beastLandmarkStillStopsTheGuard() {
        assertEquals(
            "rank up",
            ScreenTypeDetector.profilePageEvidence("Volcano Rhino Lv.93 Rank up Gene Chip")
        )
    }
}
