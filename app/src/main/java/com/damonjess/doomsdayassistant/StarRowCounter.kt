package com.damonjess.doomsdayassistant

/**
 * Counts star icons in a binary mask of the star row.
 *
 * Kept as plain Kotlin so the counting rules can be tested without Android graphics. Icon sizes are
 * relative to the crop: a star fills a good part of the row height, is roughly square, and is a
 * solid shape. Decorations such as the gold LV ring are far wider than one star and are ignored.
 */
object StarRowCounter {

    fun count(mask: BooleanArray, width: Int, height: Int): Int {
        if (width <= 0 || height <= 0 || mask.size < width * height) return 0
        val visited = BooleanArray(width * height)
        val minWidth = maxOf(4, width / 40)
        val maxWidth = maxOf(minWidth + 1, width / 4)
        val minHeight = maxOf(4, height / 4)
        var stars = 0

        for (startY in 0 until height) {
            for (startX in 0 until width) {
                val startIndex = startY * width + startX
                if (visited[startIndex] || !mask[startIndex]) continue

                var pixels = 0
                var minX = startX
                var maxX = startX
                var minY = startY
                var maxY = startY
                val queue = ArrayDeque<Int>()
                queue.add(startIndex)
                visited[startIndex] = true

                while (queue.isNotEmpty()) {
                    val current = queue.removeFirst()
                    val x = current % width
                    val y = current / width
                    pixels++
                    if (x < minX) minX = x
                    if (x > maxX) maxX = x
                    if (y < minY) minY = y
                    if (y > maxY) maxY = y
                    // Four-neighbour flood fill: stars are separated by a small gap, and merging
                    // touching icons would under-count the row.
                    val neighbours = intArrayOf(current - 1, current + 1, current - width, current + width)
                    for (neighbour in neighbours) {
                        if (neighbour !in 0 until width * height) continue
                        val nx = neighbour % width
                        val ny = neighbour / width
                        if (kotlin.math.abs(nx - x) + kotlin.math.abs(ny - y) != 1) continue
                        if (!visited[neighbour] && mask[neighbour]) {
                            visited[neighbour] = true
                            queue.add(neighbour)
                        }
                    }
                }

                val boxWidth = maxX - minX + 1
                val boxHeight = maxY - minY + 1
                val fill = pixels.toFloat() / (boxWidth * boxHeight)
                val ratio = boxWidth.toFloat() / boxHeight
                if (pixels >= 20 &&
                    boxWidth in minWidth..maxWidth &&
                    boxHeight in minHeight..height &&
                    fill >= 0.25f &&
                    ratio in 0.35f..2.2f
                ) {
                    stars++
                }
            }
        }
        return stars.coerceIn(0, 12)
    }
}
