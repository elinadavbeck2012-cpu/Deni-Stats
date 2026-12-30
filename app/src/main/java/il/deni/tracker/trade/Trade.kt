package il.deni.tracker.trade

import il.deni.tracker.domain.TeamNames
import il.deni.tracker.news.NewsGlossary
import kotlinx.serialization.Serializable

/** a player tagged on the ESPN article (their ESPN id gives us the headshot) */
@Serializable
data class AthleteRef(val id: String, val name: String)

enum class AssetKind { PLAYER, PICK, SWAP, CASH, OTHER }

/** Something a team gets back in a trade. */
@Serializable
data class TradeAsset(
    val kind: AssetKind,
    /** the original English text */
    val raw: String,
    val name: String? = null,
    /** 1 = first round, 2 = second round */
    val round: Int = 0,
    val count: Int = 1,
    val year: Int? = null,
    val fromCode: String? = null,
    val isProtected: Boolean = false,
    val isUnprotected: Boolean = false,
)

/** [fromCode] sends [players] to [toCode] and gets [assets] back. */
@Serializable
data class TradeInfo(
    val fromCode: String,
    val toCode: String,
    val players: List<String>,
    val assets: List<TradeAsset>,
    /** picks / swaps the sending team ALSO gives (e.g. "Porter Jr., Mann, two first-rounders and two second-rounders") */
    val sentAssets: List<TradeAsset> = emptyList(),
) {
    /** every player named in the trade, in order */
    fun allPlayers(): List<String> = players + assets.filter { it.kind == AssetKind.PLAYER }.mapNotNull { it.name }
}

/**
 * Reads the first sentence of ESPN's trade report, e.g.
 *   "The Phoenix Suns are trading Jalen Green to the New Orleans Pelicans for Dejounte Murray,
 *    a second-round pick and a second-round swap, sources told ESPN ..."
 */
object TradeParser {
    // the verb phrase between the sending team and the player ("have agreed to trade", "are sending", "traded" ...)
    private const val VERB = """(?:(?:are|is|have|has|had|will|agreed to|agree to|agreeing to|finalizing|finalized|completed|completing)\s+)*(?:trad(?:e|ed|es|ing)|send(?:s|ing)?|sent|mov(?:e|ed|es|ing)|deal(?:s|ing|t)?)"""
    private val sending = Regex("""^(?<a>.+?)\s+$VERB\s+(?<mid>.+?)\s+to\s+(?:the\s+)?(?<b>.+?)(?:\s+(?:for|in exchange for|in return for)\s+(?<assets>.+))?$""", RegexOption.IGNORE_CASE)
    private val acquiring = Regex("""^(?<b>.+?)\s+(?:(?:are|is|have|has|had|will)\s+)*(?:acquir(?:e|ed|es|ing)|get|gets|got|landing|land|lands|receiv(?:e|ed|es|ing))\s+(?<mid>.+?)\s+from\s+(?:the\s+)?(?<a>.+?)(?:\s+(?:for|in exchange for|in return for)\s+(?<assets>.+))?$""", RegexOption.IGNORE_CASE)

    /** cut the attribution that follows the facts: ", sources told ESPN..." / ", Oklahoma City announced Sunday" */
    internal fun core(sentence: String): String {
        var t = sentence.trim().removePrefix("Sources:").trim()
        Regex(""",\s+(?:(?:league\s+|multiple\s+|team\s+|front[- ]office\s+)?sources|according|per\s|the team announced|[A-Z][\w.' ]{2,30}\s+announced|ESPN)""").find(t)?.let { t = t.substring(0, it.range.first) }
        return t.trim().trimEnd('.')
    }

    private val nameRun = Regex("""[A-Z][\p{L}'’.\-]*(?:\s+(?:[A-Z][\p{L}'’.\-]*|Jr\.|Sr\.|II|III|IV))*""")
    private val notNames = setOf("The", "A", "An", "Sources", "ESPN", "NBA")

    /** "NBA All-Star Anthony Davis" -> "Anthony Davis" (titles / honours in front of the name are not part of it) */
    private val titleWords = setOf("The", "NBA", "All-Star", "All-NBA", "All-Defensive", "All-League", "MVP", "Defensive", "Player", "Rookie", "Champion", "Former", "Veteran", "Longtime", "Star", "Superstar")
    private fun stripTitle(n: String): String {
        val w = n.removePrefix("The ").trim().split(Regex("\\s+")).toMutableList()
        while (w.size > 2 && w.first() in titleWords) w.removeAt(0)
        return w.joinToString(" ")
    }

    /** player names in a phrase like "second-year wing Nique Clifford" or "Jalen Green and Josh Okogie" */
    internal fun names(segment: String): List<String> =
        nameRun.findAll(segment).map { it.value.trim().trimEnd('.').let { n -> if (n.endsWith("Jr") || n.endsWith("Sr")) "$n." else n } }
            .filter { it !in notNames && NewsGlossary.protect(it).teams.isEmpty() }
            .map { stripTitle(it) }
            .filter { it.isNotBlank() }.toList()

    private val words = mapOf("a" to 1, "an" to 1, "one" to 1, "two" to 2, "three" to 3, "four" to 4, "five" to 5)

