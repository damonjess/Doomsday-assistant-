package com.damonjess.doomsdayassistant

import android.graphics.Bitmap
import android.os.SystemClock
import android.util.Log
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/** Reads the current screen as text lines with their on-screen boxes (not cropped). */
class ArenaScreenTextReader : java.io.Closeable {

    /** One reader is used for one screen; release its native model when done. */
    override fun close() {
        runCatching { recognizer.close() }
    }

    data class ReadResult(
        val tokens: List<ArenaAutoSelectPlanner.OcrToken>,
        val error: String? = null,
        val timedOut: Boolean = false,
        val elapsedMs: Long = 0L
    )

    private val recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)

    fun read(bitmap: Bitmap): List<ArenaAutoSelectPlanner.OcrToken> = readDetailed(bitmap).tokens

    /**
     * Same read, but reports why it failed instead of silently returning an empty list.
     * ML Kit callbacks run on the main thread; callers must not call this on the main thread.
     */
    fun readDetailed(bitmap: Bitmap, isTest: Boolean = false): ReadResult {
        val label = if (isTest) "Test OCR" else "OCR"
        val startedAt = SystemClock.elapsedRealtime()
        var tokens: List<ArenaAutoSelectPlanner.OcrToken> = emptyList()
        var error: String? = null
        var timedOut = false
        val latch = CountDownLatch(1)

        Log.d(TAG, "$label start: ${bitmap.width}x${bitmap.height}")

        recognizer.process(InputImage.fromBitmap(bitmap, 0))
            .addOnSuccessListener { visionText ->
                tokens = visionText.textBlocks.flatMap { block ->
                    block.lines.mapNotNull { line ->
                        val box = line.boundingBox ?: return@mapNotNull null
                        ArenaAutoSelectPlanner.OcrToken(
                            text = line.text,
                            left = box.left,
                            top = box.top,
                            right = box.right,
                            bottom = box.bottom
                        )
                    }
                }
                Log.d(TAG, "$label ML Kit success: ${tokens.size} token(s)")
                tokens.forEach { token ->
                    Log.d(
                        TAG,
                        "$label token: \"${token.text.replace("\n", "\\n")}\" " +
                            "[${token.left},${token.top},${token.right},${token.bottom}]"
                    )
                }
                latch.countDown()
            }
            .addOnFailureListener { exception ->
                error = exception.message ?: exception.javaClass.simpleName
                Log.e(TAG, "$label ML Kit failed: $error", exception)
                latch.countDown()
            }

        val completed = try {
            latch.await(OCR_TIMEOUT_SECONDS, TimeUnit.SECONDS)
        } catch (interrupted: InterruptedException) {
            Thread.currentThread().interrupt()
            error = "OCR interrupted"
            false
        }

        if (!completed) {
            timedOut = true
            Log.w(
                TAG,
                "$label TIMED OUT after ${OCR_TIMEOUT_SECONDS}s " +
                    "(tokens received so far: ${tokens.size})"
            )
        }

        val elapsedMs = SystemClock.elapsedRealtime() - startedAt
        val snapshot = tokens.toList()
        when {
            timedOut -> Unit
            error != null -> Log.e(TAG, "$label failed after ${elapsedMs}ms: $error")
            snapshot.isEmpty() -> Log.w(TAG, "$label finished in ${elapsedMs}ms with ZERO tokens")
            else -> Log.d(TAG, "$label finished in ${elapsedMs}ms with ${snapshot.size} token(s)")
        }

        AutomationDiagnostics.recordOcr(snapshot, error, timedOut, elapsedMs, isTest)
        return ReadResult(snapshot, error, timedOut, elapsedMs)
    }

    companion object {
        private const val TAG = "DoomsdayCapture"
        private const val OCR_TIMEOUT_SECONDS = 6L
    }
}
