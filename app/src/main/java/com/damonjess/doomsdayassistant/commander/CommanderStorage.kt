package com.damonjess.doomsdayassistant.commander

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/** Local-only persistence for the native Commander planner. No account, no uploads. */
class CommanderStorage(context: Context) {

    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    companion object {
        private const val PREFS_NAME = "DoomsdayCommander"
        private const val KEY_STATE = "commander_state"
        private const val VERSION = 1
    }

    fun load(): CommanderState {
        val raw = prefs.getString(KEY_STATE, null) ?: return CommanderState.demo()
        return fromJson(raw) ?: CommanderState.demo()
    }

    fun save(state: CommanderState): CommanderState {
        val stamped = state.copy(lastSaved = System.currentTimeMillis())
        prefs.edit().putString(KEY_STATE, toJson(stamped).toString()).apply()
        return stamped
    }

    fun resetToDemo(): CommanderState {
        val demo = CommanderState.demo()
        save(demo)
        return demo
    }

    fun clearAll(): CommanderState {
        val blank = CommanderState.blank()
        save(blank)
        return blank
    }

    fun exportJson(state: CommanderState): String = toJson(state).toString(2)

    fun importJson(raw: String): CommanderState? {
        // Require the real backup shape before replacing everything. A file such as
        // {"version":1} used to import as an empty planner and wipe the user's data.
        val root = runCatching { JSONObject(raw) }.getOrNull() ?: return null
        if (!root.has("profile") || !root.has("buildings") || !root.has("research")) return null
        val imported = fromJson(raw) ?: return null
        save(imported)
        return imported
    }

    private fun toJson(state: CommanderState): JSONObject = JSONObject().apply {
        put("version", VERSION)
        put("profile", JSONObject().apply {
            put("commander", state.profile.commander)
            put("hqLevel", state.profile.hqLevel)
            put("goal", state.profile.goal)
            put("pinnedGoal", state.profile.pinnedGoal)
            put("shieldUntil", state.profile.shieldUntil)
            put("dailyResetHour", state.profile.dailyResetHour)
            put("notes", state.profile.notes)
        })
        put("buildings", JSONArray().apply {
            state.buildings.forEach { building ->
                put(JSONObject().apply {
                    put("id", building.id)
                    put("name", building.name)
                    put("level", building.level)
                })
            }
        })
        put("research", JSONArray().apply {
            state.research.forEach { research ->
                put(JSONObject().apply {
                    put("id", research.id)
                    put("name", research.name)
                    put("level", research.level)
                })
            }
        })
        put("heroes", JSONArray().apply {
            state.heroes.forEach { hero ->
                put(JSONObject().apply {
                    put("id", hero.id)
                    put("name", hero.name)
                    put("level", hero.level)
                    put("rarity", hero.rarity)
                    put("troopType", hero.troopType)
                    put("role", hero.role)
                    put("skills", JSONArray(hero.skills))
                    put("fragments", hero.fragments)
                    put("stars", hero.stars)
                    put("pve", hero.pve)
                    put("pvp", hero.pvp)
                    put("utility", hero.utility)
                })
            }
        })
        put("troops", JSONArray().apply {
            state.troops.forEach { troop ->
                put(JSONObject().apply {
                    put("id", troop.id)
                    put("type", troop.type)
                    put("tier", troop.tier)
                    put("count", troop.count)
                })
            }
        })
        put("resources", JSONObject().apply {
            put("food", state.resources.food)
            put("wood", state.resources.wood)
            put("steel", state.resources.steel)
            put("gasoline", state.resources.gasoline)
            put("gems", state.resources.gems)
            put("stamina", state.resources.stamina)
            put("speedupConstruction", state.resources.speedupConstruction)
            put("speedupResearch", state.resources.speedupResearch)
            put("speedupTraining", state.resources.speedupTraining)
            put("speedupHealing", state.resources.speedupHealing)
        })
        put("queues", JSONArray().apply {
            state.queues.forEach { queue ->
                put(JSONObject().apply {
                    put("id", queue.id)
                    put("type", queue.type)
                    put("used", queue.used)
                    put("capacity", queue.capacity)
                    put("busyUntil", queue.busyUntil)
                    put("note", queue.note)
                })
            }
        })
        put("events", JSONArray().apply {
            state.events.forEach { event ->
                put(JSONObject().apply {
                    put("id", event.id)
                    put("name", event.name)
                    put("start", event.start)
                    put("end", event.end)
                    put("tags", JSONArray(event.tags))
                    put("rules", event.rules)
                })
            }
        })
        put("costs", JSONObject().apply {
            state.costs.forEach { (key, cost) ->
                put(key, JSONObject().apply {
                    put("food", cost.food)
                    put("wood", cost.wood)
                    put("steel", cost.steel)
                    put("gasoline", cost.gasoline)
                    put("gems", cost.gems)
                    put("xp", cost.xp)
                    put("medals", cost.medals)
                    put("minutes", cost.minutes)
                    put("known", cost.known)
                    put("source", cost.source)
                })
            }
        })
        state.weights?.let { weights ->
            put("weights", JSONObject().apply { weights.forEach { (key, value) -> put(key, value) } })
        }
        put("lastSaved", state.lastSaved)
    }

