package com.damonjess.doomsdayassistant

import android.graphics.Bitmap
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

enum class ScreenType {
    HERO_PROFILE, TALENT_TREE, SKILLS_DETAIL, ARMAMENTS, BEAST_INFO, ARENA_FORMATION, UNKNOWN
}

class ScreenTypeDetector : java.io.Closeable {

    private val recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)

    /** One detector is used for one capture; release its native model when done. */
    override fun close() {
        runCatching { recognizer.close() }
    }

    fun detectScreen(bitmap: Bitmap): ScreenDetectionResult {
        val inputImage = InputImage.fromBitmap(bitmap, 0)
        var result = ScreenDetectionResult(ScreenType.UNKNOWN, "", bitmap)
        val latch = CountDownLatch(1)

        recognizer.process(inputImage)
            .addOnSuccessListener { visionText ->
                val rawText = visionText.text
                result = ScreenDetectionResult(identifyByLandmarks(rawText), rawText, bitmap)
                latch.countDown()
            }
            .addOnFailureListener {
                latch.countDown()
            }

        latch.await(5, TimeUnit.SECONDS)
        return result
    }

    private fun identifyByLandmarks(text: String): ScreenType = classifyLandmarks(text)

    companion object {
        /**
         * Landmarks that only a read-only hero/beast page shows.
         *
         * Generic words are deliberately absent: a battle HUD also prints "Might", "Squad" and
         * "Level", and scoring those alone used to make Auto-Play stop on battle screens before the
         * planner ever ran.
         */
        private val PROFILE_GUARD_LANDMARKS = listOf(
            "hero talent",
            "chronicles",
            "skin",
            "talent points",
            "talent point",
            "talent reset",
            "hero skill info",
            "upgrade preview",
            "passive skill",
            "active skill",
            "hero armaments",
            "armament attribute",
            "quick equip",
            "unequip all",
            "beast info",
            "biochemical beast",
            "rank up",
            "inheritance",
            "chip array",
            "beast development"
        )

        /**
         * The landmark that marks a read-only capture page, or null when the page is safe to drive.
         * Used by the Auto-Play guard instead of the broader screen score.
         */
        internal fun profilePageEvidence(text: String): String? {
            val lower = text.lowercase()
            return PROFILE_GUARD_LANDMARKS.firstOrNull { lower.contains(it) }
        }

        /** Pure classifier kept accessible to regression tests for profile-first capture routing. */
        internal fun classifyLandmarks(text: String): ScreenType {
            val lower = text.lowercase()
            // Distinctive page landmarks decide before the generic word score. A hero Profile
            // shows "Hero Talent", "Chronicles" and "Skin" tabs, and those must not be outvoted
            // by an unrelated "level up" or "talent points" label on the same screen.
            when {
                lower.containsAny(
                    "hero armaments", "armament attribute", "quick equip", "unequip all"
                ) -> return ScreenType.ARMAMENTS
                lower.containsAny("hero skill info", "upgrade preview") -> return ScreenType.SKILLS_DETAIL
                lower.containsAny("hero talent", "chronicles", "skin") -> return ScreenType.HERO_PROFILE
                lower.containsAny(
                    "beast info", "biochemical beast", "leader skill", "support skill",
                    "chip array", "beast development"
                ) || lower.containsWord("gene") -> return ScreenType.BEAST_INFO
                lower.containsAny("talent points", "talent point", "talent reset", "reset talents") ->
                    return ScreenType.TALENT_TREE
                lower.containsAny("formation complete", "arena of doom", "arena formation") ->
                    return ScreenType.ARENA_FORMATION
            }
            val scores = mapOf(
                ScreenType.HERO_PROFILE to score(lower, listOf(
                    10 to listOf("hero talent", "chronicles", "skin"),
                    6 to listOf("dmg", "hp", "def"),
                    4 to listOf("might", "squad", "level")
                )),
                ScreenType.TALENT_TREE to score(lower, listOf(
                    14 to listOf("talent points", "talent point"),
                    10 to listOf("talent reset", "reset talents"),
                    5 to listOf("recommended", "infantry", "general")
                )),
                ScreenType.SKILLS_DETAIL to score(lower, listOf(
                    14 to listOf("hero skill info", "upgrade preview"),
                    9 to listOf("passive skill", "active skill", "skills reset"),
                    6 to listOf("fragment", "exchange", "level up")
                )),
                ScreenType.ARMAMENTS to score(lower, listOf(
                    14 to listOf("hero armaments", "armament attribute"),
                    9 to listOf("quick equip", "unequip all"),
                    6 to listOf("squad atk", "squad def", "lethality")
                )),
                ScreenType.BEAST_INFO to score(lower, listOf(
                    14 to listOf("beast info", "biochemical beast"),
                    // The beast detail screen never prints "Beast Info": it shows the beast name
                    // next to a Lv badge and the Gene / Chip / Attributes tabs plus a Rank Up
                    // button. Those landmarks are what identify it in practice.
                    12 to listOf("rank up"),
                    9 to listOf("leader skill", "support skill"),
                    7 to listOf("inheritance", "chip array", "beast development"),
                    6 to listOf("gene", "chip"),
                    5 to listOf("beast", "evolve", "star up", "attributes")
                )),
                ScreenType.ARENA_FORMATION to score(lower, listOf(
                    14 to listOf("formation complete"),
                    10 to listOf("arena of doom", "arena formation"),
                    6 to listOf("deploy", "total power", "formation")
                ))
            )

            val best = scores.maxByOrNull { it.value } ?: return ScreenType.UNKNOWN
            return if (best.value >= 10) best.key else ScreenType.UNKNOWN
        }

        private fun String.containsAny(vararg needles: String): Boolean = needles.any { contains(it) }

        /** Whole-word test for short landmarks: "general" contains "gene" but is not a beast word. */
        private fun String.containsWord(word: String): Boolean =
            Regex("""\b${Regex.escape(word)}\b""").containsMatchIn(this)

        private fun score(text: String, groups: List<Pair<Int, List<String>>>): Int {
            return groups.sumOf { (weight, terms) ->
                if (terms.any(text::contains)) weight else 0
            }
        }
    }

    data class ScreenDetectionResult(
        val screenType: ScreenType,
        val rawText: String,
        val fullBitmap: Bitmap
    )
}
