package com.damonjess.doomsdayassistant

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import java.io.File
import java.io.FileOutputStream
import java.util.UUID

/** Stores a legible on-device Profile image as evidence for a reviewed capture. */
object ProfileEvidenceStore {
    private const val DIRECTORY = "profile-evidence"
    fun save(context: Context, source: Bitmap): String? = runCatching {
        val directory = File(context.filesDir, DIRECTORY).apply { mkdirs() }
        // MediaProjection can return a large mostly-black canvas with the landscape game surface
        // rendered in its centre. Retain the game surface at source resolution, not the canvas.
        val evidence = cropGameSurface(source)
        val file = File(directory, "profile-${System.currentTimeMillis()}-${UUID.randomUUID()}.jpg")
        FileOutputStream(file).use { output -> evidence.compress(Bitmap.CompressFormat.JPEG, 96, output) }
        if (evidence !== source) evidence.recycle()
        file.absolutePath
    }.getOrNull()

    /**
     * Removes only substantial black canvas margins. If the source is already a normal full-frame
     * game image, it is returned unchanged. This does not inspect or alter the hero/stat content.
     */
    internal fun cropGameSurface(source: Bitmap): Bitmap {
        val step = (maxOf(source.width, source.height) / 900).coerceAtLeast(1)
        var left = source.width
        var top = source.height
        var right = -1
        var bottom = -1
        for (y in 0 until source.height step step) {
            for (x in 0 until source.width step step) {
                val color = source.getPixel(x, y)
                // Treat near-black pixels as a blank virtual-display canvas. Game artwork and
                // interface elements have sufficient brightness in at least one colour channel.
                if (((color shr 16) and 0xFF) > 20 || ((color shr 8) and 0xFF) > 20 || (color and 0xFF) > 20) {
                    left = minOf(left, x); right = maxOf(right, x)
                    top = minOf(top, y); bottom = maxOf(bottom, y)
                }
            }
        }
        if (right <= left || bottom <= top) return source
        val padding = step * 3
        left = (left - padding).coerceAtLeast(0)
        top = (top - padding).coerceAtLeast(0)
        right = (right + padding).coerceAtMost(source.width - 1)
        bottom = (bottom + padding).coerceAtMost(source.height - 1)
        val cropWidth = right - left + 1
        val cropHeight = bottom - top + 1
        val cropArea = cropWidth.toLong() * cropHeight
        val sourceArea = source.width.toLong() * source.height
        val aspect = cropWidth.toFloat() / cropHeight
        val isLandscapeGameSurface = aspect in 1.4f..3.2f
        val removesMeaningfulMargins = cropArea < sourceArea * 0.92
        return if (isLandscapeGameSurface && removesMeaningfulMargins) {
            Bitmap.createBitmap(source, left, top, cropWidth, cropHeight)
        } else source
    }

    fun load(path: String?): Bitmap? = path?.takeIf { File(it).isFile }?.let(BitmapFactory::decodeFile)
}

/** Validates reviewed fields before they become an Arena input. */
object ProfileReviewValidator {
    data class Fields(
        val name: String,
        val level: Int,
        val stars: Int,
        val power: Long,
        val dmg: Int,
        val hp: Int,
        val def: Int,
        val squad: Int
    )

    data class Result(val valid: Boolean, val message: String)

    fun validate(fields: Fields): Result {
        val errors = mutableListOf<String>()
        if (fields.name.trim().length < 2) errors += "Enter the hero name shown on the Profile."
        if (fields.level !in 1..100) errors += "Level must be between 1 and 100."
        if (fields.stars !in 0..10) errors += "Stars must be between 0 and 10."
        if (fields.power !in 1L..10_000_000_000L) errors += "Enter the visible Might total."
        if (fields.dmg !in 1..250_000) errors += "Enter DMG from its labelled row; do not use EXP here."
        if (fields.hp !in 1..100_000_000) errors += "Enter HP from its labelled row."
        if (fields.def !in 1..10_000_000) errors += "Enter DEF from its labelled row."
        if (fields.squad !in 1..10_000_000) errors += "Enter the labelled Squad total."
        if (fields.power > 0 && fields.dmg > fields.power) errors += "DMG cannot exceed the visible Might total."
        return if (errors.isEmpty()) Result(true, "Values reviewed. Save this Profile to use it in Arena analysis.")
        else Result(false, errors.joinToString("\n"))
    }
}
