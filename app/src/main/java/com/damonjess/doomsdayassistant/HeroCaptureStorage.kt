package com.damonjess.doomsdayassistant

import android.content.Context
import android.content.SharedPreferences
import android.util.Log
import org.json.JSONArray
import org.json.JSONObject

class HeroCaptureStorage(context: Context) {

    private val prefs: SharedPreferences = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    companion object {
        private const val PREFS_NAME = "DoomsdayArenaRoster"
        private const val KEY_ROSTER = "captured_heroes"
        private const val KEY_ACTIVE_HERO_ID = "active_hero_id"
        private const val KEY_BEASTS = "captured_beasts"
    }

    /** Saves a profile capture and selects it as the target for the next Talent and Skills scans. */
    fun saveProfile(hero: CapturedHero): Boolean {
        val saved = saveHero(hero)
        if (saved) setActiveHero(hero.heroId)
        return saved
    }

    fun saveHero(hero: CapturedHero): Boolean {
        val roster = RosterMergePolicy.mergeProfile(getAllHeroes(), hero)
        val success = saveRoster(roster)
        Log.d("DoomsdayCapture", "Saved profile ${hero.name}; roster size=${roster.size}")
        return success
    }

    fun setActiveHero(heroId: String) {
        if (getAllHeroes().any { it.heroId == heroId }) {
            prefs.edit().putString(KEY_ACTIVE_HERO_ID, heroId).apply()
        }
    }

    fun getActiveHero(): CapturedHero? {
        val heroId = prefs.getString(KEY_ACTIVE_HERO_ID, null) ?: return null
        return getAllHeroes().firstOrNull { it.heroId == heroId }
    }

    fun getReviewedHeroes(): List<CapturedHero> = getAllHeroes().filter { it.profileVerified }

    fun saveTalentForActive(analysis: TalentScreenAnalyzer.TalentAnalysis): CapturedHero? {
        val active = getActiveHero()?.takeIf { it.profileVerified } ?: return null
        val readableTrees = analysis.trees.filter { it.nodes.isNotEmpty() }
        val treeSummary = if (readableTrees.isEmpty()) {
            "Talent Tree captured. Its node levels are graphical on this game screen, so no false completion percentage was saved."
        } else {
            readableTrees.joinToString("; ") { tree ->
                "${tree.name} ${(tree.completionPercent * 100).toInt()}%"
            }
        }
        val next = analysis.recommendations.firstOrNull { it.contains("next", true) || it.contains("Spend", true) }
            ?: analysis.recommendations.lastOrNull()
            ?: "Capture a zoomed-in talent tree to choose the next node."
        val updated = active.copy(
            talent = CapturedTalentData(
                captured = true,
                pointsAvailable = analysis.pointsAvailable,
                summary = treeSummary,
                nextUpgrade = next
            )
        )
        replaceHero(updated)
        return updated
    }

    fun saveSkillForActive(analysis: SkillsScreenAnalyzer.SkillsAnalysis): CapturedHero? {
        val active = getActiveHero()?.takeIf { it.profileVerified } ?: return null
        val savedSkill = CapturedSkillData(
            name = analysis.skillName,
            type = analysis.skillType,
            currentLevel = analysis.currentLevel,
            maxLevel = analysis.maxLevel,
            fragmentsCurrent = analysis.fragments.current,
            fragmentsNeeded = analysis.fragments.needed,
            fragmentsOwned = analysis.fragments.owned,
            nextUpgrade = analysis.recommendations.firstOrNull { it.contains("upgrade", true) || it.contains("fragments", true) }
                ?: analysis.recommendations.lastOrNull()
                ?: "Capture this skill again with the level and fragments visible."
        )
        val skills = active.capturedSkills.filterNot { it.name.equals(savedSkill.name, true) }.toMutableList()
        skills.add(savedSkill)
        val updated = active.copy(capturedSkills = skills)
        replaceHero(updated)
        return updated
    }

    fun saveArmamentsForActive(analysis: ArmamentsScreenAnalyzer.ArmamentsAnalysis): CapturedHero? {
        val active = getActiveHero()?.takeIf { it.profileVerified } ?: return null
        return saveArmamentsFor(active, analysis)
    }

