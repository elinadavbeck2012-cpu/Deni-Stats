package il.deni.tracker.trade

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/** Hebrew spellings of player names: built-in list (resource file) + your own corrections (saved in the app). */
object PlayerNames {
    private fun key(s: String) = java.text.Normalizer.normalize(s, java.text.Normalizer.Form.NFD)
        .replace(Regex("\\p{M}+"), "").lowercase().replace(Regex("[^a-z ]"), "").trim().replace(Regex("\\s+"), " ")

    val builtIn: Map<String, String> by lazy {
        val text = PlayerNames::class.java.classLoader!!.getResourceAsStream("player_names_he.json")!!.bufferedReader(Charsets.UTF_8).use { it.readText() }
        val obj: JsonObject = Json.parseToJsonElement(text).jsonObject
        obj.filterKeys { !it.startsWith("_") }.mapKeys { key(it.key) }.mapValues { it.value.jsonPrimitive.content }
    }

    /** your corrections win over the built-in list */
    fun lookup(name: String, overrides: Map<String, String>): String? =
        overrides.entries.firstOrNull { key(it.key) == key(name) }?.value ?: builtIn[key(name)]

    /** dictionary -> your corrections -> phonetic transliteration. Never a translation. */
    fun resolve(name: String, overrides: Map<String, String>): String = lookup(name, overrides) ?: Transliterator.hebrew(name)

    fun hasHebrew(s: String) = s.any { it in '\u0590'..'\u05FF' }
}
