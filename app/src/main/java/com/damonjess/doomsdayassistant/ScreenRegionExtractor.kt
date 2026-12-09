package com.damonjess.doomsdayassistant

import android.graphics.Bitmap
import android.graphics.Rect

class ScreenRegionExtractor(private val bitmap: Bitmap) {

    private val width = bitmap.width
    private val height = bitmap.height

    data class Region(val name: String, val rect: Rect, val description: String)

    fun getHeroProfileRegions(): List<Region> = listOf(
        // Expanded width and height ranges to be much more forgiving 
        // for devices that scale the UI differently.
        Region("hero_name", pctRect(0.55, 0.050, 0.99, 0.215), "Hero title + full visible name"),
        Region("hero_class", pctRect(0.55, 0.180, 0.99, 0.320), "Squad type and role tags"),
        // Only the star row itself: a taller crop also caught the gold LV ring, which the star
        // counter then counted as extra stars.
        Region("stars", pctRect(0.66, 0.285, 0.94, 0.360), "Star rating row only"),
        Region("level_exp", pctRect(0.62, 0.340, 0.96, 0.505), "Full level badge + EXP"),
        Region("stats_block", pctRect(0.62, 0.475, 0.99, 0.605), "DMG / HP / DEF / Squad labelled rows"),
        Region("dmg_value", pctRect(0.700, 0.485, 0.830, 0.550), "DMG value"),
        Region("hp_value", pctRect(0.865, 0.485, 0.990, 0.550), "HP value"),
        Region("def_value", pctRect(0.700, 0.545, 0.830, 0.610), "DEF value"),
        Region("squad_value", pctRect(0.865, 0.545, 0.990, 0.610), "Squad value"),
        Region("power_score", pctRect(0.350, 0.750, 0.650, 0.950), "Visible Might total beneath hero"),
        Region("skill_icons", pctRect(0.62, 0.680, 0.96, 0.850), "Four visible skill badges"),
        Region("hero_roster", pctRect(0.02, 0.12, 0.22, 0.95), "Left sidebar hero list")
    )

    fun getTalentTreeRegions(): List<Region> = listOf(
        Region("talent_points", pctRect(0.77, 0.02, 0.95, 0.10), "Talent Points"),
        Region("infantry_tree", pctRect(0.35, 0.05, 0.65, 0.50), "Red Infantry nodes"),
        Region("general_tree", pctRect(0.05, 0.45, 0.40, 0.95), "Grey General nodes"),
        Region("skills_tree", pctRect(0.55, 0.45, 0.95, 0.95), "Blue Skills nodes"),
        Region("tree_tabs", pctRect(0.40, 0.88, 0.60, 0.95), "Bottom tabs")
    )

    fun getSkillsDetailRegions(): List<Region> = listOf(
        Region("skill_name", pctRect(0.55, 0.08, 0.95, 0.14), "Selected skill name + type"),
        Region("skill_description", pctRect(0.55, 0.25, 0.95, 0.55), "Description text"),
        Region("upgrade_preview", pctRect(0.55, 0.55, 0.95, 0.68), "Upgrade Preview"),
        Region("fragment_info", pctRect(0.55, 0.72, 0.95, 0.82), "Fragment count"),
        Region("skill_levels", pctRect(0.15, 0.15, 0.55, 0.85), "Centre skill icons"),
        Region("action_buttons", pctRect(0.55, 0.85, 0.95, 0.95), "EXCHANGE / LEVEL UP")
    )

    fun getArmamentsRegions(): List<Region> = listOf(
        Region("hero_info", pctRect(0.55, 0.02, 0.95, 0.20), "Hero name + badges"),
        Region("gear_slots", pctRect(0.15, 0.10, 0.55, 0.90), "8 equipment slots"),
        Region("basic_attributes", pctRect(0.55, 0.28, 0.95, 0.48), "ATK% / DEF% / Lethality"),
        Region("skill_effects", pctRect(0.55, 0.50, 0.95, 0.70), "Skill effects"),
        Region("equip_buttons", pctRect(0.55, 0.88, 0.95, 0.98), "UNEQUIP ALL / QUICK EQUIP")
    )

    fun getBeastInfoRegions(): List<Region> = listOf(
        Region("beast_name", pctRect(0.02, 0.02, 0.55, 0.16), "Beast name + rarity banner"),
        Region("beast_type", pctRect(0.50, 0.02, 0.99, 0.22), "Type badge + level and tier"),
        Region("beast_stats", pctRect(0.45, 0.20, 0.99, 0.55), "ATK / DEF / HP panel"),
        Region("beast_skills", pctRect(0.02, 0.50, 0.99, 0.95), "Leader and Support skill text")
    )

    fun getArenaFormationRegions(): List<Region> = listOf(
        Region("total_power", pctRect(0.45, 0.01, 0.65, 0.06), "Total power"),
        Region("deployed_heroes", pctRect(0.20, 0.30, 0.50, 0.85), "Deployed heroes"),
        Region("available_roster", pctRect(0.00, 0.10, 0.18, 0.80), "Available heroes"),
        Region("formation_button", pctRect(0.55, 0.82, 0.85, 0.90), "FORMATION COMPLETE")
    )

    private fun pctRect(x1: Double, y1: Double, x2: Double, y2: Double): Rect {
        return Rect(
            (x1 * width).toInt(), (y1 * height).toInt(),
            (x2 * width).toInt(), (y2 * height).toInt()
        )
    }

    fun crop(region: Region): Bitmap {
        // Clamp to the real bitmap: a small or oddly sized capture used to make createBitmap
        // throw with a zero-width rect and abort the whole hero capture.
        val left = region.rect.left.coerceIn(0, bitmap.width - 1)
        val top = region.rect.top.coerceIn(0, bitmap.height - 1)
        val right = region.rect.right.coerceIn(left + 1, bitmap.width)
        val bottom = region.rect.bottom.coerceIn(top + 1, bitmap.height)
        return Bitmap.createBitmap(bitmap, left, top, right - left, bottom - top)
    }
}