    /**
     * Saves Armaments onto the hero whose name is printed on the page. The active hero is only the
     * last reviewed Profile, which may be someone else entirely.
     */
    fun saveArmamentsFor(hero: CapturedHero, analysis: ArmamentsScreenAnalyzer.ArmamentsAnalysis): CapturedHero? {
        val active = getAllHeroes().firstOrNull { it.heroId == hero.heroId } ?: return null
        
        val summary = if (analysis.gearSlots.isEmpty()) "No gear detected." else 
            analysis.gearSlots.joinToString(", ") { "${it.position} (${it.rarity})" }
            
        val next = analysis.recommendations.firstOrNull { it.contains("Upgrade", true) || it.contains("Equip", true) }
            ?: analysis.recommendations.lastOrNull()
            ?: "Capture this page again for upgrade priorities."
            
        val updated = active.copy(
            armaments = CapturedArmamentsData(
                captured = true,
                squadAtk = analysis.attributes.squadAtk,
                squadDef = analysis.attributes.squadDef,
                lethality = analysis.attributes.lethality,
                gearSummary = summary,
                nextUpgrade = next
            )
        )
        replaceHero(updated)
        return updated
    }

    private fun replaceHero(hero: CapturedHero) {
        val roster = getAllHeroes().toMutableList()
        val index = roster.indexOfFirst { it.heroId == hero.heroId }
        if (index >= 0) roster[index] = hero else roster.add(hero)
        saveRoster(roster)
    }

    fun removeHero(captureId: String) {
        val roster = getAllHeroes().filter { it.id != captureId }
        saveRoster(roster)
        val activeId = prefs.getString(KEY_ACTIVE_HERO_ID, null)
        if (roster.none { it.heroId == activeId }) prefs.edit().remove(KEY_ACTIVE_HERO_ID).apply()
    }

    fun getAllHeroes(): List<CapturedHero> {
        val jsonStr = prefs.getString(KEY_ROSTER, "[]") ?: "[]"
        return parseRoster(jsonStr).sortedByDescending { it.power }
    }

    fun getHeroesByRole(role: HeroRole): List<CapturedHero> = getAllHeroes().filter { it.role == role }
    fun getRosterSize(): Int = getAllHeroes().size

    fun clearRoster() {
        prefs.edit().remove(KEY_ROSTER).remove(KEY_ACTIVE_HERO_ID).commit()
    }

    fun hasHero(heroId: String): Boolean = getAllHeroes().any { it.heroId == heroId }

    /** Resolves a name read from a game header to a saved hero, tolerating OCR spacing differences. */
    fun findHeroByName(name: String): CapturedHero? {
        val needle = CaptureParsing.compact(name)
        if (needle.length < 4) return null
        val heroes = getAllHeroes()
        heroes.firstOrNull { CaptureParsing.compact(it.name) == needle }?.let { return it }
        return heroes.firstOrNull { hero ->
            val compact = CaptureParsing.compact(hero.name)
            compact.isNotEmpty() && (compact.contains(needle) || needle.contains(compact))
        }
    }

    fun getAllBeasts(): List<Beast> {
        val jsonStr = prefs.getString(KEY_BEASTS, "[]") ?: "[]"
        return parseBeasts(jsonStr).sortedByDescending { it.attack }
    }

    fun saveBeast(beast: Beast): Boolean {
        val beasts = getAllBeasts().toMutableList()
        val index = beasts.indexOfFirst { it.id == beast.id }
        if (index >= 0) beasts[index] = beast else beasts.add(beast)
        Log.d("DoomsdayCapture", "Saved beast ${beast.name}; beast roster size=${beasts.size}")
        return saveBeasts(beasts)
    }

    fun removeBeast(beastId: String) {
        saveBeasts(getAllBeasts().filterNot { it.id == beastId })
    }

    fun clearBeasts() {
        prefs.edit().remove(KEY_BEASTS).commit()
    }

    fun getBeastCount(): Int = getAllBeasts().size

    private fun saveBeasts(beasts: List<Beast>): Boolean {
        val jsonArray = JSONArray()
        beasts.forEach { jsonArray.put(beastToJson(it)) }
        prefs.edit().putString(KEY_BEASTS, jsonArray.toString()).apply()
        return true
    }

