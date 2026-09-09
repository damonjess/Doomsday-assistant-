package com.damonjess.doomsdayassistant

import android.graphics.Bitmap

class InventoryScannerSession {
    private val analyzer = InventoryAnalyzer()
    private var lastFrameSignatures = setOf<String>()
    
    private var totalMinutes: Long = 0L

    fun processFrame(bitmap: Bitmap): String {
        val currentItems = analyzer.analyzeFrame(bitmap)
        val currentSignatures = currentItems.map { it.signature }.toSet()

        // Deduplication: Only count items whose signature was NOT in the previous frame
        val newItems = currentItems.filter { it.signature !in lastFrameSignatures }
        
        newItems.forEach { item ->
            totalMinutes += (item.durationMinutes * item.quantity)
        }

        // Save current frame's signatures for the next comparison
        lastFrameSignatures = currentSignatures

        return formatTotalTime(totalMinutes)
    }

    fun reset() {
        totalMinutes = 0L
        lastFrameSignatures = emptySet()
    }

    private fun formatTotalTime(minutes: Long): String {
        val days = minutes / 1440
        val hours = (minutes % 1440) / 60
        val mins = minutes % 60
        
        return buildString {
            if (days > 0) append("${days}d ")
            if (hours > 0) append("${hours}h ")
            append("${mins}m")
        }.ifBlank { "0m" }
    }
}
