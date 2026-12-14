package il.deni.tracker.news

import il.deni.tracker.domain.TeamNames
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/**
 * Makes machine translation behave: team names and Deni are swapped for opaque tokens before
 * translating, then replaced with the Hebrew names you want (nicknames file) afterwards.
 */
object NewsGlossary {
    /** (city, nickname) as ESPN writes them, by NBA tricode */
    val english: Map<String, Pair<String, String>> = mapOf(
        "ATL" to ("Atlanta" to "Hawks"), "BOS" to ("Boston" to "Celtics"), "BKN" to ("Brooklyn" to "Nets"),
        "CHA" to ("Charlotte" to "Hornets"), "CHI" to ("Chicago" to "Bulls"), "CLE" to ("Cleveland" to "Cavaliers"),
        "DAL" to ("Dallas" to "Mavericks"), "DEN" to ("Denver" to "Nuggets"), "DET" to ("Detroit" to "Pistons"),
        "GSW" to ("Golden State" to "Warriors"), "HOU" to ("Houston" to "Rockets"), "IND" to ("Indiana" to "Pacers"),
        "LAC" to ("LA" to "Clippers"), "LAL" to ("Los Angeles" to "Lakers"), "MEM" to ("Memphis" to "Grizzlies"),
        "MIA" to ("Miami" to "Heat"), "MIL" to ("Milwaukee" to "Bucks"), "MIN" to ("Minnesota" to "Timberwolves"),
        "NOP" to ("New Orleans" to "Pelicans"), "NYK" to ("New York" to "Knicks"), "OKC" to ("Oklahoma City" to "Thunder"),
        "ORL" to ("Orlando" to "Magic"), "PHI" to ("Philadelphia" to "76ers"), "PHX" to ("Phoenix" to "Suns"),
        "POR" to ("Portland" to "Trail Blazers"), "SAC" to ("Sacramento" to "Kings"), "SAS" to ("San Antonio" to "Spurs"),
        "TOR" to ("Toronto" to "Raptors"), "UTA" to ("Utah" to "Jazz"), "WAS" to ("Washington" to "Wizards"),
    )

    /** Hebrew nicknames (without ה), editable resource file. */
    val nicknamesHe: Map<String, String> by lazy {
        val text = NewsGlossary::class.java.classLoader!!.getResourceAsStream("team_nicknames_he.json")!!
            .bufferedReader(Charsets.UTF_8).use { it.readText() }
        val obj: JsonObject = Json.parseToJsonElement(text).jsonObject
        obj.filterKeys { !it.startsWith("_") }.mapValues { it.value.jsonPrimitive.content }
    }

    /** Extra spellings found in ESPN copy. */
    private val extraNames = mapOf(
        "Blazers" to "POR", "Sixers" to "PHI", "Cavs" to "CLE", "Mavs" to "DAL", "Wolves" to "MIN", "Clippers" to "LAC",
        "L.A. Clippers" to "LAC", "L.A. Lakers" to "LAL", "Trailblazers" to "POR",
    )

    private const val DENI = "XQDENIQX"
    private fun token(code: String) = "XQTEAM${code}QX"

    /** (regex, token) longest names first so "Portland Trail Blazers" wins over "Portland". */
    private val patterns: List<Pair<Regex, String>> by lazy {
        val names = ArrayList<Pair<String, String>>() // spelling -> code
        english.forEach { (code, cn) ->
            val (city, nick) = cn
            names += "$city $nick" to code
            names += nick to code
            names += city to code
        }
        extraNames.forEach { (spelling, code) -> names += spelling to code }
        // "LA" alone is ambiguous (Lakers or Clippers) so it is never replaced on its own
        names.filter { it.first != "LA" && it.first != "Los Angeles" }
            .sortedByDescending { it.first.length }
            .distinctBy { it.first }
            .map { (spelling, code) -> Regex("""\b${Regex.escape(spelling)}\b""") to token(code) }
    }

    private val deniRegex = Regex("""\b(Deni Avdija|Avdija)\b""")

    class Protected(val text: String, val teams: Set<String>, val deni: Boolean)

    fun protect(english: String): Protected {
        var t = english
        val used = LinkedHashSet<String>()
        var deni = false
        if (deniRegex.containsMatchIn(t)) { deni = true; t = deniRegex.replace(t, DENI) }
        for ((re, tok) in patterns) {
            if (re.containsMatchIn(t)) { t = re.replace(t, tok); used += tok.removePrefix("XQTEAM").removeSuffix("QX") }
        }
        return Protected(t, used, deni)
    }

    private val tokenRegex = Regex("""([בכלמושה]?)(XQTEAM([A-Z]{3})QX|XQDENIQX)""", RegexOption.IGNORE_CASE)

    /** Hebrew attaches prepositions to the word: ל+ה+X -> לX, מ+ה+X -> מהX, ו+ה+X -> והX ... */
    fun withPrefix(prefix: String, nickname: String): String = when (prefix) {
        "" -> "ה$nickname"
        "ל", "ב", "כ" -> "$prefix$nickname"
        "ה" -> "ה$nickname"
        else -> "${prefix}ה$nickname"
    }

    /** the translator sometimes lower-cases / eats letters of a token ("XQTeamsqx", "XQTeamLacx"): match loosely */
    private val looseToken = Regex("""([בכלמושה]?)(XQ\s?DENI\s?Q?X?|XQ\s?TEAM\s?([A-Za-z]{0,5}))""", RegexOption.IGNORE_CASE)

    fun restore(translated: String, teams: Set<String> = emptySet()): String {
        val left = ArrayList(teams) // teams of the sentence not yet placed
        return looseToken.replace(translated) { m ->
            val prefix = m.groupValues[1]
            if (m.groupValues[2].uppercase().replace(" ", "").startsWith("XQDENI")) {
                return@replace prefix.takeIf { it != "ה" }.orEmpty() + "דני אבדיה"
            }
            val letters = m.groupValues[3].uppercase().removeSuffix("X").removeSuffix("Q").removeSuffix("QX")
            val code = left.firstOrNull { letters.length >= 2 && it.startsWith(letters.take(3)) }
                ?: left.firstOrNull { letters.isNotEmpty() && it.startsWith(letters.take(1)) }
                ?: letters.takeIf { it.length == 3 && english.containsKey(it) }
                ?: left.firstOrNull()
                ?: return@replace m.value
            left.remove(code)
            withPrefix(prefix, nicknamesHe[code] ?: TeamNames.he(code))
        }
    }
}
