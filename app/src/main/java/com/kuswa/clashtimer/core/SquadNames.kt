package com.kuswa.clashtimer.core

import kotlinx.serialization.Serializable

/**
 * TH19 squads (1.2): their game `data` IDs aren't in any public data set yet (only Barch Squad =
 * 4000195 is confirmed, from an export), but the official API lists the squads a player has by name and
 * level. This matches the export's unnamed troop IDs to those squads, so the widget can say
 * `Balloon Squad` instead of `New squad` without guessing an ID.
 *
 * Matching is strict: the export's unnamed troops (by ID) and the API's squads without a known ID (in
 * API order, which is unlock order) must be the same count, and every pair's level must agree (the API
 * may be one level ahead if an upgrade finished between the export and the refresh). Anything else
 * learns nothing; the next sync or refresh tries again.
 */
object SquadNames {

    /** One troop from `/players/{tag}` `troops[]`. */
    @Serializable
    data class ApiTroop(val name: String = "", val level: Int = 0, val maxLevel: Int = 0, val village: String = "home")

    data class Learned(val id: Int, val name: String, val icon: String?)

    fun isSquad(t: ApiTroop): Boolean = t.village == "home" && t.name.contains("squad", ignoreCase = true)

    /**
     * @param troopLevels the export's lab troops (`units`): data ID → level
     * @param troops the API player's `troops`, in API order
     * @param names every name the app already has (bundled + the player's own + learned)
     */
    fun learn(troopLevels: Map<Int, Int>, troops: List<ApiTroop>, names: NameMap): List<Learned> {
        val unnamed = troopLevels.keys.filter { !names.has(it) }.sorted()
        if (unnamed.isEmpty()) return emptyList()
        val knownNames = troopLevels.keys.mapNotNull { names.nameOrNull(it)?.lowercase() }.toSet()
        val squads = troops.filter { isSquad(it) && it.name.trim().lowercase() !in knownNames }
        if (squads.size != unnamed.size) return emptyList()
        val pairs = unnamed.zip(squads)
        if (pairs.any { (id, s) -> val lvl = troopLevels.getValue(id); s.level != lvl && s.level != lvl + 1 }) return emptyList()
        return pairs.map { (id, s) -> Learned(id, s.name.trim(), iconFor(s.name)) }
    }

    /**
     * Bundled squad icon (`assets/icons/<file>.webp`, Supercell Fan Kit) for an API squad name, matched by
     * its troops rather than its exact spelling (`Giant & Wizard Squad` / `Giant Wizard Squad`).
     */
    fun iconFor(name: String): String? {
        val k = name.lowercase().filter { it.isLetter() }
        return ICONS.firstOrNull { (keys, _) -> keys.all { it in k } }?.second
    }

    /** Most specific first (`babydragon` before `dragon`). */
    private val ICONS = listOf(
        listOf("babydragon") to "squad_baby_dragon",
        listOf("barch") to "squad_barch",
        listOf("giant", "wizard") to "squad_giant_wizard",
        listOf("wallbreaker") to "squad_wall_breaker",
        listOf("minion") to "squad_minion",
        listOf("balloon") to "squad_balloon",
        listOf("golem") to "squad_golem_witch",
        listOf("hog") to "squad_hog_rider",
        listOf("miner") to "squad_miner",
        listOf("healer") to "squad_healer",
        listOf("pekka") to "squad_pekka_etitan",
        listOf("dragon") to "squad_dragon",
    )
}
