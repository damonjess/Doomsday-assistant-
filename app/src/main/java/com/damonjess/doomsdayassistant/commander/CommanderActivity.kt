package com.damonjess.doomsdayassistant.commander

import android.app.Activity
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.ScrollableTabRow
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowInsetsControllerCompat
import kotlinx.coroutines.delay

class CommanderActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = 0xFF0B0F0D.toInt()
        WindowInsetsControllerCompat(window, window.decorView).isAppearanceLightStatusBars = false
        val storage = CommanderStorage(this)
        setContent {
            CommanderTheme {
                CommanderRoot(storage)
            }
        }
    }
}

enum class CommanderTab(val label: String) {
    DASHBOARD("Dashboard"),
    RECOMMENDATIONS("Recommend"),
    PLANNER("Planner"),
    HEROES("Heroes"),
    RESOURCES("Resources"),
    EVENTS("Events"),
    SETTINGS("Settings")
}

@Composable
fun CommanderTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = darkColorScheme(
            primary = CommanderGold,
            onPrimary = Color(0xFF1B1409),
            secondary = CommanderGreen,
            onSecondary = Color(0xFF0B1307),
            background = Color(0xFF0B0F0D),
            onBackground = Color(0xFFE7EEE6),
            surface = Color(0xFF131B16),
            onSurface = Color(0xFFE7EEE6),
            surfaceVariant = Color(0xFF1B2720),
            onSurfaceVariant = Color(0xFF93A396),
            error = CommanderRed,
            onError = Color(0xFF1B0B09),
            outline = Color(0xFF2D3B31)
        ),
        content = content
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun CommanderRoot(storage: CommanderStorage) {
    val context = LocalContext.current
    var state by remember { mutableStateOf(storage.load()) }
    var tab by rememberSaveable { mutableStateOf(0) }
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    var editingCost by remember { mutableStateOf<CommanderCandidate?>(null) }
    var heroDialogOpen by remember { mutableStateOf(false) }
    var editingHero by remember { mutableStateOf<CommanderHero?>(null) }

    LaunchedEffect(Unit) {
        while (true) {
            delay(1_000L)
            now = System.currentTimeMillis()
        }
    }

    fun update(newState: CommanderState) {
        state = storage.save(newState)
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(
                            "Doomsday Commander",
                            fontSize = 19.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            "Native planner · local data only",
                            fontSize = 10.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                },
                navigationIcon = {
                    IconButton(onClick = { (context as? Activity)?.finish() }) {
                        Text("←", fontSize = 22.sp)
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface
                )
            )
        }
    ) { padding ->
        Column(Modifier.padding(padding).fillMaxSize()) {
            Text(
                "This is an unofficial planning tool. It does not control the game or guarantee optimal results.",
                modifier = Modifier
                    .fillMaxWidth()
                    .background(CommanderGold.copy(alpha = 0.1f))
                    .padding(horizontal = 16.dp, vertical = 7.dp),
                fontSize = 10.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            ScrollableTabRow(
                selectedTabIndex = tab.coerceIn(0, CommanderTab.entries.lastIndex),
                edgePadding = 8.dp,
                containerColor = MaterialTheme.colorScheme.background,
                contentColor = CommanderGold
            ) {
                CommanderTab.entries.forEachIndexed { index, item ->
                    Tab(
                        selected = tab == index,
                        onClick = { tab = index },
                        text = { Text(item.label, fontSize = 12.sp) }
                    )
                }
            }
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .verticalScroll(rememberScrollState())
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                when (CommanderTab.entries[tab.coerceIn(0, CommanderTab.entries.lastIndex)]) {
                    CommanderTab.DASHBOARD -> CommanderDashboardScreen(
                        state = state,
                        now = now,
                        onOpenTab = { tab = it.ordinal },
                        onEditCost = { editingCost = it }
                    )
                    CommanderTab.RECOMMENDATIONS -> CommanderRecommendationsScreen(
                        state = state,
                        onEditCost = { editingCost = it }
                    )
                    CommanderTab.PLANNER -> CommanderPlannerScreen(
                        state = state,
                        onPin = { pin ->
                            update(state.copy(profile = state.profile.copy(pinnedGoal = pin.id)))
                        },
                        onMarkDone = { step ->
                            update(CommanderRules.applyStepDone(state, step))
                        }
                    )
                    CommanderTab.HEROES -> CommanderHeroesScreen(
                        state = state,
                        onAddHero = {
                            editingHero = null
                            heroDialogOpen = true
                        },
                        onEditHero = { hero ->
                            editingHero = hero
                            heroDialogOpen = true
                        },
                        onDeleteHero = { hero ->
                            update(state.copy(heroes = state.heroes.filterNot { it.id == hero.id }))
                        }
                    )
                    CommanderTab.RESOURCES -> CommanderResourcesScreen(
                        state = state,
                        now = now,
                        onChange = { update(it) }
                    )
                    CommanderTab.EVENTS -> CommanderEventsScreen(
                        state = state,
                        now = now,
                        onChange = { update(it) }
                    )
                    CommanderTab.SETTINGS -> CommanderSettingsScreen(
                        state = state,
                        now = now,
                        storage = storage,
                        onChange = { update(it) },
                        onReset = { state = storage.resetToDemo() },
                        onClear = { state = storage.clearAll() }
                    )
                }
            }
        }
    }

    val candidate = editingCost
    if (candidate != null) {
        CommanderCostDialog(
            candidate = candidate,
            onDismiss = { editingCost = null },
            onSave = { cost ->
                if (candidate.cost.key.isNotBlank()) {
                    update(state.copy(costs = state.costs + (candidate.cost.key to cost)))
                }
                editingCost = null
            }
        )
    }

    if (heroDialogOpen) {
        val existing = editingHero
        CommanderHeroDialog(
            hero = existing,
            onDismiss = { heroDialogOpen = false },
            onSave = { hero ->
                val heroes = if (existing == null) {
                    state.heroes + hero
                } else {
                    state.heroes.map { if (it.id == hero.id) hero else it }
                }
                update(state.copy(heroes = heroes))
                heroDialogOpen = false
            }
        )
    }
}
