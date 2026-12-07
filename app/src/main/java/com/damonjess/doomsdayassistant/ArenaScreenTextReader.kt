package com.damonjess.doomsdayassistant

import android.graphics.Bitmap
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/** Reads the current screen as text lines with their on-screen boxes (not cropped). */
class ArenaScreenTextReader {

    private val recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)

    fun read(bitmap: Bitmap): List<ArenaAutoSelectPlanner.OcrToken> {
        var tokens: List<ArenaAutoSelectPlanner.OcrToken> = emptyList()
        val latch = CountDownLatch(1)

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
                latch.countDown()
            }
            .addOnFailureListener { latch.countDown() }

        latch.await(6, TimeUnit.SECONDS)
        return tokens
    }
}
