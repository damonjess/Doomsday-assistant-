package com.damonjess.doomsdayassistant

/**
 * Decides which visible game button Auto-Play should tap next.
 *
 * The rule set is deliberately narrow: only short, button-shaped labels are considered, taps are
 * always the centre of a recognised label, and anything that looks like it spends premium currency
 * blocks the loop instead of being tapped. Pure Kotlin so the priority ladder is unit-tested
 * without an emulator.
 */
object AutoPlayPlanner {

    enum class Kind { SKIP, NEXT, FIGHT, CLAIM, DISMISS }

    data class Action(
        val label: String,
        val kind: Kind,
        val x: Float,
        val y: Float,
        val area: Int = 0
    )

    data class Decision(val action: Action?, val blockedBy: String? = null)

    private data class Keyword(val kind: Kind, val text: String)

    /** Ordered by kind priority, then by specificity inside each kind. */
    private val KEYWORDS = listOf(
        Keyword(Kind.SKIP, "skip battle"),
        Keyword(Kind.SKIP, "skip animation"),
        Keyword(Kind.SKIP, "skip all"),
        Keyword(Kind.SKIP, "skip"),
        Keyword(Kind.NEXT, "next stage"),
        Keyword(Kind.NEXT, "next level"),
        Keyword(Kind.NEXT, "next battle"),
        Keyword(Kind.NEXT, "next round"),
        Keyword(Kind.NEXT, "continue"),
        Keyword(Kind.NEXT, "next"),
        Keyword(Kind.FIGHT, "challenge"),
        Keyword(Kind.FIGHT, "attack"),
        Keyword(Kind.FIGHT, "battle"),
        Keyword(Kind.FIGHT, "fight"),
        Keyword(Kind.FIGHT, "deploy"),
        Keyword(Kind.FIGHT, "march"),
        Keyword(Kind.FIGHT, "rally"),
        Keyword(Kind.FIGHT, "start"),
        Keyword(Kind.CLAIM, "collect all"),
        Keyword(Kind.CLAIM, "claim all"),
        Keyword(Kind.CLAIM, "receive all"),
        Keyword(Kind.CLAIM, "tap to collect"),
        Keyword(Kind.CLAIM, "get rewards"),
        Keyword(Kind.CLAIM, "collect"),
        Keyword(Kind.CLAIM, "claim"),
        Keyword(Kind.CLAIM, "receive"),
        Keyword(Kind.DISMISS, "confirm"),
        Keyword(Kind.DISMISS, "got it"),
        Keyword(Kind.DISMISS, "close"),
        Keyword(Kind.DISMISS, "ok")
    )

    /**
     * Never tapped while Auto-Play is running. These labels are the ones a defeat or offer dialog
     * uses to take premium currency, so the loop stops and lets the user decide.
     */
    private val BLOCKERS = listOf(
        "recharge",
        "top up",
        "topup",
        "purchase",
        "buy now",
        "buy",
        "price",
        "insufficient",
        "not enough",
        "exchange",
        "spend",
        "value pack",
        "limited offer"
    )

    fun decide(tokens: List<ArenaAutoSelectPlanner.OcrToken>, width: Int, height: Int): Decision {
        val blocked = tokens.firstOrNull { isBlocked(it, width, height) }
        if (blocked != null) return Decision(null, blocked.text.trim())

        for (kind in Kind.values()) {
            val match = tokens.asSequence()
                .filter { isButton(it, width, height) }
                .mapNotNull { token -> keywordFor(token.text, kind)?.let { token to it } }
                .sortedByDescending { (token, _) -> token.area }
                .firstOrNull()
                ?: continue
            val (token, keyword) = match
            return Decision(Action(keyword, kind, token.centerX, token.centerY, token.area))
        }
        return Decision(null)
    }

    /** Every visible claim/collect button, top to bottom, for the Collect Everything pass. */
    fun claimTargets(tokens: List<ArenaAutoSelectPlanner.OcrToken>, width: Int, height: Int): List<Action> =
        tokens.asSequence()
            .filter { isButton(it, width, height) }
            .mapNotNull { token ->
                val keyword = keywordFor(token.text, Kind.CLAIM) ?: return@mapNotNull null
                Action(keyword, Kind.CLAIM, token.centerX, token.centerY, token.area)
            }
            .distinctBy { "${it.x.toInt()}:${it.y.toInt()}" }
            .sortedBy { it.y }
            .take(12)
            .toList()

    internal fun isButtonBounds(
        left: Int,
        top: Int,
        right: Int,
        bottom: Int,
        width: Int,
        height: Int
    ): Boolean {
        if (width <= 0 || height <= 0) return false
        val boxWidth = right - left
        val boxHeight = bottom - top
        if (boxWidth <= 0 || boxHeight <= 0) return false
        val centreX = (left + right) / 2f
        val centreY = (top + bottom) / 2f
        // Only the status/currency strip is off limits; battle Skip buttons sit just below it.
        if (centreY < height * 0.045f || centreY > height * 0.90f) return false
        if (centreX < width * 0.04f || centreX > width * 0.96f) return false
        if (boxWidth < width * 0.03f || boxWidth > width * 0.60f) return false
        if (boxHeight < height * 0.018f || boxHeight > height * 0.14f) return false
        return true
    }

    internal fun normaliseLabel(text: String): String = text
        .lowercase()
        .replace(Regex("""[^a-z0-9]+"""), " ")
        .trim()
        .replace(Regex("""\s+"""), " ")

    internal fun matchesKeyword(label: String, keyword: String): Boolean {
        val text = normaliseLabel(label)
        if (text.isEmpty()) return false
        if (text == keyword) return true
        if (!text.startsWith(keyword)) return false
        val rest = text.removePrefix(keyword).trim()
        // "Attack x2", "Next (1)", "Skip 3" are buttons; "Attack boosts damage by 4%" is prose.
        return rest.isEmpty() || rest.all { it.isDigit() || it in "()x+- " }
    }

    private fun keywordFor(label: String, kind: Kind): String? = KEYWORDS
        .filter { it.kind == kind && matchesKeyword(label, it.text) }
        .maxByOrNull { it.text.length }
        ?.text

    private fun isButton(token: ArenaAutoSelectPlanner.OcrToken, width: Int, height: Int): Boolean {
        if (token.text.length !in 1..28) return false
        return isButtonBounds(token.left, token.top, token.right, token.bottom, width, height)
    }

    private fun isBlocked(token: ArenaAutoSelectPlanner.OcrToken, width: Int, height: Int): Boolean {
        val text = normaliseLabel(token.text)
        if (text.isEmpty() || text.length > 24) return false
        if (!isButtonBounds(token.left, token.top, token.right, token.bottom, width, height)) return false
        return BLOCKERS.any { text.contains(it) }
    }
}
