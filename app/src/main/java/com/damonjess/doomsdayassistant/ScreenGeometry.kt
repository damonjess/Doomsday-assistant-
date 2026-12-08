package com.damonjess.doomsdayassistant

import android.content.Context
import android.util.DisplayMetrics
import android.view.Surface
import android.view.WindowManager

/** Screen size in the coordinate space used by MediaProjection frames and accessibility taps. */
data class DisplayGeometry(
    val width: Int,
    val height: Int,
    val rotation: Int,
    val densityDpi: Int
)

/**
 * Compares a captured frame with the current display.
 *
 * A VirtualDisplay mirrors the display 1:1 only while both keep the same size and orientation. If
 * the device is rotated after capture starts, screenshots keep the old shape and planner
 * coordinates no longer land on the button they were read from.
 */
data class ScreenAlignment(
    val captureWidth: Int,
    val captureHeight: Int,
    val displayWidth: Int,
    val displayHeight: Int,
    val rotation: Int
) {
    val sameSize: Boolean
        get() = captureWidth == displayWidth && captureHeight == displayHeight

    /** The device rotated after the VirtualDisplay was created. */
    val rotatedMismatch: Boolean
        get() = !sameSize && captureWidth == displayHeight && captureHeight == displayWidth

    val aligned: Boolean get() = sameSize

    val summary: String
        get() = when {
            aligned -> "capture matches the display"
            rotatedMismatch ->
                "device rotated since capture started ($captureWidth x $captureHeight vs " +
                    "$displayWidth x $displayHeight) — restart the assistant"
            else ->
                "capture is $captureWidth x $captureHeight but the display is " +
                    "$displayWidth x $displayHeight — taps will land off target"
        }
}

object ScreenGeometry {

    /**
     * The full display, including the bars MediaProjection also captures. This is the size the
     * VirtualDisplay is created with and the space accessibility gestures are addressed in; using
     * the app window metrics here would make the capture smaller than the screen.
     */
    fun read(context: Context): DisplayGeometry {
        val windowManager = context.getSystemService(Context.WINDOW_SERVICE) as WindowManager
        @Suppress("DEPRECATION")
        val display = windowManager.defaultDisplay
        @Suppress("DEPRECATION")
        val rotation = display.rotation
        val metrics = DisplayMetrics()
        @Suppress("DEPRECATION")
        display.getRealMetrics(metrics)
        return DisplayGeometry(metrics.widthPixels, metrics.heightPixels, rotation, metrics.densityDpi)
    }

    fun compare(display: DisplayGeometry, captureWidth: Int, captureHeight: Int): ScreenAlignment =
        ScreenAlignment(
            captureWidth = captureWidth,
            captureHeight = captureHeight,
            displayWidth = display.width,
            displayHeight = display.height,
            rotation = display.rotation
        )

    fun rotationLabel(rotation: Int): String = when (rotation) {
        Surface.ROTATION_90 -> "90°"
        Surface.ROTATION_180 -> "180°"
        Surface.ROTATION_270 -> "270°"
        else -> "0°"
    }
}
