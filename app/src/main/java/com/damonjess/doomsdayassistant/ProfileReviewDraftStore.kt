package com.damonjess.doomsdayassistant

import android.content.Context

/** A single resumable, private draft for the Profile currently being reviewed. */
class ProfileReviewDraftStore(context: Context) {
    data class Draft(
        val evidencePath: String,
        val name: String,
        val level: String,
        val stars: String,
        val power: String,
        val dmg: String,
        val hp: String,
        val def: String,
        val squad: String,
        val squadType: String,
        val tags: String,
        val skills: String
    )

    private val prefs = context.getSharedPreferences("DoomsdayProfileReviewDraft", Context.MODE_PRIVATE)

    fun save(draft: Draft) {
        prefs.edit()
            .putString("evidence", draft.evidencePath)
            .putString("name", draft.name).putString("level", draft.level).putString("stars", draft.stars)
            .putString("power", draft.power).putString("dmg", draft.dmg).putString("hp", draft.hp)
            .putString("def", draft.def).putString("squad", draft.squad)
            .putString("squad_type", draft.squadType).putString("tags", draft.tags).putString("skills", draft.skills)
            .apply()
    }

    fun load(): Draft? {
        val evidence = prefs.getString("evidence", "").orEmpty()
        if (evidence.isBlank()) return null
        return Draft(
            evidence,
            prefs.getString("name", "").orEmpty(), prefs.getString("level", "").orEmpty(),
            prefs.getString("stars", "").orEmpty(), prefs.getString("power", "").orEmpty(),
            prefs.getString("dmg", "").orEmpty(), prefs.getString("hp", "").orEmpty(),
            prefs.getString("def", "").orEmpty(), prefs.getString("squad", "").orEmpty(),
            prefs.getString("squad_type", "").orEmpty(), prefs.getString("tags", "").orEmpty(),
            prefs.getString("skills", "").orEmpty()
        )
    }

    fun clear() = prefs.edit().clear().apply()
}
