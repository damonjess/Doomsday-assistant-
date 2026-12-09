package com.damonjess.doomsdayassistant.commander

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.Instant
import java.time.ZoneId
import java.util.Locale
import kotlin.math.roundToInt

val CommanderGold = Color(0xFFE8A33D)
val CommanderGreen = Color(0xFF8FCB6B)
val CommanderRed = Color(0xFFE06A5F)
val CommanderBlue = Color(0xFF6FB3D9)

val CommanderResourceLabels = linkedMapOf(
    "food" to "Food",
    "wood" to "Wood",
    "steel" to "Steel",
    "gasoline" to "Gasoline",
    "gems" to "Gems",
    "stamina" to "Stamina"
)

@Composable
fun CommanderCard(
    modifier: Modifier = Modifier,
    title: String? = null,
    action: (@Composable () -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    Card(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (title != null || action != null) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = title.orEmpty(),
                        modifier = Modifier.weight(1f),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold
                    )
                    action?.invoke()
                }
            }
            content()
        }
    }
}

@Composable
fun CommanderPill(text: String, color: Color = CommanderGold) {
    Surface(
        color = color.copy(alpha = 0.14f),
        shape = RoundedCornerShape(50),
        border = BorderStroke(1.dp, color.copy(alpha = 0.35f))
    ) {
        Text(
            text = text,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
            color = color,
            fontSize = 10.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1
        )
    }
}

@Composable
fun CommanderScore(score: Double, confidence: CommanderConfidence) {
    val color = when (confidence) {
        CommanderConfidence.HIGH -> CommanderGreen
        CommanderConfidence.MEDIUM -> CommanderGold
        CommanderConfidence.LOW -> CommanderRed
    }
    Surface(color = color.copy(alpha = 0.12f), shape = RoundedCornerShape(14.dp)) {
        Column(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = String.format(Locale.US, "%.1f", score),
                color = color,
                fontSize = 20.sp,
                fontWeight = FontWeight.Bold
            )
            Text(
                text = confidence.name.lowercase(Locale.US),
                color = color.copy(alpha = 0.85f),
                fontSize = 9.sp
            )
        }
    }
}