    private fun parseBeasts(jsonStr: String): List<Beast> {
        val beasts = mutableListOf<Beast>()
        try {
            val jsonArray = JSONArray(jsonStr)
            for (index in 0 until jsonArray.length()) {
                try { beasts.add(jsonToBeast(jsonArray.getJSONObject(index))) }
                catch (error: Exception) { Log.e("DoomsdayCapture", "Failed to parse beast $index", error) }
            }
        } catch (error: Exception) {
            Log.e("DoomsdayCapture", "Failed to parse beast roster JSON", error)
        }
        return beasts
    }

    private fun beastToJson(beast: Beast): JSONObject = JSONObject().apply {
        put("id", beast.id); put("name", beast.name); put("type", beast.type.name)
        put("rarity", beast.rarity.name); put("level", beast.level); put("tier", beast.tier)
        put("attack", beast.attack); put("defense", beast.defense); put("hp", beast.hp)
        put("addedAt", beast.addedAt)
    }

    private fun jsonToBeast(obj: JSONObject): Beast = Beast(
        id = obj.getString("id"),
        name = obj.optString("name", "Beast"),
        type = safeValueOf(obj.optString("type"), BeastType.PHYSICAL),
        rarity = safeValueOf(obj.optString("rarity"), BeastRarity.LEGENDARY),
        level = obj.optInt("level", 1),
        tier = obj.optInt("tier", 0),
        attack = obj.optInt("attack", 0),
        defense = obj.optInt("defense", 0),
        hp = obj.optInt("hp", 0),
        addedAt = obj.optLong("addedAt", System.currentTimeMillis())
    )

    private fun saveRoster(roster: List<CapturedHero>): Boolean {
        val jsonArray = JSONArray()
        roster.forEach { jsonArray.put(heroToJson(it)) }
        prefs.edit().putString(KEY_ROSTER, jsonArray.toString()).apply()
        return true
    }

    private fun parseRoster(jsonStr: String): List<CapturedHero> {
        val roster = mutableListOf<CapturedHero>()
        try {
            val jsonArray = JSONArray(jsonStr)
            for (index in 0 until jsonArray.length()) {
                try { roster.add(jsonToHero(jsonArray.getJSONObject(index))) }
                catch (error: Exception) { Log.e("DoomsdayCapture", "Failed to parse hero $index", error) }
            }
        } catch (error: Exception) {
            Log.e("DoomsdayCapture", "Failed to parse roster JSON", error)
        }
        return roster
    }

    private fun heroToJson(hero: CapturedHero): JSONObject = JSONObject().apply {
        put("id", hero.id); put("heroId", hero.heroId); put("name", hero.name)
        put("rarity", hero.rarity.name); put("role", hero.role.name); put("faction", hero.faction.name)
        put("level", hero.level); put("stars", hero.stars); put("power", hero.power)
        put("attack", hero.stats.attack); put("defense", hero.stats.defense); put("hp", hero.stats.hp)
        put("squad", hero.squad); put("squadType", hero.squadType); put("profileTags", JSONArray(hero.profileTags))
        put("speed", hero.stats.speed); put("critRate", hero.stats.critRate); put("critDamage", hero.stats.critDamage)
        put("skillLevels", JSONArray(hero.skillLevels)); put("profileCaptured", hero.profileCaptured)
        put("profileVerified", hero.profileVerified); put("profileEvidencePath", hero.profileEvidencePath)
        put("capturedAt", hero.capturedAt); put("isMaxed", hero.isMaxed)
        put("talent", JSONObject().apply {
            put("captured", hero.talent.captured); put("points", hero.talent.pointsAvailable)
            put("summary", hero.talent.summary); put("next", hero.talent.nextUpgrade)
        })
        put("capturedSkills", JSONArray().apply {
            hero.capturedSkills.forEach { skill -> put(JSONObject().apply {
                put("name", skill.name); put("type", skill.type); put("current", skill.currentLevel); put("max", skill.maxLevel)
                put("fragmentsCurrent", skill.fragmentsCurrent); put("fragmentsNeeded", skill.fragmentsNeeded)
                put("fragmentsOwned", skill.fragmentsOwned); put("next", skill.nextUpgrade)
            }) }
        })
        put("armaments", JSONObject().apply {
            put("captured", hero.armaments.captured)
            put("squadAtk", hero.armaments.squadAtk.toDouble())
            put("squadDef", hero.armaments.squadDef.toDouble())
            put("lethality", hero.armaments.lethality)
            put("summary", hero.armaments.gearSummary)
            put("next", hero.armaments.nextUpgrade)
        })
    }