    private fun fromJson(raw: String): CommanderState? = runCatching {
        val obj = JSONObject(raw)
        if (obj.optInt("version", 0) == 0) return@runCatching null

        val profileJson = obj.optJSONObject("profile")
        val profile = CommanderProfile(
            commander = profileJson?.optString("commander", "Commander") ?: "Commander",
            hqLevel = profileJson?.optInt("hqLevel", 24) ?: 24,
            goal = profileJson?.optString("goal", CommanderGoal.BALANCED.id) ?: CommanderGoal.BALANCED.id,
            pinnedGoal = profileJson?.optString("pinnedGoal", CommanderPinnedGoal.HQ.id) ?: CommanderPinnedGoal.HQ.id,
            shieldUntil = profileJson?.optLong("shieldUntil", 0L) ?: 0L,
            dailyResetHour = profileJson?.optInt("dailyResetHour", 0) ?: 0,
            notes = profileJson?.optString("notes", "") ?: ""
        )

        val resourcesJson = obj.optJSONObject("resources")
        val resources = CommanderResources(
            food = resourcesJson?.optLong("food", 0L) ?: 0L,
            wood = resourcesJson?.optLong("wood", 0L) ?: 0L,
            steel = resourcesJson?.optLong("steel", 0L) ?: 0L,
            gasoline = resourcesJson?.optLong("gasoline", 0L) ?: 0L,
            gems = resourcesJson?.optLong("gems", 0L) ?: 0L,
            stamina = resourcesJson?.optLong("stamina", 0L) ?: 0L,
            speedupConstruction = resourcesJson?.optLong("speedupConstruction", 0L) ?: 0L,
            speedupResearch = resourcesJson?.optLong("speedupResearch", 0L) ?: 0L,
            speedupTraining = resourcesJson?.optLong("speedupTraining", 0L) ?: 0L,
            speedupHealing = resourcesJson?.optLong("speedupHealing", 0L) ?: 0L
        )

        val costsJson = obj.optJSONObject("costs")
        val costs = buildMap {
            costsJson?.keys()?.forEach { key ->
                val costJson = costsJson.optJSONObject(key) ?: return@forEach
                put(key, CommanderCost(
                    food = costJson.optLong("food", 0L),
                    wood = costJson.optLong("wood", 0L),
                    steel = costJson.optLong("steel", 0L),
                    gasoline = costJson.optLong("gasoline", 0L),
                    gems = costJson.optLong("gems", 0L),
                    xp = costJson.optLong("xp", 0L),
                    medals = costJson.optLong("medals", 0L),
                    minutes = costJson.optInt("minutes", 0),
                    known = costJson.optBoolean("known", true),
                    source = costJson.optString("source", "user"),
                    key = key
                ))
            }
        }

        val weightsJson = obj.optJSONObject("weights")
        val weights = weightsJson?.let { json ->
            buildMap<String, Double> {
                json.keys().forEach { key -> put(key, json.optDouble(key, 1.0)) }
            }
        }

        CommanderState(
            profile = profile,
            buildings = obj.optJSONArray("buildings").mapObjects { building ->
                CommanderBuilding(
                    id = building.optString("id", commanderId("b")),
                    name = building.optString("name", "Headquarters"),
                    level = building.optInt("level", 1).coerceIn(1, 100)
                )
            },
            research = obj.optJSONArray("research").mapObjects { research ->
                CommanderResearch(
                    id = research.optString("id", commanderId("r")),
                    name = research.optString("name", "Economy"),
                    level = research.optInt("level", 1).coerceIn(1, 100)
                )
            },
            heroes = obj.optJSONArray("heroes").mapObjects { hero ->
                CommanderHero(
                    id = hero.optString("id", commanderId("h")),
                    name = hero.optString("name", "Hero"),
                    level = hero.optInt("level", 50).coerceIn(1, 100),
                    rarity = hero.optString("rarity", "Rare"),
                    troopType = hero.optString("troopType", "Infantry"),
                    role = hero.optString("role", "Damage"),
                    skills = hero.optJSONArray("skills").mapInts()
                        .ifEmpty { listOf(1, 1, 1, 1, 1) }
                        .map { it.coerceIn(1, 10) },
                    fragments = hero.optInt("fragments", 0).coerceAtLeast(0),
                    stars = hero.optInt("stars", 3).coerceIn(0, 10),
                    pve = hero.optInt("pve", 5).coerceIn(0, 10),
                    pvp = hero.optInt("pvp", 5).coerceIn(0, 10),
                    utility = hero.optInt("utility", 5).coerceIn(0, 10)
                )
            },
            troops = obj.optJSONArray("troops").mapObjects { troop ->
                CommanderTroop(
                    id = troop.optString("id", commanderId("t")),
                    type = troop.optString("type", "Infantry"),
                    tier = troop.optInt("tier", 10).coerceIn(1, 10),
                    count = troop.optInt("count", 0).coerceAtLeast(0)
                )
            },
            resources = resources,
            queues = obj.optJSONArray("queues").mapObjects { queue ->
                CommanderQueue(
                    id = queue.optString("id", commanderId("q")),
                    type = queue.optString("type", "Construction"),
                    used = queue.optInt("used", 0).coerceAtLeast(0),
                    capacity = queue.optInt("capacity", 1).coerceAtLeast(1),
                    busyUntil = queue.optLong("busyUntil", 0L),
                    note = queue.optString("note", "")
                )
            },
            events = obj.optJSONArray("events").mapObjects { event ->
                CommanderEvent(
                    id = event.optString("id", commanderId("e")),
                    name = event.optString("name", "Event"),
                    start = event.optString("start", ""),
                    end = event.optString("end", ""),
                    tags = event.optJSONArray("tags").mapStrings(),
                    rules = event.optString("rules", "")
                )
            },
            costs = costs,
            weights = weights,
            lastSaved = obj.optLong("lastSaved", 0L)
        )
    }.getOrNull()

    private fun <T> JSONArray?.mapObjects(transform: (JSONObject) -> T): List<T> {
        if (this == null) return emptyList()
        return (0 until length()).mapNotNull { index -> optJSONObject(index)?.let(transform) }
    }

    private fun JSONArray?.mapStrings(): List<String> {
        if (this == null) return emptyList()
        return (0 until length()).mapNotNull { index -> optString(index, "").takeIf { it.isNotBlank() } }
    }

    private fun JSONArray?.mapInts(): List<Int> {
        if (this == null) return emptyList()
        return (0 until length()).map { index -> optInt(index, 0) }
    }
}
