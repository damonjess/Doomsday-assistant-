package com.damonjess.doomsdayassistant

import android.graphics.Bitmap
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

class TalentScreenAnalyzer {

    private val recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)

    data class TalentAnalysis(val pointsAvailable: Int, val trees: List<TalentTree>, val recommendations: List<String>)
    data class TalentTree(val name: String, val nodes: List<TalentNode>, val completionPercent: Float)
    data class TalentNode(val current: Int, val max: Int, val isMaxed: Boolean)

    fun analyze(bitmap: Bitmap, rawText: String): TalentAnalysis {
        val extractor = ScreenRegionExtractor(bitmap)
        val regions = extractor.getTalentTreeRegions()
        fun regionText(name: String) = ocr(extractor.crop(regions.first { it.name == name }))

        val pointsText = regionText("talent_points")
        val pointsAvailable = extractTalentPoints("$pointsText\n$rawText")
        val infantryTree = parseTree("Infantry", "$rawText\n${regionText("infantry_tree")}")
        val generalTree = parseTree("General", "$rawText\n${regionText("general_tree")}")
        val skillsTree = parseTree("Skills", "$rawText\n${regionText("skills_tree")}")
        val trees = listOf(infantryTree, generalTree, skillsTree)

        return TalentAnalysis(pointsAvailable, trees, generateTalentRecommendations(pointsAvailable, trees))
    }

    private fun extractTalentPoints(text: String): Int {
        return Regex("""talent\s*points?\s*[:=]?\s*(\d+)""", RegexOption.IGNORE_CASE)
            .find(text)?.groupValues?.getOrNull(1)?.toIntOrNull() ?: 0
    }

    private fun parseTree(name: String, text: String): TalentTree {
        val section = extractTreeSection(name, text)
        val values = CaptureParsing.parseFractionPairs(section)
            .filter { (_, max) -> max in 1..10 }
            .distinct()
        val nodes = values.map { (current, max) -> TalentNode(current, max, current >= max) }
        val totalPoints = nodes.sumOf { it.max }
        val investedPoints = nodes.sumOf { it.current }
        val completion = if (totalPoints > 0) investedPoints.toFloat() / totalPoints else 0f
        return TalentTree(name, nodes, completion)
    }

    private fun extractTreeSection(treeName: String, text: String): String {
        val lines = text.lines()
        val start = lines.indexOfFirst { it.contains(treeName, ignoreCase = true) }
        if (start < 0) return text
        val nextHeader = lines.drop(start + 1).indexOfFirst { line ->
            listOf("Infantry", "General", "Skills").any { label ->
                !label.equals(treeName, ignoreCase = true) && line.contains(label, ignoreCase = true)
            }
        }
        val end = if (nextHeader < 0) lines.size else start + 1 + nextHeader
        return lines.subList(start, end).joinToString("\n")
    }

    private fun generateTalentRecommendations(pointsAvailable: Int, trees: List<TalentTree>): List<String> {
        val recs = mutableListOf<String>()
        recs.add("Talent tree analysis")
        if (pointsAvailable > 0) recs.add("You have $pointsAvailable talent points ready to spend.")

        val readableTrees = trees.filter { it.nodes.isNotEmpty() }
        if (readableTrees.isEmpty()) {
            recs.add("Node levels were not readable. Zoom the tree so its level fractions are visible, then capture again.")
            return recs
        }

        readableTrees.forEach { tree ->
            val percent = (tree.completionPercent * 100).toInt()
            val incomplete = tree.nodes.filterNot { it.isMaxed }
            recs.add("${tree.name}: $percent% complete (${tree.nodes.count { it.isMaxed }}/${tree.nodes.size} nodes maxed).")
            incomplete.minByOrNull { it.current.toFloat() / it.max }?.let { node ->
                recs.add("${tree.name} next node: ${node.current}/${node.max}.")
            }
        }

        val leastComplete = readableTrees.minByOrNull { it.completionPercent }
        leastComplete?.let { recs.add("Spend the next point in the ${it.name} node with the lowest completion first, unless your current arena team depends on another tree.") }
        if (pointsAvailable == 0) recs.add("No unspent points detected; save points until you can complete the current priority node.")
        return recs
    }

    private fun ocr(imageBitmap: Bitmap): String {
        var result = ""
        val latch = CountDownLatch(1)
        recognizer.process(InputImage.fromBitmap(imageBitmap, 0))
            .addOnSuccessListener { result = it.text; latch.countDown() }
            .addOnFailureListener { latch.countDown() }
        latch.await(4, TimeUnit.SECONDS)
        return result
    }
}
