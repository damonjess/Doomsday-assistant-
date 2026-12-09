package com.damonjess.doomsdayassistant.commander

import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import java.util.Locale

/* ------------------------------------------------------------------ dashboard */

@Composable
fun CommanderDashboardScreen(
    state: CommanderState,
    now: Long,
    onOpenTab: (CommanderTab) -> Unit,
    onEditCost: (CommanderCandidate) -> Unit
) {
    val recommendations = remember(state) { CommanderRules.scoreCandidates(state) }
    val plan = remember(state) { CommanderRules.buildPlan(state) }
    val top = recommendations.firstOrNull()
    val nextStep = plan.firstOrNull { it.status == CommanderStepStatus.NEXT }
    val goal = CommanderGoal.fromId(state.profile.goal)
    val pin = CommanderPinnedGoal.fromId(state.profile.pinnedGoal)

    if (top != null) {
        CommanderCard(
            title = "Next best action",
            action = {
                TextButton(onClick = { onOpenTab(CommanderTab.RECOMMENDATIONS) }) { Text("All", fontSize = 11.sp) }
            }
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                CommanderScore(top.score, top.confidence)
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    Text(top.title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        CommanderPill(top.candidate.category)
                        CommanderPill(top.confidence.name.lowercase(Locale.US), confidenceColor(top.confidence))
                    }
                }
            }
            Text(top.why, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            CommanderCostPills(top.cost)
            CommanderPrerequisites(top.candidate.prerequisites)
            CommanderSaveInstead(top.saveInstead)
            Row {
                TextButton(onClick = { onEditCost(top.candidate) }) { Text("Edit cost", fontSize = 11.sp) }
                TextButton(onClick = { onOpenTab(CommanderTab.PLANNER) }) { Text("Open planner", fontSize = 11.sp) }
            }
        }
    } else {
        CommanderCard(title = "Next best action") {
            Text("Add a building, research project or hero in Resources to generate recommendations.")
        }
    }

    CommanderCard(title = "Pinned plan") {
        Text(pin.label, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
        Text(pin.blurb, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (nextStep != null) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                CommanderPill("Next", CommanderGold)
                Text(nextStep.title, fontSize = 13.sp, fontWeight = FontWeight.Medium)
            }
            if (nextStep.note.isNotBlank()) {
                Text(nextStep.note, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            CommanderCostPills(nextStep.cost)
        } else {
            Text("Every actionable step is marked done. Pin another goal or add data.", fontSize = 11.sp)
        }
        TextButton(onClick = { onOpenTab(CommanderTab.PLANNER) }) { Text("Open planner", fontSize = 11.sp) }
    }

    if (top != null) {
        CommanderCard(title = "Resources vs next step") {
            val cost = top.cost
            var shown = false
            listOf(
                "food" to "Food", "wood" to "Wood", "steel" to "Steel",
                "gasoline" to "Gasoline", "gems" to "Gems"
            ).forEach { (key, label) ->
                val need = when (key) {
                    "food" -> cost.food
                    "wood" -> cost.wood
                    "steel" -> cost.steel
                    "gasoline" -> cost.gasoline
                    else -> cost.gems
                }
                if (need > 0) {
                    shown = true
                    ResourceProgress(label, state.resources.valueFor(key), need)
                }
            }
            if (!shown) {
                Text("This step has no resource cost. It is time or saving advice.", fontSize = 11.sp)
            }
            Text(
                "Shortfalls use the resource values you last entered. They are not read from the game.",
                fontSize = 10.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }

    CommanderCard(title = "Timers") {
        TimerRow(
            "Shield",
            if (state.profile.shieldUntil > now) "ends in ${countdownText(state.profile.shieldUntil, now)}" else "not active"
        )
        TimerRow("Daily reset", "in ${countdownText(nextDailyReset(state.profile.dailyResetHour, now), now)}")
        val event = CommanderRules.nextEvent(state)
        if (event != null) {
            TimerRow(
                event.event.name,
                if (event.start > now) "starts in ${countdownText(event.start, now)}"
                else "ends in ${countdownText(event.end, now)}"
            )
        }
        state.queues.forEach { queue ->
            TimerRow(
                queue.type,
                if (queue.busyUntil > now) "${queue.used}/${queue.capacity} busy · ${countdownText(queue.busyUntil, now)} left"
                else "${queue.used}/${queue.capacity} used · idle"
            )
        }
        if (state.queues.isEmpty()) Text("No queues tracked yet.", fontSize = 11.sp)
    }

    CommanderCard(title = "Profile") {
        SettingRow("Commander", state.profile.commander)
        SettingRow("Headquarters", "Level ${state.profile.hqLevel}")
        SettingRow("Goal", goal.label)
        SettingRow("Pinned", pin.label)
        TextButton(onClick = { onOpenTab(CommanderTab.SETTINGS) }) { Text("Edit profile and weights", fontSize = 11.sp) }
    }
}

@Composable
private fun ResourceProgress(label: String, have: Long, need: Long) {
    val enough = have >= need
    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Row {
            Text(label, modifier = Modifier.weight(1f), fontSize = 11.sp)
            Text(
                "${formatNumber(have)} / ${formatNumber(need)}",
                fontSize = 11.sp,
                color = if (enough) CommanderGreen else CommanderRed
            )
        }
        LinearProgressIndicator(
            progress = { (have.toDouble() / need.coerceAtLeast(1L)).coerceIn(0.0, 1.0).toFloat() },
            modifier = Modifier.fillMaxWidth().height(4.dp),
            color = if (enough) CommanderGreen else CommanderRed,
            trackColor = MaterialTheme.colorScheme.surfaceVariant
        )
    }
}

@Composable
private fun TimerRow(label: String, value: String) {
    Row {
        Text(label, modifier = Modifier.weight(1f), fontSize = 12.sp)
        Text(value, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun SettingRow(label: String, value: String) {
    Row {
        Text(label, modifier = Modifier.weight(1f), fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, fontSize = 12.sp)
    }
}

private fun confidenceColor(confidence: CommanderConfidence): Color = when (confidence) {
    CommanderConfidence.HIGH -> CommanderGreen
    CommanderConfidence.MEDIUM -> CommanderGold
    CommanderConfidence.LOW -> CommanderRed
}

/* ------------------------------------------------------------ recommendations */

@Composable
fun CommanderRecommendationsScreen(
    state: CommanderState,
    onEditCost: (CommanderCandidate) -> Unit
) {
    val recommendations = remember(state) { CommanderRules.scoreCandidates(state) }
    var showAll by remember { mutableStateOf(false) }

    Text("Ranked actions", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
    Text(
        "Scored from your seven factors. Demo costs are clearly labelled estimates, not game data.",
        fontSize = 11.sp,
        color = MaterialTheme.colorScheme.onSurfaceVariant
    )

    if (recommendations.isEmpty()) {
        CommanderCard {
            Text("No candidates yet. Add a building, research project, hero or troop in Resources.")
        }
        return
    }

    val visible = if (showAll) recommendations else recommendations.take(10)
    visible.forEach { recommendation ->
        RecommendationCard(recommendation, onEditCost)
    }
    if (recommendations.size > 10) {
        TextButton(onClick = { showAll = !showAll }) {
            Text(if (showAll) "Show top 10" else "Show all ${recommendations.size} actions")
        }
    }
}

@Composable
private fun RecommendationCard(
    recommendation: CommanderRecommendation,
    onEditCost: (CommanderCandidate) -> Unit
) {
    var expanded by remember(recommendation.id) { mutableStateOf(false) }
    CommanderCard {
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            CommanderScore(recommendation.score, recommendation.confidence)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                Text(recommendation.title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    CommanderPill(recommendation.candidate.category)
                    CommanderPill(
                        recommendation.confidence.name.lowercase(Locale.US),
                        confidenceColor(recommendation.confidence)
                    )
                }
            }
        }
        Text(recommendation.candidate.benefit, fontSize = 12.sp)
        CommanderCostPills(recommendation.cost)
        CommanderPrerequisites(recommendation.candidate.prerequisites)
        CommanderSaveInstead(recommendation.saveInstead)
        Row {
            TextButton(onClick = { expanded = !expanded }) {
                Text(if (expanded) "Hide score factors" else "Why this score", fontSize = 11.sp)
            }
            TextButton(onClick = { onEditCost(recommendation.candidate) }) {
                Text("Edit cost", fontSize = 11.sp)
            }
        }
        if (expanded) CommanderFactorBars(recommendation.factors)
    }
}

/* ---------------------------------------------------------------- planner */

@Composable
fun CommanderPlannerScreen(
    state: CommanderState,
    onPin: (CommanderPinnedGoal) -> Unit,
    onMarkDone: (CommanderPlanStep) -> Unit
) {
    val plan = remember(state) { CommanderRules.buildPlan(state) }
    val pin = CommanderPinnedGoal.fromId(state.profile.pinnedGoal)
    val actionable = plan.count { !it.informational }
    val done = plan.count { it.status == CommanderStepStatus.DONE }

    Text("Upgrade planner", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
    Text(
        "Pick one pinned goal. The order comes from this app's assumptions, not from the game.",
        fontSize = 11.sp,
        color = MaterialTheme.colorScheme.onSurfaceVariant
    )

    Row(
        modifier = Modifier.horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        CommanderPinnedGoal.entries.forEach { option ->
            FilterChip(
                selected = option == pin,
                onClick = { onPin(option) },
                label = { Text(option.label, fontSize = 10.sp) }
            )
        }
    }

    CommanderCard {
        Text(pin.label, fontWeight = FontWeight.SemiBold)
        Text(pin.blurb, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text("$done of $actionable actionable steps marked done.", fontSize = 11.sp)
    }

    plan.forEach { step ->
        PlanStepCard(step, onMarkDone)
    }

    CommanderCard(title = "Planner assumptions") {
        CommanderRules.PLANNER_ASSUMPTIONS.forEach { assumption ->
            Text("• $assumption", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun PlanStepCard(step: CommanderPlanStep, onMarkDone: (CommanderPlanStep) -> Unit) {
    val color = when (step.status) {
        CommanderStepStatus.NEXT -> CommanderGold
        CommanderStepStatus.DONE -> CommanderGreen
        CommanderStepStatus.INFO -> CommanderBlue
        CommanderStepStatus.LOCKED -> MaterialTheme.colorScheme.onSurfaceVariant
    }
    val label = when (step.status) {
        CommanderStepStatus.NEXT -> "NEXT"
        CommanderStepStatus.DONE -> "DONE"
        CommanderStepStatus.INFO -> "HOLD"
        CommanderStepStatus.LOCKED -> "LOCKED"
    }
    CommanderCard {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            CommanderPill(label, color)
            Text(step.category, fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Text(step.title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
        if (step.note.isNotBlank()) {
            Text(step.note, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        CommanderCostPills(step.cost)
        CommanderPrerequisites(step.prerequisites)
        if (!step.informational && step.status != CommanderStepStatus.DONE) {
            TextButton(onClick = { onMarkDone(step) }) { Text("Mark done", fontSize = 11.sp) }
        }
    }
}

/* ------------------------------------------------------------------ heroes */

@Composable
fun CommanderHeroesScreen(
    state: CommanderState,
    onAddHero: () -> Unit,
    onEditHero: (CommanderHero) -> Unit,
    onDeleteHero: (CommanderHero) -> Unit
) {
    val advice = remember(state) { CommanderRules.heroAdvice(state) }
    var compareIds by remember { mutableStateOf(setOf<String>()) }
    var deleteTarget by remember { mutableStateOf<CommanderHero?>(null) }

    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(
            "Hero advisor",
            modifier = Modifier.weight(1f),
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold
        )
        TextButton(onClick = onAddHero) { Text("+ Add hero", fontSize = 11.sp) }
    }
    Text(
        "Ratings are your 1–10 inputs. Stars, fragments and skills are recorded exactly as you enter them.",
        fontSize = 11.sp,
        color = MaterialTheme.colorScheme.onSurfaceVariant
    )

    val top = advice.top
    if (top != null) {
        val topScore = advice.ranked.firstOrNull { it.hero.id == top.id }?.score ?: 0
        CommanderCard(title = "Recommended investment") {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(top.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                    Text(
                        "Lv ${top.level} · ${top.rarity} · ${top.troopType} · ${top.role}",
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                CommanderPill("$topScore/100", CommanderGreen)
            }
            Surface(
                color = CommanderGold.copy(alpha = 0.1f),
                shape = RoundedCornerShape(10.dp),
                border = BorderStroke(1.dp, CommanderGold.copy(alpha = 0.3f))
            ) {
                Text(
                    advice.warning,
                    modifier = Modifier.padding(10.dp),
                    fontSize = 11.sp,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }
            advice.fragmentTip?.let { Text("• $it", fontSize = 11.sp) }
            advice.experienceTip?.let { Text("• $it", fontSize = 11.sp) }
            advice.medalTip?.let { Text("• $it", fontSize = 11.sp) }
        }
    } else {
        CommanderCard {
            Text("No heroes yet. Add one to get investment advice and a comparison table.")
        }
    }

    CommanderCard(title = "Roster") {
        if (state.heroes.isEmpty()) {
            Text("Your roster is empty.", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        state.heroes.forEachIndexed { index, hero ->
            val score = advice.ranked.firstOrNull { it.hero.id == hero.id }?.score ?: 0
            HeroRow(
                hero = hero,
                score = score,
                checked = hero.id in compareIds,
                onToggle = {
                    compareIds = if (hero.id in compareIds) compareIds - hero.id else {
                        if (compareIds.size >= 3) compareIds else compareIds + hero.id
                    }
                },
                onEdit = { onEditHero(hero) },
                onDelete = { deleteTarget = hero }
            )
            if (index != state.heroes.lastIndex) HorizontalDivider(color = MaterialTheme.colorScheme.surfaceVariant)
        }
    }

    val compared = state.heroes.filter { it.id in compareIds }.take(3)
    if (compared.isNotEmpty()) {
        ComparisonCard(compared)
    }

    val target = deleteTarget
    if (target != null) {
        AlertDialog(
            onDismissRequest = { deleteTarget = null },
            title = { Text("Delete ${target.name}?") },
            text = { Text("This removes the hero from the local roster. Export a backup first if you may want it back.") },
            confirmButton = {
                TextButton(
                    onClick = {
                        onDeleteHero(target)
                        compareIds = compareIds - target.id
                        deleteTarget = null
                    },
                    colors = ButtonDefaults.textButtonColors(contentColor = CommanderRed)
                ) { Text("Delete") }
            },
            dismissButton = { TextButton(onClick = { deleteTarget = null }) { Text("Cancel") } }
        )
    }
}

@Composable
private fun HeroRow(
    hero: CommanderHero,
    score: Int,
    checked: Boolean,
    onToggle: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit
) {
    Column(Modifier.fillMaxWidth().padding(vertical = 5.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(hero.name, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                Text(
                    "Lv ${hero.level} · ${hero.rarity} · ${hero.troopType} · ${hero.role} · skills ${hero.skills.joinToString("/")}",
                    fontSize = 10.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    "PvE ${hero.pve} · PvP ${hero.pvp} · Utility ${hero.utility} · ${hero.fragments} fragments · ${hero.stars}★",
                    fontSize = 10.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            CommanderPill("$score", CommanderGreen)
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Checkbox(checked = checked, onCheckedChange = { onToggle() })
            Text("Compare", fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.weight(1f))
            TextButton(onClick = onEdit) { Text("Edit", fontSize = 10.sp) }
            TextButton(onClick = onDelete) {
                Text("Delete", fontSize = 10.sp, color = CommanderRed)
            }
        }
    }
}

@Composable
private fun ComparisonCard(heroes: List<CommanderHero>) {
    CommanderCard(title = "Compare (${heroes.size}/3)") {
        Row {
            Text("", modifier = Modifier.weight(1.1f))
            heroes.forEach { hero ->
                Text(
                    hero.name.take(12),
                    modifier = Modifier.weight(1f),
                    fontSize = 10.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        val rows = listOf<Pair<String, (CommanderHero) -> String>>(
            "Level" to { "Lv ${it.level}" },
            "Rarity" to { it.rarity },
            "Troop" to { it.troopType },
            "Role" to { it.role },
            "PvE" to { it.pve.toString() },
            "PvP" to { it.pvp.toString() },
            "Utility" to { it.utility.toString() },
            "Skills" to { it.skills.joinToString("/") },
            "Fragments" to { it.fragments.toString() },
            "Stars" to { "${it.stars}★" }
        )
        rows.forEach { (label, value) ->
            Row {
                Text(label, modifier = Modifier.weight(1.1f), fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                heroes.forEach { hero ->
                    Text(value(hero), modifier = Modifier.weight(1f), fontSize = 10.sp)
                }
            }
        }
    }
}

@Composable
fun CommanderHeroDialog(
    hero: CommanderHero?,
    onDismiss: () -> Unit,
    onSave: (CommanderHero) -> Unit
) {
    val context = LocalContext.current
    CommanderEditDialog(
        title = if (hero == null) "Add hero" else "Edit ${hero.name}",
        fields = listOf(
            EditField("name", "Name", hero?.name.orEmpty()),
            EditField("level", "Level", (hero?.level ?: 50).toString(), numeric = true),
            EditField("rarity", "Rarity", hero?.rarity ?: "Epic", options = CommanderLists.RARITIES),
            EditField("troopType", "Troop type", hero?.troopType ?: "Infantry", options = CommanderLists.TROOP_TYPES),
            EditField("role", "Role", hero?.role ?: "Damage", options = CommanderLists.ROLES),
            EditField("skills", "Skills (five values, e.g. 4/4/5/4/3)", hero?.skills?.joinToString("/") ?: "1/1/1/1/1"),
            EditField("fragments", "Fragments", (hero?.fragments ?: 0).toString(), numeric = true),
            EditField("stars", "Stars", (hero?.stars ?: 3).toString(), numeric = true),
            EditField("pve", "PvE rating (1-10)", (hero?.pve ?: 5).toString(), numeric = true),
            EditField("pvp", "PvP rating (1-10)", (hero?.pvp ?: 5).toString(), numeric = true),
            EditField("utility", "Utility rating (1-10)", (hero?.utility ?: 5).toString(), numeric = true)
        ),
        onDismiss = onDismiss,
        onSave = { values ->
            val name = values["name"].orEmpty().trim()
            if (name.isBlank()) {
                Toast.makeText(context, "Give the hero a name.", Toast.LENGTH_SHORT).show()
                return@CommanderEditDialog
            }
            val skills = values["skills"].orEmpty()
                .split("/", ",", " ")
                .mapNotNull { it.trim().toIntOrNull() }
                .map { it.coerceIn(1, 10) }
                .let { parsed ->
                    (parsed + List(5) { 1 }).take(5)
                }
            onSave(
                CommanderHero(
                    id = hero?.id ?: commanderId("h"),
                    name = name,
                    level = (values["level"].orEmpty().toIntOrNull() ?: 50).coerceIn(1, 100),
                    rarity = values["rarity"] ?: "Epic",
                    troopType = values["troopType"] ?: "Infantry",
                    role = values["role"] ?: "Damage",
                    skills = skills,
                    fragments = (values["fragments"].orEmpty().toIntOrNull() ?: 0).coerceAtLeast(0),
                    stars = (values["stars"].orEmpty().toIntOrNull() ?: 3).coerceIn(0, 10),
                    pve = (values["pve"].orEmpty().toIntOrNull() ?: 5).coerceIn(1, 10),
                    pvp = (values["pvp"].orEmpty().toIntOrNull() ?: 5).coerceIn(1, 10),
                    utility = (values["utility"].orEmpty().toIntOrNull() ?: 5).coerceIn(1, 10)
                )
            )
        }
    )
}

/* --------------------------------------------------------------- resources */

private sealed interface ResourceEdit {
    data class Building(val item: CommanderBuilding?) : ResourceEdit
    data class Research(val item: CommanderResearch?) : ResourceEdit
    data class Troop(val item: CommanderTroop?) : ResourceEdit
    data class Queue(val item: CommanderQueue?) : ResourceEdit
    data class Resource(val key: String) : ResourceEdit
    data class Speedup(val key: String) : ResourceEdit
    data object Shield : ResourceEdit
}

@Composable
fun CommanderResourcesScreen(
    state: CommanderState,
    now: Long,
    onChange: (CommanderState) -> Unit
) {
    var edit by remember { mutableStateOf<ResourceEdit?>(null) }
    var deleteTarget by remember { mutableStateOf<ResourceEdit?>(null) }
    val resources = state.resources

    Text("Your resources", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
    Text(
        "Everything here is entered by you and stored on this device. Tap a tile to edit it.",
        fontSize = 11.sp,
        color = MaterialTheme.colorScheme.onSurfaceVariant
    )

    val keys = CommanderResourceLabels.keys.toList()
    keys.chunked(2).forEach { pair ->
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            pair.forEach { key ->
                ResourceTile(
                    label = CommanderResourceLabels[key].orEmpty(),
                    value = formatNumber(resources.valueFor(key)),
                    modifier = Modifier.weight(1f)
                ) { edit = ResourceEdit.Resource(key) }
            }
            if (pair.size == 1) Spacer(Modifier.weight(1f))
        }
    }

    CommanderCard(title = "Speedups (minutes)") {
        val speedups = listOf(
            "construction" to "Construction",
            "research" to "Research",
            "training" to "Training",
            "healing" to "Healing"
        )
        speedups.forEach { (key, label) ->
            val value = when (key) {
                "construction" -> resources.speedupConstruction
                "research" -> resources.speedupResearch
                "training" -> resources.speedupTraining
                else -> resources.speedupHealing
            }
            ResourceRow(
                title = label,
                subtitle = formatNumber(value),
                onEdit = { edit = ResourceEdit.Speedup(key) }
            )
        }
    }

    CommanderCard(title = "Shield") {
                    ResourceRow(
                title = "Shield",
                subtitle = if (state.profile.shieldUntil > now) "ends in ${countdownText(state.profile.shieldUntil, now)}" else "not active",
                onEdit = { edit = ResourceEdit.Shield }
            )
    }

    CommanderCard(
        title = "Buildings",
        action = { TextButton(onClick = { edit = ResourceEdit.Building(null) }) { Text("+ Add", fontSize = 10.sp) } }
    ) {
        if (state.buildings.isEmpty()) Text("No buildings recorded.", fontSize = 11.sp)
        state.buildings.forEach { building ->
            ResourceRow(
                title = "${building.name}  ·  Lv ${building.level}",
                subtitle = "",
                onEdit = { edit = ResourceEdit.Building(building) },
                onDelete = { deleteTarget = ResourceEdit.Building(building) }
            )
        }
    }

    CommanderCard(
        title = "Research",
        action = { TextButton(onClick = { edit = ResourceEdit.Research(null) }) { Text("+ Add", fontSize = 10.sp) } }
    ) {
        if (state.research.isEmpty()) Text("No research recorded.", fontSize = 11.sp)
        state.research.forEach { research ->
            ResourceRow(
                title = "${research.name}  ·  Lv ${research.level}",
                subtitle = "",
                onEdit = { edit = ResourceEdit.Research(research) },
                onDelete = { deleteTarget = ResourceEdit.Research(research) }
            )
        }
    }

    CommanderCard(
        title = "Troops",
        action = { TextButton(onClick = { edit = ResourceEdit.Troop(null) }) { Text("+ Add", fontSize = 10.sp) } }
    ) {
        if (state.troops.isEmpty()) Text("No troops recorded.", fontSize = 11.sp)
        state.troops.forEach { troop ->
            ResourceRow(
                title = "Tier ${troop.tier} ${troop.type}",
                subtitle = formatNumber(troop.count.toLong()),
                onEdit = { edit = ResourceEdit.Troop(troop) },
                onDelete = { deleteTarget = ResourceEdit.Troop(troop) }
            )
        }
    }

    CommanderCard(
        title = "Queues",
        action = { TextButton(onClick = { edit = ResourceEdit.Queue(null) }) { Text("+ Add", fontSize = 10.sp) } }
    ) {
        if (state.queues.isEmpty()) Text("No queues tracked.", fontSize = 11.sp)
        state.queues.forEach { queue ->
            val detail = buildString {
                append("${queue.used}/${queue.capacity}")
                if (queue.busyUntil > now) append(" · ${countdownText(queue.busyUntil, now)} left")
                if (queue.note.isNotBlank()) append(" · ${queue.note}")
            }
            ResourceRow(
                title = queue.type,
                subtitle = detail,
                onEdit = { edit = ResourceEdit.Queue(queue) },
                onDelete = { deleteTarget = ResourceEdit.Queue(queue) }
            )
        }
    }

    when (val current = edit) {
        is ResourceEdit.Resource -> {
            val label = CommanderResourceLabels[current.key].orEmpty()
            CommanderEditDialog(
                title = "Set $label",
                fields = listOf(
                    EditField("value", "$label (full number)", resources.valueFor(current.key).toString(), numeric = true)
                ),
                onDismiss = { edit = null },
                onSave = { values ->
                    val value = (values["value"].orEmpty().toLongOrNull() ?: 0L).coerceAtLeast(0L)
                    onChange(state.copy(resources = resources.withResource(current.key, value)))
                    edit = null
                }
            )
        }
        is ResourceEdit.Speedup -> {
            val currentValue = when (current.key) {
                "construction" -> resources.speedupConstruction
                "research" -> resources.speedupResearch
                "training" -> resources.speedupTraining
                else -> resources.speedupHealing
            }
            CommanderEditDialog(
                title = "Set ${current.key} speedups",
                fields = listOf(EditField("value", "Minutes", currentValue.toString(), numeric = true)),
                onDismiss = { edit = null },
                onSave = { values ->
                    val value = (values["value"].orEmpty().toLongOrNull() ?: 0L).coerceAtLeast(0L)
                    onChange(state.copy(resources = resources.withSpeedup(current.key, value)))
                    edit = null
                }
            )
        }
        ResourceEdit.Shield -> {
            val hours = if (state.profile.shieldUntil > now) ((state.profile.shieldUntil - now + 3_599_999L) / 3_600_000L) else 0L
            CommanderEditDialog(
                title = "Shield",
                fields = listOf(EditField("hours", "Hours from now (0 = no shield)", hours.toString(), numeric = true)),
                onDismiss = { edit = null },
                onSave = { values ->
                    val value = (values["hours"].orEmpty().toLongOrNull() ?: 0L).coerceAtLeast(0L)
                    onChange(
                        state.copy(
                            profile = state.profile.copy(
                                shieldUntil = if (value > 0) now + value * 3_600_000L else 0L
                            )
                        )
                    )
                    edit = null
                }
            )
        }
        is ResourceEdit.Building -> CommanderEditDialog(
            title = if (current.item == null) "Add building" else "Edit building",
            fields = listOf(
                EditField("name", "Name", current.item?.name ?: "Barracks", options = CommanderLists.BUILDINGS),
                EditField("level", "Level", (current.item?.level ?: 1).toString(), numeric = true)
            ),
            onDismiss = { edit = null },
            onSave = { values ->
                val name = values["name"].orEmpty().ifBlank { "Barracks" }
                val level = (values["level"].orEmpty().toIntOrNull() ?: 1).coerceIn(1, 40)
                val buildings = if (current.item == null) {
                    state.buildings + CommanderBuilding(commanderId("b"), name, level)
                } else {
                    state.buildings.map {
                        if (it.id == current.item.id) it.copy(name = name, level = level) else it
                    }
                }
                onChange(state.copy(buildings = buildings))
                edit = null
            }
        )
        is ResourceEdit.Research -> CommanderEditDialog(
            title = if (current.item == null) "Add research" else "Edit research",
            fields = listOf(
                EditField("name", "Name", current.item?.name ?: "Combat", options = CommanderLists.RESEARCH),
                EditField("level", "Level", (current.item?.level ?: 1).toString(), numeric = true)
            ),
            onDismiss = { edit = null },
            onSave = { values ->
                val name = values["name"].orEmpty().ifBlank { "Combat" }
                val level = (values["level"].orEmpty().toIntOrNull() ?: 1).coerceIn(1, 40)
                val research = if (current.item == null) {
                    state.research + CommanderResearch(commanderId("r"), name, level)
                } else {
                    state.research.map {
                        if (it.id == current.item.id) it.copy(name = name, level = level) else it
                    }
                }
                onChange(state.copy(research = research))
                edit = null
            }
        )
        is ResourceEdit.Troop -> CommanderEditDialog(
            title = if (current.item == null) "Add troops" else "Edit troops",
            fields = listOf(
                EditField("type", "Type", current.item?.type ?: "Infantry", options = CommanderLists.TROOP_TYPES),
                EditField("tier", "Tier (1-10)", (current.item?.tier ?: 10).toString(), numeric = true),
                EditField("count", "Count", (current.item?.count ?: 0).toString(), numeric = true)
            ),
            onDismiss = { edit = null },
            onSave = { values ->
                val type = values["type"].orEmpty().ifBlank { "Infantry" }
                val tier = (values["tier"].orEmpty().toIntOrNull() ?: 1).coerceIn(1, 10)
                val count = (values["count"].orEmpty().toIntOrNull() ?: 0).coerceAtLeast(0)
                val troops = if (current.item == null) {
                    state.troops + CommanderTroop(commanderId("t"), type, tier, count)
                } else {
                    state.troops.map {
                        if (it.id == current.item.id) it.copy(type = type, tier = tier, count = count) else it
                    }
                }
                onChange(state.copy(troops = troops))
                edit = null
            }
        )
        is ResourceEdit.Queue -> {
            val minutes = if ((current.item?.busyUntil ?: 0L) > now) {
                ((current.item!!.busyUntil - now + 59_999L) / 60_000L).toString()
            } else "0"
            CommanderEditDialog(
                title = if (current.item == null) "Add queue" else "Edit queue",
                fields = listOf(
                    EditField("type", "Type", current.item?.type ?: "Construction", options = CommanderLists.QUEUE_TYPES),
                    EditField("used", "Slots used", (current.item?.used ?: 0).toString(), numeric = true),
                    EditField("capacity", "Queue capacity", (current.item?.capacity ?: 1).toString(), numeric = true),
                    EditField("minutes", "Busy for (minutes, 0 = idle)", minutes, numeric = true),
                    EditField("note", "Note", current.item?.note.orEmpty())
                ),
                onDismiss = { edit = null },
                onSave = { values ->
                    val type = values["type"].orEmpty().ifBlank { "Construction" }
                    val capacity = (values["capacity"].orEmpty().toIntOrNull() ?: 1).coerceAtLeast(1)
                    val used = (values["used"].orEmpty().toIntOrNull() ?: 0).coerceIn(0, capacity)
                    val busyMinutes = (values["minutes"].orEmpty().toIntOrNull() ?: 0).coerceAtLeast(0)
                    val queue = CommanderQueue(
                        id = current.item?.id ?: commanderId("q"),
                        type = type,
                        used = used,
                        capacity = capacity,
                        busyUntil = if (busyMinutes > 0) now + busyMinutes * 60_000L else 0L,
                        note = values["note"].orEmpty().trim()
                    )
                    val queues = if (current.item == null) {
                        state.queues + queue
                    } else {
                        state.queues.map { if (it.id == queue.id) queue else it }
                    }
                    onChange(state.copy(queues = queues))
                    edit = null
                }
            )
        }
        null -> Unit
    }

    val target = deleteTarget
    if (target != null) {
        val label = when (target) {
            is ResourceEdit.Building -> target.item?.name ?: "building"
            is ResourceEdit.Research -> target.item?.name ?: "research"
            is ResourceEdit.Troop -> target.item?.let { "Tier ${it.tier} ${it.type}" } ?: "troops"
            is ResourceEdit.Queue -> target.item?.type ?: "queue"
            else -> "entry"
        }
        AlertDialog(
            onDismissRequest = { deleteTarget = null },
            title = { Text("Delete $label?") },
            text = { Text("This removes the entry from this app only. Export a backup if you may want it back.") },
            confirmButton = {
                TextButton(
                    onClick = {
                        val updated = when (target) {
                            is ResourceEdit.Building -> state.copy(
                                buildings = state.buildings.filterNot { it.id == target.item?.id }
                            )
                            is ResourceEdit.Research -> state.copy(
                                research = state.research.filterNot { it.id == target.item?.id }
                            )
                            is ResourceEdit.Troop -> state.copy(
                                troops = state.troops.filterNot { it.id == target.item?.id }
                            )
                            is ResourceEdit.Queue -> state.copy(
                                queues = state.queues.filterNot { it.id == target.item?.id }
                            )
                            else -> state
                        }
                        onChange(updated)
                        deleteTarget = null
                    },
                    colors = ButtonDefaults.textButtonColors(contentColor = CommanderRed)
                ) { Text("Delete") }
            },
            dismissButton = { TextButton(onClick = { deleteTarget = null }) { Text("Cancel") } }
        )
    }
}

@Composable
private fun ResourceTile(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Card(
        modifier = modifier.clickable { onClick() },
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
    ) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(label, fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(value, fontSize = 18.sp, fontWeight = FontWeight.Bold)
            Text("tap to edit", fontSize = 9.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun ResourceRow(
    title: String,
    subtitle: String,
    onEdit: () -> Unit,
    onDelete: (() -> Unit)? = null
) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, fontSize = 12.sp, fontWeight = FontWeight.Medium)
            if (subtitle.isNotBlank()) {
                Text(subtitle, fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        TextButton(onClick = onEdit) { Text("Edit", fontSize = 10.sp) }
        if (onDelete != null) {
            TextButton(onClick = onDelete) { Text("✕", fontSize = 10.sp, color = CommanderRed) }
        }
    }
}

/* ------------------------------------------------------------------ events */

@Composable
fun CommanderEventsScreen(
    state: CommanderState,
    now: Long,
    onChange: (CommanderState) -> Unit
) {
    var editing by remember { mutableStateOf<CommanderEvent?>(null) }
    var creating by remember { mutableStateOf(false) }
    var deleteTarget by remember { mutableStateOf<CommanderEvent?>(null) }

    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(
            "Event planner",
            modifier = Modifier.weight(1f),
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold
        )
        Button(onClick = { creating = true }) { Text("+ Add", fontSize = 11.sp) }
    }
    Text(
        "Events are entirely manual. The app only uses the tags and rules you enter; it does not claim real event rules.",
        fontSize = 11.sp,
        color = MaterialTheme.colorScheme.onSurfaceVariant
    )

    if (state.events.isEmpty()) {
        CommanderCard {
            Text("No events yet. Add the event you are preparing for and tick what it scores.")
        }
    }

    state.events.sortedBy { CommanderDates.parse(it.start) ?: Long.MAX_VALUE }.forEach { event ->
        val advice = CommanderRules.eventAdvice(state, event)
        EventCard(event, advice, onEdit = { editing = event }, onDelete = { deleteTarget = event })
    }

    if (creating || editing != null) {
        val existing = editing
        EventEditDialog(
            event = existing,
            now = now,
            onDismiss = {
                creating = false
                editing = null
            },
            onSave = { event ->
                val events = if (existing == null) {
                    state.events + event
                } else {
                    state.events.map { if (it.id == event.id) event else it }
                }
                onChange(state.copy(events = events))
                creating = false
                editing = null
            }
        )
    }

    val target = deleteTarget
    if (target != null) {
        AlertDialog(
            onDismissRequest = { deleteTarget = null },
            title = { Text("Delete ${target.name}?") },
            text = { Text("This only removes the event from this device.") },
            confirmButton = {
                TextButton(
                    onClick = {
                        onChange(state.copy(events = state.events.filter { it.id != target.id }))
                        deleteTarget = null
                    },
                    colors = ButtonDefaults.textButtonColors(contentColor = CommanderRed)
                ) { Text("Delete") }
            },
            dismissButton = { TextButton(onClick = { deleteTarget = null }) { Text("Cancel") } }
        )
    }
}

@Composable
private fun EventCard(
    event: CommanderEvent,
    advice: CommanderEventAdvice,
    onEdit: () -> Unit,
    onDelete: () -> Unit
) {
    val start = CommanderDates.parse(event.start)
    val end = CommanderDates.parse(event.end)
    val status = when {
        advice.active -> "ACTIVE" to CommanderGreen
        advice.upcoming -> "UPCOMING" to CommanderGold
        else -> "ENDED" to MaterialTheme.colorScheme.onSurfaceVariant
    }
    CommanderCard(title = event.name, action = { CommanderPill(status.first, status.second) }) {
        Text(
            if (start != null && end != null) {
                "${CommanderDates.formatDisplay(start)} → ${CommanderDates.formatDisplay(end)}"
            } else {
                "Dates not set"
            },
            fontSize = 10.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Row(
            modifier = Modifier.horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            event.tags.forEach { tag ->
                CommanderPill(CommanderLists.EVENT_TAGS[tag] ?: tag, CommanderBlue)
            }
            if (event.tags.isEmpty()) CommanderPill("No scoring tags", CommanderRed)
        }
        if (event.rules.isNotBlank()) {
            Text(event.rules, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Text("Spend", fontSize = 10.sp, fontWeight = FontWeight.SemiBold, color = CommanderGold)
        advice.spend.forEach { Text("• $it", fontSize = 11.sp) }
        Text("Save", fontSize = 10.sp, fontWeight = FontWeight.SemiBold, color = CommanderGreen)
        advice.save.forEach { Text("• $it", fontSize = 11.sp) }
        Row {
            TextButton(onClick = onEdit) { Text("Edit", fontSize = 11.sp) }
            TextButton(
                onClick = onDelete,
                colors = ButtonDefaults.textButtonColors(contentColor = CommanderRed)
            ) { Text("Delete", fontSize = 11.sp) }
        }
    }
}

@Composable
private fun EventEditDialog(
    event: CommanderEvent?,
    now: Long,
    onDismiss: () -> Unit,
    onSave: (CommanderEvent) -> Unit
) {
    val context = LocalContext.current
    var name by remember { mutableStateOf(event?.name.orEmpty()) }
    var start by remember {
        mutableStateOf(event?.start ?: CommanderDates.format(now))
    }
    var end by remember {
        mutableStateOf(event?.end ?: CommanderDates.format(now + 24 * 3_600_000L))
    }
    var rules by remember { mutableStateOf(event?.rules.orEmpty()) }
    val tags = remember {
        mutableStateListOf<String>().apply { addAll(event?.tags ?: emptyList()) }
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (event == null) "Add event" else "Edit event") },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Event name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = start,
                    onValueChange = { start = it },
                    label = { Text("Start (YYYY-MM-DDTHH:mm)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = end,
                    onValueChange = { end = it },
                    label = { Text("End (YYYY-MM-DDTHH:mm)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Text("What does it score?", fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    CommanderLists.EVENT_TAGS.forEach { (id, label) ->
                        FilterChip(
                            selected = id in tags,
                            onClick = { if (id in tags) tags.remove(id) else tags.add(id) },
                            label = { Text(label, fontSize = 10.sp) }
                        )
                    }
                }
                OutlinedTextField(
                    value = rules,
                    onValueChange = { rules = it },
                    label = { Text("Your notes / scoring rules") },
                    minLines = 2,
                    maxLines = 4,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            TextButton(onClick = {
                val startMs = CommanderDates.parse(start)
                val endMs = CommanderDates.parse(end)
                when {
                    name.isBlank() -> Toast.makeText(context, "Give the event a name.", Toast.LENGTH_SHORT).show()
                    startMs == null || endMs == null ->
                        Toast.makeText(context, "Use the format YYYY-MM-DDTHH:mm.", Toast.LENGTH_SHORT).show()
                    endMs <= startMs ->
                        Toast.makeText(context, "The end must be after the start.", Toast.LENGTH_SHORT).show()
                    else -> onSave(
                        CommanderEvent(
                            id = event?.id ?: commanderId("e"),
                            name = name.trim(),
                            start = start,
                            end = end,
                            tags = tags.toList(),
                            rules = rules.trim()
                        )
                    )
                }
            }) { Text("Save") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

/* ---------------------------------------------------------------- settings */

@Composable
fun CommanderSettingsScreen(
    state: CommanderState,
    now: Long,
    storage: CommanderStorage,
    onChange: (CommanderState) -> Unit,
    onReset: () -> Unit,
    onClear: () -> Unit
) {
    val context = LocalContext.current
    var showProfile by remember { mutableStateOf(false) }
    var showReset by remember { mutableStateOf(false) }
    var showClear by remember { mutableStateOf(false) }
    var ocrBusy by remember { mutableStateOf(false) }
    var ocrText by remember { mutableStateOf<String?>(null) }
    var ocrParsed by remember { mutableStateOf<Map<String, Long>>(emptyMap()) }

    val exportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        if (uri != null) {
            val result = runCatching {
                // A null stream used to report "Backup exported" while nothing was written.
                val output = context.contentResolver.openOutputStream(uri)
                    ?: error("The backup file could not be opened")
                output.use { it.write(storage.exportJson(state).toByteArray()) }
            }
            Toast.makeText(
                context,
                if (result.isSuccess) "Backup exported" else "Export failed",
                Toast.LENGTH_SHORT
            ).show()
        }
    }
    val importLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            val imported = runCatching {
                context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
            }.getOrNull()?.let { storage.importJson(it) }
            if (imported != null) {
                onChange(imported)
                Toast.makeText(context, "Backup imported", Toast.LENGTH_SHORT).show()
            } else {
                Toast.makeText(context, "That file is not a valid backup", Toast.LENGTH_SHORT).show()
            }
        }
    }
    val screenshotLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.GetContent()
    ) { uri ->
        if (uri != null) {
            ocrBusy = true
            val bitmap = runCatching {
                context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                    ?.let { android.graphics.BitmapFactory.decodeByteArray(it, 0, it.size) }
            }.getOrNull()
            if (bitmap == null) {
                ocrBusy = false
                Toast.makeText(context, "Could not read that image", Toast.LENGTH_SHORT).show()
            } else {
                val recognizer = TextRecognition.getClient(
                    com.google.mlkit.vision.text.latin.TextRecognizerOptions.DEFAULT_OPTIONS
                )
                recognizer.process(InputImage.fromBitmap(bitmap, 0))
                    .addOnSuccessListener { result ->
                        ocrBusy = false
                        ocrParsed = CommanderOcr.parseResources(result.text)
                        ocrText = result.text
                    }
                    .addOnFailureListener { error ->
                        ocrBusy = false
                        Toast.makeText(
                            context,
                            "Text recognition failed: ${error.message}",
                            Toast.LENGTH_SHORT
                        ).show()
                    }
            }
        }
    }

    Text("Settings", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)

    CommanderCard(
        title = "Profile",
        action = { TextButton(onClick = { showProfile = true }) { Text("Edit", fontSize = 11.sp) } }
    ) {
        SettingRow("Commander", state.profile.commander)
        SettingRow("Headquarters", "Level ${state.profile.hqLevel}")
        SettingRow("Goal", CommanderGoal.fromId(state.profile.goal).label)
        SettingRow("Pinned goal", CommanderPinnedGoal.fromId(state.profile.pinnedGoal).label)
        SettingRow(
            "Shield",
            if (state.profile.shieldUntil > now) "ends in ${countdownText(state.profile.shieldUntil, now)}" else "not active"
        )
        SettingRow("Daily reset hour", "${state.profile.dailyResetHour}:00")
    }

    CommanderCard(title = "Development goal") {
        CommanderGoal.entries.forEach { goal ->
            Row(
                modifier = Modifier.fillMaxWidth().clickable {
                    onChange(state.copy(profile = state.profile.copy(goal = goal.id)))
                },
                verticalAlignment = Alignment.CenterVertically
            ) {
                RadioButton(
                    selected = state.profile.goal == goal.id,
                    onClick = { onChange(state.copy(profile = state.profile.copy(goal = goal.id))) }
                )
                Column {
                    Text(goal.label, fontSize = 12.sp)
                    Text(goal.blurb, fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }

    CommanderCard(title = "Pinned long-term goal") {
        CommanderPinnedGoal.entries.forEach { pin ->
            Row(
                modifier = Modifier.fillMaxWidth().clickable {
                    onChange(state.copy(profile = state.profile.copy(pinnedGoal = pin.id)))
                },
                verticalAlignment = Alignment.CenterVertically
            ) {
                RadioButton(
                    selected = state.profile.pinnedGoal == pin.id,
                    onClick = { onChange(state.copy(profile = state.profile.copy(pinnedGoal = pin.id))) }
                )
                Text(pin.label, fontSize = 12.sp)
            }
        }
    }

    val defaults = CommanderRules.DEFAULT_WEIGHTS[state.profile.goal]
        ?: CommanderRules.DEFAULT_WEIGHTS.getValue("balanced")
    var draft by remember(state.profile.goal, state.weights) {
        mutableStateOf(state.weights ?: defaults)
    }
    CommanderCard(title = "Scoring weights") {
        Text(
            "1.0 is the default emphasis. These weights drive the dashboard and ranked list.",
            fontSize = 11.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        CommanderRules.FACTOR_LABELS.forEach { (key, label) ->
            Column {
                Row {
                    Text(label, modifier = Modifier.weight(1f), fontSize = 11.sp)
                    Text(String.format(Locale.US, "%.2f", draft[key] ?: 1.0), fontSize = 11.sp)
                }
                Slider(
                    value = (draft[key] ?: 1.0).toFloat().coerceIn(0.2f, 1.8f),
                    onValueChange = { draft = draft + (key to it.toDouble()) },
                    valueRange = 0.2f..1.8f
                )
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = { onChange(state.copy(weights = draft)) }) { Text("Save weights", fontSize = 11.sp) }
            TextButton(onClick = {
                draft = defaults
                onChange(state.copy(weights = null))
            }) { Text("Use defaults", fontSize = 11.sp) }
        }
    }

    CommanderCard(title = "Import from a screenshot") {
        Text(
            "On-device text recognition reads resource labels and numbers, then shows them for confirmation. Nothing is uploaded and nothing changes until you tap Apply.",
            fontSize = 11.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        OutlinedButton(
            onClick = { screenshotLauncher.launch("image/*") },
            enabled = !ocrBusy
        ) {
            Text(if (ocrBusy) "Reading screenshot…" else "Choose screenshot", fontSize = 11.sp)
        }
        if (ocrBusy) {
            LinearProgressIndicator(modifier = Modifier.fillMaxWidth().padding(top = 4.dp))
        }
    }

    CommanderCard(title = "Your data") {
        Text(
            "Stored only inside this app on this device. Export a JSON backup before clearing data or reinstalling.",
            fontSize = 11.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(
                onClick = { exportLauncher.launch("doomsday-commander-backup.json") }
            ) { Text("Export", fontSize = 11.sp) }
            OutlinedButton(
                onClick = { importLauncher.launch(arrayOf("*/*")) }
            ) { Text("Import", fontSize = 11.sp) }
        }
        TextButton(onClick = { showReset = true }) { Text("Reset to demo data", fontSize = 11.sp) }
        TextButton(
            onClick = { showClear = true },
            colors = ButtonDefaults.textButtonColors(contentColor = CommanderRed)
        ) { Text("Clear all data", fontSize = 11.sp) }
        if (state.lastSaved > 0) {
            SettingRow("Last saved", CommanderDates.formatDisplay(state.lastSaved))
        }
    }

    CommanderCard(title = "About") {
        Text(
            "This is an unofficial planning tool. It does not control the game or guarantee optimal results.",
            fontSize = 11.sp
        )
        Text(
            "No accounts, no uploads, no game automation. The planner is a decision aid built from the values and assumptions you enter.",
            fontSize = 11.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }

    if (showProfile) {
        val shieldHours = if (state.profile.shieldUntil > now) {
            ((state.profile.shieldUntil - now + 3_599_999L) / 3_600_000L).toString()
        } else "0"
        CommanderEditDialog(
            title = "Edit profile",
            fields = listOf(
                EditField("commander", "Commander name", state.profile.commander),
                EditField("hq", "Headquarters level", state.profile.hqLevel.toString(), numeric = true),
                EditField("shield", "Shield hours from now", shieldHours, numeric = true),
                EditField("reset", "Daily reset hour (0-23)", state.profile.dailyResetHour.toString(), numeric = true)
            ),
            onDismiss = { showProfile = false },
            onSave = { values ->
                val hours = (values["shield"].orEmpty().toLongOrNull() ?: 0L).coerceAtLeast(0L)
                onChange(
                    state.copy(
                        profile = state.profile.copy(
                            commander = values["commander"].orEmpty().ifBlank { "Commander" },
                            hqLevel = (values["hq"].orEmpty().toIntOrNull() ?: 24).coerceIn(1, 40),
                            shieldUntil = if (hours > 0) now + hours * 3_600_000L else 0L,
                            dailyResetHour = (values["reset"].orEmpty().toIntOrNull() ?: 0).coerceIn(0, 23)
                        )
                    )
                )
                showProfile = false
            }
        )
    }

    if (showReset) {
        AlertDialog(
            onDismissRequest = { showReset = false },
            title = { Text("Reset to demo data?") },
            text = { Text("This replaces your current planner data with the sample profile. Export a backup first if you want to keep it.") },
            confirmButton = {
                TextButton(onClick = {
                    onReset()
                    showReset = false
                }) { Text("Reset") }
            },
            dismissButton = { TextButton(onClick = { showReset = false }) { Text("Cancel") } }
        )
    }

    if (showClear) {
        AlertDialog(
            onDismissRequest = { showClear = false },
            title = { Text("Clear all data?") },
            text = { Text("This removes your roster, resources, events and saved costs, then resets the profile to Headquarters level 1.") },
            confirmButton = {
                TextButton(
                    onClick = {
                        onClear()
                        showClear = false
                    },
                    colors = ButtonDefaults.textButtonColors(contentColor = CommanderRed)
                ) { Text("Clear everything") }
            },
            dismissButton = { TextButton(onClick = { showClear = false }) { Text("Cancel") } }
        )
    }

    val text = ocrText
    if (text != null) {
        CommanderOcrDialog(
            ocrText = text,
            parsed = ocrParsed,
            onDismiss = { ocrText = null },
            onApply = { applied ->
                var resources = state.resources
                applied.forEach { (key, value) ->
                    resources = resources.withResource(key, value)
                }
                onChange(state.copy(resources = resources))
                ocrText = null
                Toast.makeText(context, "Resource values updated", Toast.LENGTH_SHORT).show()
            }
        )
    }
}