    private fun jsonToHero(obj: JSONObject): CapturedHero {
        val skillLevels = obj.optJSONArray("skillLevels")?.let { array ->
            List(array.length()) { index -> array.optInt(index) }
        } ?: emptyList()
        val talentJson = obj.optJSONObject("talent")
        val talent = CapturedTalentData(
            captured = talentJson?.optBoolean("captured", false) ?: false,
            pointsAvailable = talentJson?.optInt("points", 0) ?: 0,
            summary = talentJson?.optString("summary", "Talent tree not captured yet.") ?: "Talent tree not captured yet.",
            nextUpgrade = talentJson?.optString("next", "Open this hero's Talent Tree and tap the capture button.")
                ?: "Open this hero's Talent Tree and tap the capture button."
        )
        val skillData = obj.optJSONArray("capturedSkills")?.let { array ->
            List(array.length()) { index ->
                val skill = array.getJSONObject(index)
                CapturedSkillData(
                    name = skill.optString("name", "Unknown skill"), type = skill.optString("type", "Unknown"),
                    currentLevel = skill.optInt("current", 0), maxLevel = skill.optInt("max", 0),
                    fragmentsCurrent = skill.optInt("fragmentsCurrent", 0), fragmentsNeeded = skill.optInt("fragmentsNeeded", 0),
                    fragmentsOwned = skill.optInt("fragmentsOwned", 0), nextUpgrade = skill.optString("next", "Capture this skill again.")
                )
            }
        } ?: emptyList()
        val armJson = obj.optJSONObject("armaments")
        val armaments = CapturedArmamentsData(
            captured = armJson?.optBoolean("captured", false) ?: false,
            squadAtk = armJson?.optDouble("squadAtk", 0.0)?.toFloat() ?: 0f,
            squadDef = armJson?.optDouble("squadDef", 0.0)?.toFloat() ?: 0f,
            lethality = armJson?.optInt("lethality", 0) ?: 0,
            gearSummary = armJson?.optString("summary", "Gear not captured yet.") ?: "Gear not captured yet.",
            nextUpgrade = armJson?.optString("next", "Capture this hero's Armaments page.") ?: "Capture this hero's Armaments page."
        )
        return CapturedHero(
            id = obj.getString("id"), heroId = obj.getString("heroId"), name = obj.getString("name"),
            rarity = safeValueOf(obj.optString("rarity"), HeroRarity.COMMON),
            role = safeValueOf(obj.optString("role"), HeroRole.DAMAGE),
            faction = safeValueOf(obj.optString("faction"), Faction.SURVIVORS),
            level = obj.optInt("level", 0), stars = obj.optInt("stars", 0), power = obj.optLong("power", 0),
            stats = HeroStats(obj.optInt("attack", 0), obj.optInt("defense", 0), obj.optInt("hp", 0), obj.optInt("speed", 0), obj.optDouble("critRate", 0.0).toFloat(), obj.optDouble("critDamage", 0.0).toFloat()),
            skillLevels = skillLevels,
            squad = obj.optInt("squad", 0),
            squadType = obj.optString("squadType", ""),
            profileTags = obj.optJSONArray("profileTags")?.let { tags -> List(tags.length()) { i -> tags.optString(i) } } ?: emptyList(),
            profileCaptured = obj.optBoolean("profileCaptured", true),
            // Records written before the review-first redesign do not have an explicit approval.
            // Treat those as unreviewed rather than allowing earlier OCR errors into Arena scoring.
            profileVerified = obj.optBoolean("profileVerified", false),
            profileEvidencePath = obj.optString("profileEvidencePath", ""),
            talent = talent, capturedSkills = skillData, armaments = armaments,
            capturedAt = obj.optLong("capturedAt", System.currentTimeMillis()), isMaxed = obj.optBoolean("isMaxed", false)
        )
    }

    private inline fun <reified T : Enum<T>> safeValueOf(value: String, default: T): T = try {
        java.lang.Enum.valueOf(T::class.java, value.uppercase())
    } catch (_: Exception) { default }
}
