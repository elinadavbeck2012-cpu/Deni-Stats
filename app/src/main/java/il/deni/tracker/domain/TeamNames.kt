package il.deni.tracker.domain

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/**
 * Hebrew team names. The names live in the editable file
 * `app/src/main/resources/team_names_he.json` (keys = NBA tricodes).
 */
object TeamNames {
    private val names: Map<String, String> by lazy {
        val text = TeamNames::class.java.classLoader!!
            .getResourceAsStream("team_names_he.json")!!.bufferedReader(Charsets.UTF_8).use { it.readText() }
        val obj: JsonObject = Json.parseToJsonElement(text).jsonObject
        obj.filterKeys { !it.startsWith("_") }.mapValues { it.value.jsonPrimitive.content }
    }

    /** ESPN (and other) abbreviations that differ from the NBA tricode. */
    private val aliases = mapOf(
        "GS" to "GSW", "NO" to "NOP", "NY" to "NYK", "SA" to "SAS", "UTAH" to "UTA", "WSH" to "WAS",
        "PHO" to "PHX", "BRK" to "BKN", "CHO" to "CHA", "NOH" to "NOP",
    )

    fun canonicalCode(abbr: String): String = abbr.uppercase().let { aliases[it] ?: it }

    fun allCodes(): Set<String> = names.keys

    /** Hebrew name for a team code; falls back to the English name (or code) if unmapped. */
    fun he(code: String, fallback: String = code): String = names[canonicalCode(code)] ?: fallback

    fun he(team: TeamRef): String = he(team.code, team.name.ifBlank { team.code })
}