@Composable
fun CommanderFactorBars(factors: Map<String, Double>) {
    Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
        factors.forEach { (key, value) ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = CommanderRules.FACTOR_LABELS[key] ?: key,
                    modifier = Modifier.weight(1f),
                    fontSize = 11.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    text = "${(value * 100).roundToInt()}",
                    fontSize = 11.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            LinearProgressIndicator(
                progress = { value.toFloat() },
                modifier = Modifier.fillMaxWidth().height(4.dp),
                color = CommanderGold,
                trackColor = MaterialTheme.colorScheme.surfaceVariant
            )
        }
        Text(
            text = "Weighted average of the seven factors. 100 would mean maximum on every factor.",
            fontSize = 10.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
fun CommanderPrerequisites(prerequisites: List<String>) {
    if (prerequisites.isEmpty()) return
    Surface(
        color = CommanderRed.copy(alpha = 0.1f),
        shape = RoundedCornerShape(10.dp),
        border = BorderStroke(1.dp, CommanderRed.copy(alpha = 0.25f))
    ) {
        Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text("Prerequisites", fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = CommanderRed)
            prerequisites.forEach { Text("• $it", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurface) }
        }
    }
}

@Composable
fun CommanderCostPills(cost: CommanderCost, showSource: Boolean = true) {
    val pills = mutableListOf<String>()
    if (cost.food > 0) pills += "Food ${formatNumber(cost.food)}"
    if (cost.wood > 0) pills += "Wood ${formatNumber(cost.wood)}"
    if (cost.steel > 0) pills += "Steel ${formatNumber(cost.steel)}"
    if (cost.gasoline > 0) pills += "Gas ${formatNumber(cost.gasoline)}"
    if (cost.gems > 0) pills += "Gems ${formatNumber(cost.gems)}"
    if (cost.xp > 0) pills += "XP ${formatNumber(cost.xp)}"
    if (cost.medals > 0) pills += "Medals ${formatNumber(cost.medals)}"
    if (cost.minutes > 0) pills += formatDuration(cost.minutes)
    if (showSource) pills += costSourceLabel(cost)
    if (pills.isEmpty()) pills += "No resource cost"
    Row(
        modifier = Modifier.horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        pills.forEach { label ->
            val color = when {
                !cost.known -> CommanderRed
                label == costSourceLabel(cost) && cost.source == "demo" -> CommanderBlue
                else -> MaterialTheme.colorScheme.onSurfaceVariant
            }
            CommanderPill(label, color)
        }
    }
}

@Composable
fun CommanderSaveInstead(text: String) {
    Row(verticalAlignment = Alignment.Top) {
        Text("Save instead: ", fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = CommanderGreen)
        Text(text, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

fun costSourceLabel(cost: CommanderCost): String = when {
    !cost.known -> "Cost unknown"
    cost.source == "demo" -> "Demo estimate"
    cost.source == "user" -> "Your cost"
    else -> cost.source
}

fun formatNumber(value: Long): String {
    val abs = if (value < 0) -value else value
    return when {
        abs >= 1_000_000_000L -> String.format(Locale.US, "%.1fB", value / 1_000_000_000.0)
        abs >= 1_000_000L -> String.format(Locale.US, "%.1fM", value / 1_000_000.0)
        abs >= 1_000L -> String.format(Locale.US, "%.0fK", value / 1_000.0)
        else -> value.toString()
    }
}

fun formatDuration(minutes: Int): String {
    if (minutes <= 0) return "instant"
    val days = minutes / 1440
    val hours = (minutes % 1440) / 60
    val mins = minutes % 60
    return when {
        days > 0 -> "${days}d ${hours}h"
        hours > 0 && mins > 0 -> "${hours}h ${mins}m"
        hours > 0 -> "${hours}h"
        else -> "${mins}m"
    }
}

fun countdownText(until: Long, now: Long): String {
    val remaining = until - now
    if (remaining <= 0) return "ready"
    val totalMinutes = (remaining / 60_000L).toInt()
    val days = totalMinutes / 1440
    val hours = (totalMinutes % 1440) / 60
    val minutes = totalMinutes % 60
    return when {
        days > 0 -> "${days}d ${hours}h"
        hours > 0 -> "${hours}h ${minutes}m"
        else -> "${minutes}m"
    }
}

fun nextDailyReset(hour: Int, now: Long): Long {
    val zone = ZoneId.systemDefault()
    val today = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
    var next = today.atTime(hour.coerceIn(0, 23), 0).atZone(zone).toInstant().toEpochMilli()
    if (next <= now) next += 24 * 3_600_000L
    return next
}

fun CommanderResources.valueFor(key: String): Long = when (key) {
    "food" -> food
    "wood" -> wood
    "steel" -> steel
    "gasoline" -> gasoline
    "gems" -> gems
    "stamina" -> stamina
    else -> 0
}

fun CommanderResources.withResource(key: String, value: Long): CommanderResources = when (key) {
    "food" -> copy(food = value)
    "wood" -> copy(wood = value)
    "steel" -> copy(steel = value)
    "gasoline" -> copy(gasoline = value)
    "gems" -> copy(gems = value)
    "stamina" -> copy(stamina = value)
    else -> this
}

fun CommanderResources.withSpeedup(key: String, value: Long): CommanderResources = when (key) {
    "construction" -> copy(speedupConstruction = value)
    "research" -> copy(speedupResearch = value)
    "training" -> copy(speedupTraining = value)
    "healing" -> copy(speedupHealing = value)
    else -> this
}

data class EditField(
    val key: String,
    val label: String,
    val initial: String,
    val numeric: Boolean = false,
    val options: List<String>? = null
)

@Composable
fun ChoiceField(
    label: String,
    options: List<String>,
    selected: String,
    onSelect: (String) -> Unit
) {
    var expanded by remember { mutableStateOf(false) }
    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Text(label, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Box {
            OutlinedButton(
                onClick = { expanded = true },
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = selected,
                    modifier = Modifier.weight(1f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text("▾")
            }
            DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                options.forEach { option ->
                    DropdownMenuItem(
                        text = { Text(option) },
                        onClick = {
                            onSelect(option)
                            expanded = false
                        }
                    )
                }
            }
        }
    }
}

@Composable
fun CommanderEditDialog(
    title: String,
    fields: List<EditField>,
    onDismiss: () -> Unit,
    onSave: (Map<String, String>) -> Unit
) {
    val values = remember(title) {
        mutableStateMapOf<String, String>().apply { fields.forEach { put(it.key, it.initial) } }
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(
                // Hero editing has 11 fields; without scrolling the lower fields were clipped
                // and could not be reached on a normal phone screen.
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                fields.forEach { field ->
                    val value = values[field.key].orEmpty()
                    if (field.options != null) {
                        ChoiceField(
                            label = field.label,
                            options = field.options,
                            selected = value.ifBlank { field.options.first() },
                            onSelect = { values[field.key] = it }
                        )
                    } else {
                        OutlinedTextField(
                            value = value,
                            onValueChange = { values[field.key] = it },
                            label = { Text(field.label) },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                            keyboardOptions = if (field.numeric) {
                                KeyboardOptions(keyboardType = KeyboardType.Number)
                            } else {
                                KeyboardOptions.Default
                            }
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { onSave(values.toMap()) }) { Text("Save") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

@Composable
fun CommanderCostDialog(
    candidate: CommanderCandidate,
    onDismiss: () -> Unit,
    onSave: (CommanderCost) -> Unit
) {
    val cost = candidate.cost
    val values = remember(candidate.id) {
        mutableStateMapOf(
            "food" to cost.food.toString(),
            "wood" to cost.wood.toString(),
            "steel" to cost.steel.toString(),
            "gasoline" to cost.gasoline.toString(),
            "gems" to cost.gems.toString(),
            "xp" to cost.xp.toString(),
            "medals" to cost.medals.toString(),
            "minutes" to cost.minutes.toString()
        )
    }
    var unknown by remember(candidate.id) { mutableStateOf(!cost.known) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Edit cost — ${candidate.detail}") },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    "Current: ${costSourceLabel(cost)}. Replace the estimate with a number from your game, or mark it unknown.",
                    fontSize = 11.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                val rows = listOf(
                    "food" to "Food",
                    "wood" to "Wood",
                    "steel" to "Steel",
                    "gasoline" to "Gasoline",
                    "gems" to "Gems",
                    "xp" to "Hero XP",
                    "medals" to "Medals",
                    "minutes" to "Minutes"
                )
                rows.chunked(2).forEach { pair ->
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        pair.forEach { (key, label) ->
                            OutlinedTextField(
                                value = values[key].orEmpty(),
                                onValueChange = { values[key] = it },
                                label = { Text(label) },
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                modifier = Modifier.weight(1f)
                            )
                        }
                        if (pair.size == 1) Spacer(Modifier.weight(1f))
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked = unknown, onCheckedChange = { unknown = it })
                    Text("Mark this cost as unknown", fontSize = 12.sp)
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                onSave(
                    CommanderCost(
                        food = values["food"].orEmpty().toLongOrNull() ?: 0L,
                        wood = values["wood"].orEmpty().toLongOrNull() ?: 0L,
                        steel = values["steel"].orEmpty().toLongOrNull() ?: 0L,
                        gasoline = values["gasoline"].orEmpty().toLongOrNull() ?: 0L,
                        gems = values["gems"].orEmpty().toLongOrNull() ?: 0L,
                        xp = values["xp"].orEmpty().toLongOrNull() ?: 0L,
                        medals = values["medals"].orEmpty().toLongOrNull() ?: 0L,
                        minutes = (values["minutes"].orEmpty().toIntOrNull() ?: 0).coerceAtLeast(0),
                        known = !unknown,
                        source = if (unknown) "unknown" else "user",
                        key = cost.key
                    )
                )
            }) { Text("Save cost") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

@Composable
fun CommanderOcrDialog(
    ocrText: String,
    parsed: Map<String, Long>,
    onDismiss: () -> Unit,
    onApply: (Map<String, Long>) -> Unit
) {
    val values = remember(parsed) {
        mutableStateMapOf<String, String>().apply {
            CommanderResourceLabels.keys.forEach { key -> put(key, parsed[key]?.toString().orEmpty()) }
        }
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Confirm values from screenshot") },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    "Text recognition read the screenshot on this device. Check every number before applying; OCR can misread digits.",
                    fontSize = 11.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                CommanderResourceLabels.forEach { (key, label) ->
                    OutlinedTextField(
                        value = values[key].orEmpty(),
                        onValueChange = { values[key] = it },
                        label = { Text(label) },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                Text("OCR excerpt", fontSize = 10.sp, fontWeight = FontWeight.SemiBold)
                Text(
                    text = ocrText.take(500),
                    fontSize = 10.sp,
                    maxLines = 8,
                    overflow = TextOverflow.Ellipsis,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        },
        confirmButton = {
            TextButton(onClick = {
                val applied = buildMap {
                    CommanderResourceLabels.keys.forEach { key ->
                        values[key]?.toLongOrNull()?.let { put(key, it.coerceAtLeast(0)) }
                    }
                }
                onApply(applied)
            }) { Text("Apply") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}
