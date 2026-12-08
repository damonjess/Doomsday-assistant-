package com.damonjess.doomsdayassistant

import kotlin.math.roundToInt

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

    /** Why a decision did or did not produce an action. Shown in Diagnostics. */
    enum class Reason { NO_TOKENS, NO_KEYWORD, REJECTED_BOUNDS, BLOCKED, SELECTED }

    data class Action(
        val label: String,
        val kind: Kind,
        val x: Float,
        val y: Float,
        val area: Int = 0
    )

    data class Decision(
        val action: Action?,
        val blockedBy: String? = null,
        val reason: Reason = Reason.NO_KEYWORD,
        val detail: String = ""
    )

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
        Keyword(Kind.FIGHT, "start battle"),
        Keyword(Kind.FIGHT, "start fight"),
        Keyword(Kind.FIGHT, "begin battle"),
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
        Keyword(Kind.CLAIM, "collect rewards"),
        Keyword(Kind.CLAIM, "claim rewards"),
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

    private const val MIN_WIDTH_RATIO = 0.015f
    private const val MIN_HEIGHT_RATIO = 0.008f
    private const val MAX_WIDTH_RATIO = 0.60f
    private const val MAX_HEIGHT_RATIO = 0.14f
    private const val TOP_LIMIT_RATIO = 0.045f
    private const val BOTTOM_LIMIT_RATIO = 0.90f
    private const val LEFT_LIMIT_RATIO = 0.04f
    private const val RIGHT_LIMIT_RATIO = 0.96f

    fun decide(tokens: List<ArenaAutoSelectPlanner.OcrToken>, width: Int, height: Int): Decision {
        if (tokens.isEmpty()) {
            return Decision(
                null,
                reason = Reason.NO_TOKENS,
                detail = "OCR returned 0 tokens; the captured frame may be black, blurred or empty."
            )
        }

        val blocked = tokens.firstOrNull { isBlocked(it, width, height) }
        if (blocked != null) {
            val text = blocked.text.trim()
            return Decision(
                null,
                blockedBy = text,
                reason = Reason.BLOCKED,
                detail = "Blocked by \"$text\"; nothing was tapped."
            )
        }

        // Match text before bounds so a detected button rejected by geometry is reported as such.
        val keywordMatches = tokens.mapNotNull { token ->
            bestKeyword(token.text)?.let { keyword -> token to keyword }
        }
        if (keywordMatches.isEmpty()) {
            val sample = tokens.take(10).joinToString { "\"${it.text.replace("\n", " ")}\"" }
            return Decision(
                null,
                reason = Reason.NO_KEYWORD,
                detail = "No button keyword in ${tokens.size} token(s). Saw: $sample"
            )
        }

        val inBounds = keywordMatches.filter { (token, _) -> isButton(token, width, height) }
        if (inBounds.isEmpty()) {
            val (token, keyword) = keywordMatches.maxByOrNull { (token, _) -> token.area }
                ?: keywordMatches.first()
            val rejection = if (token.text.length !in 1..28) {
                "label length ${token.text.length} is outside 1..28 characters"
            } else {
                boundsRejection(token.left, token.top, token.right, token.bottom, width, height)
                    ?: "label is not a button shape"
            }
            return Decision(
                null,
                reason = Reason.REJECTED_BOUNDS,
                detail = "\"${token.text.replace("\n", " ")}\" matched \"${keyword.text}\" " +
                    "but was rejected: ${rejection ?: "unknown reason"} " +
                    "(box ${token.right - token.left}x${token.bottom - token.top} px, " +
                    "screen ${width}x${height})."
            )
        }

        for (kind in Kind.values()) {
            val match = inBounds.asSequence()
                .filter { (_, keyword) -> keyword.kind == kind }
                .sortedByDescending { (token, _) -> token.area }
                .firstOrNull()
                ?: continue
            val (token, keyword) = match
            val action = Action(keyword.text, kind, token.centerX, token.centerY, token.area)
            return Decision(
                action,
                reason = Reason.SELECTED,
                detail = "Selected \"${action.label}\" at (${action.x.roundToInt()}, " +
                    "${action.y.roundToInt()}) from box " +
                    "${token.right - token.left}x${token.bottom - token.top} px."
            )
        }

        return Decision(
            null,
            reason = Reason.NO_KEYWORD,
            detail = "Keyword matches were found but none mapped to an action."
        )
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
    ): Boolean = boundsRejection(left, top, right, bottom, width, height) == null

    /** Null when the box is a safe button shape; otherwise a human-readable rejection reason. */
    internal fun boundsRejection(
        left: Int,
        top: Int,
        right: Int,
        bottom: Int,
        width: Int,
        height: Int
    ): String? {
        if (width <= 0 || height <= 0) return "screen size ${width}x$height is invalid"
        val boxWidth = right - left
        val boxHeight = bottom - top
        if (boxWidth <= 0 || boxHeight <= 0) return "box has no area"
        val centreX = (left + right) / 2f
        val centreY = (top + bottom) / 2f

        // Keep the safe screen-edge checks; only the minimum button size was relaxed.
        if (centreY < height * TOP_LIMIT_RATIO) {
            return "centre y=${centreY.roundToInt()} is inside the top HUD strip " +
                "(< ${(height * TOP_LIMIT_RATIO).roundToInt()})"
        }
        if (centreY > height * BOTTOM_LIMIT_RATIO) {
            return "centre y=${centreY.roundToInt()} is too close to the bottom " +
                "(> ${(height * BOTTOM_LIMIT_RATIO).roundToInt()})"
        }
        if (centreX < width * LEFT_LIMIT_RATIO) {
            return "centre x=${centreX.roundToInt()} is too close to the left edge"
        }
        if (centreX > width * RIGHT_LIMIT_RATIO) {
            return "centre x=${centreX.roundToInt()} is too close to the right edge"
        }

        val minWidth = (width * MIN_WIDTH_RATIO).roundToInt()
        val minHeight = (height * MIN_HEIGHT_RATIO).roundToInt()
        val maxWidth = (width * MAX_WIDTH_RATIO).roundToInt()
        val maxHeight = (height * MAX_HEIGHT_RATIO).roundToInt()
        if (boxWidth < minWidth) {
            return "width ${boxWidth}px is below the ${minWidth}px minimum " +
                "(0.015 x $width)"
        }
        if (boxWidth > maxWidth) return "width ${boxWidth}px is wider than ${maxWidth}px"
        if (boxHeight < minHeight) {
            return "height ${boxHeight}px is below the ${minHeight}px minimum " +
                "(0.008 x $height)"
        }
        if (boxHeight > maxHeight) return "height ${boxHeight}px is taller than ${maxHeight}px"
        return null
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

    private fun bestKeyword(label: String): Keyword? = KEYWORDS
        .filter { matchesKeyword(label, it.text) }
        .maxByOrNull { it.text.length }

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
