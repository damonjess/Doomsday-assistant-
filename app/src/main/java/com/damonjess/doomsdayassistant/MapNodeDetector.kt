package com.damonjess.doomsdayassistant

import android.graphics.Bitmap
import android.graphics.Color
import kotlin.math.max
import kotlin.math.min

/**
 * Finds gem-node candidates on the world-map screen.
 *
 * The game draws nodes as small, bright, saturated crystal sprites with no readable label, so this
 * works on pixels rather than OCR. It deliberately reports *candidates*: the HUD is excluded by
 * position, blobs must be compact and roughly square, and overlapping finds are merged. The user
 * confirms the result visually, so a false candidate is harmless while a missed node only needs a
 * second scan at a closer zoom.
 */
object MapNodeDetector {

    data class Node(val x: Float, val y: Float, val radius: Float, val score: Float)

    private const val SCALE = 3
    private const val MAX_NODES = 12

    fun detect(bitmap: Bitmap): List<Node> {
        val scaledWidth = bitmap.width / SCALE
        val scaledHeight = bitmap.height / SCALE
        if (scaledWidth < 80 || scaledHeight < 60) return emptyList()

        val scaled = Bitmap.createScaledBitmap(bitmap, scaledWidth, scaledHeight, true)
        val pixels = IntArray(scaledWidth * scaledHeight)
        scaled.getPixels(pixels, 0, scaledWidth, 0, 0, scaledWidth, scaledHeight)
        scaled.recycle()

        val hsv = FloatArray(3)
        val mask = BooleanArray(pixels.size)
        for (index in pixels.indices) {
            val x = index % scaledWidth
            val y = index / scaledWidth
            if (isHud(x.toFloat() / scaledWidth, y.toFloat() / scaledHeight)) continue
            Color.colorToHSV(pixels[index], hsv)
            mask[index] = isGemColor(hsv[0], hsv[1], hsv[2])
        }

        val minArea = max(12, pixels.size / 9000)
        val maxArea = max(minArea + 1, pixels.size / 60)
        val minBox = 3
        val maxBox = max(10, min(scaledWidth, scaledHeight) / 8)

        val visited = BooleanArray(pixels.size)
        val raw = mutableListOf<Node>()
        for (start in pixels.indices) {
            if (visited[start] || !mask[start]) continue
            var area = 0
            var minX = scaledWidth
            var maxX = 0
            var minY = scaledHeight
            var maxY = 0
            val queue = ArrayDeque<Int>()
            queue.add(start)
            visited[start] = true

            while (queue.isNotEmpty()) {
                val current = queue.removeFirst()
                val x = current % scaledWidth
                val y = current / scaledWidth
                area++
                if (x < minX) minX = x
                if (x > maxX) maxX = x
                if (y < minY) minY = y
                if (y > maxY) maxY = y
                val neighbours = intArrayOf(current - 1, current + 1, current - scaledWidth, current + scaledWidth)
                for (neighbour in neighbours) {
                    if (neighbour !in pixels.indices) continue
                    val nx = neighbour % scaledWidth
                    val ny = neighbour / scaledWidth
                    if (kotlin.math.abs(nx - x) + kotlin.math.abs(ny - y) != 1) continue
                    if (!visited[neighbour] && mask[neighbour]) {
                        visited[neighbour] = true
                        queue.add(neighbour)
                    }
                }
            }

            val boxWidth = maxX - minX + 1
            val boxHeight = maxY - minY + 1
            if (area !in minArea..maxArea) continue
            if (boxWidth !in minBox..maxBox || boxHeight !in minBox..maxBox) continue
            if (boxWidth.toFloat() / boxHeight !in 0.4f..2.5f) continue
            val fill = area.toFloat() / (boxWidth * boxHeight)
            if (fill < 0.40f) continue

            raw.add(
                Node(
                    x = ((minX + maxX) / 2f) / scaledWidth,
                    y = ((minY + maxY) / 2f) / scaledHeight,
                    radius = (max(boxWidth, boxHeight) / 2f) / scaledWidth,
                    score = fill * area
                )
            )
        }

        val accepted = mutableListOf<Node>()
        for (candidate in raw.sortedByDescending { it.score }) {
            val tooClose = accepted.any { existing ->
                val dx = existing.x - candidate.x
                val dy = existing.y - candidate.y
                kotlin.math.sqrt(dx * dx + dy * dy) < 0.03f
            }
            if (!tooClose) accepted.add(candidate)
            if (accepted.size >= MAX_NODES) break
        }
        return accepted.sortedBy { it.y }
    }

    /**
     * Crystal hues: cyan/teal, violet and magenta. Plain blue is excluded because alliance
     * buildings and territory fills use it across the whole map.
     */
    internal fun isGemColor(hue: Float, saturation: Float, value: Float): Boolean {
        if (saturation < 0.55f || value < 0.55f) return false
        return hue in 165f..205f || hue in 255f..345f
    }

    /** HUD and control strips that are never part of the map surface. */
    internal fun isHud(nx: Float, ny: Float): Boolean {
        if (ny < 0.085f || ny > 0.90f) return true
        // Minimap and the right-hand hero rail.
        if (nx > 0.86f && ny < 0.42f) return true
        if (nx > 0.93f) return true
        // Left icon column (alliance, buildings, book, binoculars).
        if (nx < 0.085f && ny > 0.10f && ny < 0.90f) return true
        // Shelter button and the chat feed.
        if (nx < 0.32f && ny > 0.80f) return true
        return false
    }
}
