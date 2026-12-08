package com.damonjess.doomsdayassistant

import android.graphics.Bitmap
import android.graphics.Color
import kotlin.math.max
import kotlin.math.min

/**
 * Last observed values from the capture → OCR → planner → gesture pipeline.
 * Plain in-memory state so it works without a server and is easy to inspect on-device.
 */
object AutomationDiagnostics {

    data class CaptureInfo(
        val width: Int,
        val height: Int,
        val nonBlackPercent: Int,
        val blank: Boolean,
        /** Milliseconds between the frame being produced and being read; -1 when unknown. */
        val frameAgeMs: Long,
        /** True when the frame was produced after the last tap or capture request. */
        val fresh: Boolean,
        val at: Long
    )

    data class OcrInfo(
        val tokens: List<ArenaAutoSelectPlanner.OcrToken>,
        val error: String?,
        val timedOut: Boolean,
        val millis: Long,
        val at: Long
    )

    data class PlannerInfo(
        val source: String,
        val reason: String,
        val detail: String,
        val tokenCount: Int,
        val at: Long
    )

    data class GestureInfo(
        val accepted: Boolean,
        val target: String,
        val at: Long
    )

    data class AlignmentInfo(
        val captureWidth: Int,
        val captureHeight: Int,
        val displayWidth: Int,
        val displayHeight: Int,
        val rotation: Int,
        val aligned: Boolean,
        val swapped: Boolean,
        val summary: String,
        val at: Long
    )

    /** Auto-Play's read-only page guard: the landmark it matched, or null when it allowed the step. */
    data class GuardInfo(
        val source: String,
        val evidence: String?,
        val tokenCount: Int,
        val at: Long
    )

    data class TapTestInfo(
        val targetX: Float,
        val targetY: Float,
        val touchX: Float,
        val touchY: Float,
        val ringX: Float,
        val ringY: Float,
        val tolerancePx: Float,
        val tapAccepted: Boolean,
        val passed: Boolean,
        val note: String,
        val at: Long
    )

    data class StopInfo(val reason: String, val at: Long)
    data class StateInfo(val state: String, val at: Long)

    data class Snapshot(
        val capture: CaptureInfo? = null,
        val captureError: String? = null,
        val captureErrorAt: Long = 0L,
        val alignment: AlignmentInfo? = null,
        val ocr: OcrInfo? = null,
        val testOcr: OcrInfo? = null,
        val planner: PlannerInfo? = null,
        val guard: GuardInfo? = null,
        val tapTest: TapTestInfo? = null,
        val gesture: GestureInfo? = null,
        val stop: StopInfo? = null,
        val state: StateInfo? = null
    )

    data class CaptureStats(val nonBlackPercent: Int, val blank: Boolean)

    private val lock = Any()

    @Volatile
    private var current = Snapshot()

    fun snapshot(): Snapshot = current

    fun recordCapture(
        width: Int,
        height: Int,
        stats: CaptureStats,
        frameAgeMs: Long,
        fresh: Boolean
    ) {
        update {
            it.copy(
                capture = CaptureInfo(
                    width,
                    height,
                    stats.nonBlackPercent,
                    stats.blank,
                    frameAgeMs,
                    fresh,
                    System.currentTimeMillis()
                ),
                captureError = null,
                captureErrorAt = 0L
            )
        }
    }

    fun recordAlignment(alignment: ScreenAlignment) {
        update {
            it.copy(
                alignment = AlignmentInfo(
                    captureWidth = alignment.captureWidth,
                    captureHeight = alignment.captureHeight,
                    displayWidth = alignment.displayWidth,
                    displayHeight = alignment.displayHeight,
                    rotation = alignment.rotation,
                    aligned = alignment.aligned,
                    swapped = alignment.rotatedMismatch,
                    summary = alignment.summary,
                    at = System.currentTimeMillis()
                )
            )
        }
    }

    fun recordGuard(source: String, evidence: String?, tokenCount: Int) {
        update {
            it.copy(guard = GuardInfo(source, evidence, tokenCount, System.currentTimeMillis()))
        }
    }

    fun recordTapTest(info: TapTestInfo) {
        update { it.copy(tapTest = info) }
    }

    fun recordTapTestFailure(note: String) {
        recordTapTest(
            TapTestInfo(
                targetX = Float.NaN,
                targetY = Float.NaN,
                touchX = Float.NaN,
                touchY = Float.NaN,
                ringX = Float.NaN,
                ringY = Float.NaN,
                tolerancePx = 0f,
                tapAccepted = false,
                passed = false,
                note = note,
                at = System.currentTimeMillis()
            )
        )
    }

    fun recordCaptureError(message: String) {
        update { it.copy(captureError = message, captureErrorAt = System.currentTimeMillis()) }
    }

    fun recordOcr(
        tokens: List<ArenaAutoSelectPlanner.OcrToken>,
        error: String?,
        timedOut: Boolean,
        millis: Long,
        isTest: Boolean
    ) {
        val info = OcrInfo(tokens.toList(), error, timedOut, millis, System.currentTimeMillis())
        update { if (isTest) it.copy(testOcr = info) else it.copy(ocr = info) }
    }

    fun recordTestOcrFailure(message: String) {
        val info = OcrInfo(emptyList(), message, false, 0L, System.currentTimeMillis())
        update { it.copy(testOcr = info) }
    }

    fun recordPlanner(source: String, reason: String, detail: String, tokenCount: Int) {
        update {
            it.copy(
                planner = PlannerInfo(source, reason, detail, tokenCount, System.currentTimeMillis())
            )
        }
    }

    fun recordGesture(accepted: Boolean, target: String) {
        update {
            it.copy(gesture = GestureInfo(accepted, target, System.currentTimeMillis()))
        }
    }

    fun recordStop(reason: String) {
        update { it.copy(stop = StopInfo(reason, System.currentTimeMillis())) }
    }

    fun recordState(state: String) {
        update { it.copy(state = StateInfo(state, System.currentTimeMillis())) }
    }

    /** Samples the bitmap so a black/empty MediaProjection frame is obvious in the log. */
    fun analyse(bitmap: Bitmap): CaptureStats {
        val width = bitmap.width
        val height = bitmap.height
        if (width <= 0 || height <= 0) return CaptureStats(0, true)
        val step = max(1, min(width, height) / 48)
        var sampled = 0
        var lit = 0
        var y = 0
        while (y < height) {
            var x = 0
            while (x < width) {
                val pixel = bitmap.getPixel(x, y)
                val brightness = Color.red(pixel) + Color.green(pixel) + Color.blue(pixel)
                sampled++
                if (Color.alpha(pixel) > 0 && brightness > 30) lit++
                x += step
            }
            y += step
        }
        val percent = if (sampled == 0) 0 else (lit * 100) / sampled
        return CaptureStats(percent, percent < 2)
    }

    private inline fun update(block: (Snapshot) -> Snapshot) {
        synchronized(lock) {
            current = block(current)
        }
    }
}