    internal fun asset(tokenRaw: String): TradeAsset {
        val t = tokenRaw.trim().trimEnd('.')
        val lower = t.lowercase()
        val round = when { "first-round" in lower || "first round" in lower || "first-rounder" in lower -> 1; "second-round" in lower || "second round" in lower || "second-rounder" in lower -> 2; else -> 0 }
        val year = Regex("""\b(20\d\d)\b""").find(t)?.groupValues?.get(1)?.toInt()
        val from = Regex("""\(from ([^)]+)\)""", RegexOption.IGNORE_CASE).find(t)?.groupValues?.get(1)?.let { NewsGlossary.protect(it).teams.firstOrNull() }
            ?: Regex("""\b20\d\d\s+(.+?)\s+(?:first|second)-round""").find(t)?.groupValues?.get(1)?.let { NewsGlossary.protect(it).teams.firstOrNull() }
        val prot = "protected" in lower && "unprotected" !in lower
        val unprot = "unprotected" in lower
        val count = Regex("""^(?:the\s+)?(a|an|one|two|three|four|five|\d+)\b""", RegexOption.IGNORE_CASE).find(t)?.groupValues?.get(1)?.lowercase()
            ?.let { words[it] ?: it.toIntOrNull() } ?: 1
        return when {
            "swap" in lower -> TradeAsset(AssetKind.SWAP, t, round = round, year = year, fromCode = from)
            round > 0 && ("pick" in lower || "selection" in lower || "rounder" in lower) ->
                TradeAsset(AssetKind.PICK, t, round = round, count = count, year = year, fromCode = from, isProtected = prot, isUnprotected = unprot)
            "cash" in lower -> TradeAsset(AssetKind.CASH, t)
            else -> names(t).firstOrNull()?.let { TradeAsset(AssetKind.PLAYER, t, name = it) } ?: TradeAsset(AssetKind.OTHER, t)
        }
    }

    internal fun splitAssets(s: String): List<String> =
        s.replace(Regex(""",?\s+and\s+"""), ", ").split(",").map { it.trim() }.filter { it.isNotBlank() }

    /** null = not a two-team trade we can describe (the caller falls back to plain translation) */
    fun parse(sentence: String): TradeInfo? {
        val text = core(sentence)
        val send = sending.find(text)
        val m = send ?: acquiring.find(text) ?: return null
        val a = NewsGlossary.protect(m.groups["a"]!!.value).teams.firstOrNull() ?: return null
        val b = NewsGlossary.protect(m.groups["b"]!!.value).teams.firstOrNull() ?: return null
        if (a == b) return null
        val sentTokens = splitAssets(m.groups["mid"]!!.value)
        val isNonPlayer = { x: String -> Regex("""pick|selection|rounder|swap|cash|round""", RegexOption.IGNORE_CASE).containsMatchIn(x) }
        val players = sentTokens.filterNot(isNonPlayer).flatMap { names(it) }
        val sent = sentTokens.filter(isNonPlayer).map(::asset).filter { it.kind != AssetKind.OTHER }
        val assets = m.groups["assets"]?.value?.let { splitAssets(it).map(::asset) } ?: emptyList()
        if (players.isEmpty() && assets.none { it.kind == AssetKind.PLAYER }) return null
        return TradeInfo(a, b, players, assets, sent)
    }
}

/**
 * The Hebrew sentence in the style you wrote:
 *   הסאנס מעבירים את ג'יילן גרין בטרייד לפליקנס תמורת דז'נטה מארי, בחירת סיבוב שני והחלפת בחירת סיבוב שני
 */
object TradeHebrew {
    private val roundName = mapOf(1 to "ראשון", 2 to "שני")
    private val countName = mapOf(2 to "שתי", 3 to "שלוש", 4 to "ארבע", 5 to "חמש")

    private fun team(code: String) = NewsGlossary.nicknamesHe[code] ?: TeamNames.he(code)

    fun pick(a: TradeAsset): String {
        val round = roundName[a.round] ?: ""
        val head = when {
            a.count <= 1 -> "בחירת סיבוב $round"
            else -> "${countName[a.count] ?: a.count.toString()} בחירות סיבוב $round"
        }
        return buildString {
            append(head)
            if (a.isProtected) append(" מוגנת")
            if (a.isUnprotected) append(" לא מוגנת")
            a.year?.let { append(" לשנת $it") }
            a.fromCode?.let { append(" (מ${TeamNames.he(it)})") }
        }
    }

    private fun asset(a: TradeAsset, name: (String) -> String): String = when (a.kind) {
        AssetKind.PLAYER -> name(a.name!!)
        AssetKind.PICK -> pick(a)
        AssetKind.SWAP -> "החלפת בחירת סיבוב ${roundName[a.round] ?: ""}".trim() + (a.year?.let { " לשנת $it" } ?: "")
        AssetKind.CASH -> "תשלום במזומן"
        AssetKind.OTHER -> a.raw
    }

    /** "A, B ו-C" the way Hebrew writes it: commas, and the last item gets a ו prefix */
    fun join(items: List<String>): String = when (items.size) {
        0 -> ""
        1 -> items[0]
        else -> items.dropLast(1).joinToString(", ") + " " + vav(items.last())
    }

    private fun vav(s: String) = if (s.firstOrNull()?.let { it in 'א'..'ת' } == true) "ו$s" else "ו-$s"

    fun compose(t: TradeInfo, name: (String) -> String): String {
        val from = NewsGlossary.withPrefix("", team(t.fromCode))
        val to = NewsGlossary.withPrefix("ל", team(t.toCode))
        // "את" only once, before the first player (learned from your correction): "את אארון גורדון, זק נייג'י, בחירת סיבוב ראשון ..."
        val sent = t.players.map { name(it) } + t.sentAssets.map { asset(it, name) }
        val moved = join(sent).let { if (t.players.isNotEmpty()) "את $it" else it }
        val back = join(t.assets.map { asset(it, name) })
        return buildString {
            append("$from מעבירים $moved בטרייד $to")
            if (back.isNotBlank()) append(" תמורת $back")
        }
    }
}
