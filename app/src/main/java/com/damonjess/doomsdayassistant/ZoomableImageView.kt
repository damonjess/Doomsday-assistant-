package com.damonjess.doomsdayassistant

import android.content.Context
import android.graphics.Matrix
import android.graphics.drawable.Drawable
import android.util.AttributeSet
import android.view.GestureDetector
import android.view.MotionEvent
import android.view.ScaleGestureDetector
import androidx.appcompat.widget.AppCompatImageView
import kotlin.math.min

/** Full-screen evidence view with pinch, double-tap, and drag navigation. */
class ZoomableImageView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyle: Int = 0
) : AppCompatImageView(context, attrs, defStyle) {

    private val transform = Matrix()
    private var zoom = 1f
    private var lastX = 0f
    private var lastY = 0f

    private val scaleDetector = ScaleGestureDetector(context,
        object : ScaleGestureDetector.SimpleOnScaleGestureListener() {
            override fun onScale(detector: ScaleGestureDetector): Boolean {
                val nextZoom = (zoom * detector.scaleFactor).coerceIn(1f, 6f)
                val change = nextZoom / zoom
                transform.postScale(change, change, detector.focusX, detector.focusY)
                zoom = nextZoom
                imageMatrix = transform
                return true
            }
        }
    )

    private val gestures = GestureDetector(context,
        object : GestureDetector.SimpleOnGestureListener() {
            override fun onDoubleTap(event: MotionEvent): Boolean {
                if (zoom > 1.1f) resetToFit()
                else zoomAt(3f, event.x, event.y)
                return true
            }
        }
    )

    init {
        scaleType = ScaleType.MATRIX
        isClickable = true
    }

    override fun setImageDrawable(drawable: Drawable?) {
        super.setImageDrawable(drawable)
        post { resetToFit() }
    }

    override fun onSizeChanged(width: Int, height: Int, oldWidth: Int, oldHeight: Int) {
        super.onSizeChanged(width, height, oldWidth, oldHeight)
        post { resetToFit() }
    }

    private fun resetToFit() {
        val drawable = drawable ?: return
        if (width <= 0 || height <= 0 || drawable.intrinsicWidth <= 0 || drawable.intrinsicHeight <= 0) return
        val scale = min(width.toFloat() / drawable.intrinsicWidth, height.toFloat() / drawable.intrinsicHeight)
        val renderedWidth = drawable.intrinsicWidth * scale
        val renderedHeight = drawable.intrinsicHeight * scale
        transform.reset()
        transform.postScale(scale, scale)
        transform.postTranslate((width - renderedWidth) / 2f, (height - renderedHeight) / 2f)
        zoom = 1f
        imageMatrix = transform
    }

    private fun zoomAt(targetZoom: Float, focusX: Float, focusY: Float) {
        val clamped = targetZoom.coerceIn(1f, 6f)
        val change = clamped / zoom
        transform.postScale(change, change, focusX, focusY)
        zoom = clamped
        imageMatrix = transform
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        scaleDetector.onTouchEvent(event)
        gestures.onTouchEvent(event)
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                lastX = event.x
                lastY = event.y
                parent?.requestDisallowInterceptTouchEvent(true)
            }
            MotionEvent.ACTION_MOVE -> if (!scaleDetector.isInProgress && zoom > 1f) {
                transform.postTranslate(event.x - lastX, event.y - lastY)
                imageMatrix = transform
                lastX = event.x
                lastY = event.y
            }
        }
        return true
    }
}
