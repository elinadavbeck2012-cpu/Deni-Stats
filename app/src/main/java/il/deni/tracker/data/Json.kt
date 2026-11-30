package il.deni.tracker.data

import kotlinx.serialization.json.*

internal val appJson = Json { ignoreUnknownKeys = true; encodeDefaults = true }

internal fun JsonElement?.obj(): JsonObject? = this as? JsonObject
internal fun JsonElement?.arr(): JsonArray = (this as? JsonArray) ?: JsonArray(emptyList())
internal fun JsonElement?.str(): String? = (this as? JsonPrimitive)?.takeIf { it !is JsonNull }?.content
internal fun JsonElement?.int(): Int? = str()?.toDoubleOrNull()?.toInt()
internal fun JsonElement?.bool(): Boolean? = str()?.toBooleanStrictOrNull()
internal operator fun JsonElement?.get(key: String): JsonElement? = (this as? JsonObject)?.get(key)
internal fun JsonElement?.path(vararg keys: String): JsonElement? {
    var cur = this
    for (k in keys) cur = cur[k]
    return cur
}
internal fun parse(text: String): JsonElement = Json.parseToJsonElement(text)

/** "9-21" -> (9, 21); anything else -> (0, 0) */
internal fun madeAtt(s: String?): Pair<Int, Int> {
    val p = s?.split("-") ?: return 0 to 0
    if (p.size != 2) return 0 to 0
    return (p[0].trim().toIntOrNull() ?: 0) to (p[1].trim().toIntOrNull() ?: 0)
}

internal fun normName(s: String): String =
    java.text.Normalizer.normalize(s, java.text.Normalizer.Form.NFD)
        .replace(Regex("\\p{M}+"), "")
        .lowercase()
        .replace(Regex("[^a-z ]"), "")
        .replace(Regex("\\b(jr|sr|ii|iii|iv)\\b"), "")
        .trim().replace(Regex("\\s+"), " ")
