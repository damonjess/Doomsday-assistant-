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

    data class StopInfo(val reason: String, val at: Long)
    data class StateInfo(val state: String, val at: Long)

    data class Snapshot(
        val capture: CaptureInfo? = null,
        val captureError: String? = null,
        val captureErrorAt: Long = 0L,
        val ocr: OcrInfo? = null,
        val testOcr: OcrInfo? = null,
        val planner: PlannerInfo? = null,
        val gesture: GestureInfo? = null,
        val stop: StopInfo? = null,
        val state: StateInfo? = null
    )

    data class CaptureStats(val nonBlackPercent: Int, val blank: Boolean)

    private val lock = Any()

    @Volatile
    private var current = Snapshot()

    fun snapshot(): Snapshot = current

    fun recordCapture(width: Int, height: Int, stats: CaptureStats) {
        update {
            it.copy(
                capture = CaptureInfo(width, height, stats.nonBlackPercent, stats.blank, System.currentTimeMillis()),
                captureError = null,
                captureErrorAt = 0L
            )
        }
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
