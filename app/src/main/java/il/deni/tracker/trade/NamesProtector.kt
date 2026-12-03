package il.deni.tracker.trade

import il.deni.tracker.news.NewsGlossary

/**
 * Player names must NEVER go through machine translation ("Green" -> "ירוק"). Before a report is translated
 * the names are swapped for opaque tokens, afterwards they are written in Hebrew letters the way they sound.
 */
object NamesProtector {
    class Result(val text: String, val hebrew: Map<String, String>)

    private val stop = setOf(
        "The", "Sources", "ESPN", "NBA", "Cup", "Monday", "Tuesday", "Wednesday", "Thursday", "Friday", "Saturday", "Sunday",
        "January", "February", "March", "April", "May", "June", "July", "August", "September", "October", "November", "December",
        "Sports", "Association", "Basketball", "Draft", "Finals", "League", "Conference", "Western", "Eastern", "All", "Star", "Game",
        "Trail", "Golden", "State", "New", "Los", "San", "Oklahoma", "City", "Salt", "Lake", "Las", "Vegas", "Klutch", "Rich",
    )
    private val pair = Regex("""\b([A-Z][a-z'’]{2,})\s+([A-Z][a-z'’]{2,})\b""")

    /** [athletes]: the players ESPN tagged on the article (their surnames are protected too). */
    fun protect(text: String, athletes: List<AthleteRef>, resolve: (String) -> String): Result {
        var t = text
        val map = LinkedHashMap<String, String>()
        var n = 0
        fun put(he: String): String { val k = "XQPLAYER${n++}QX"; map[k] = he; return k }

        // full names of tagged players first (longest first), then their surnames on their own ("Green ...")
        for (a in athletes.sortedByDescending { it.name.length }) {
            val he = resolve(a.name)
            if (t.contains(a.name)) t = t.replace(a.name, put(he))
        }
        for (a in athletes) {
            val sur = a.name.trim().split(" ").lastOrNull()?.trim('.', ',') ?: continue
            if (sur.length >= 4 && sur !in stop && Regex("""\b${Regex.escape(sur)}\b""").containsMatchIn(t)) {
                val heSur = resolve(a.name).split(" ").let { p -> p.lastOrNull { it != "ג'וניור" && it != "סניור" } ?: p.last() }
                t = Regex("""\b${Regex.escape(sur)}\b""").replace(t, put(heSur))
            }
        }
        // any other "First Last" that is not a team or a calendar / league word
        t = pair.replace(t) { m ->
            val a = m.groupValues[1]; val b = m.groupValues[2]
            if (a in stop || b in stop || m.value.startsWith("XQ") || NewsGlossary.protect(m.value).teams.isNotEmpty()) m.value else put(resolve(m.value))
        }
        return Result(t, map)
    }

    fun restore(translated: String, r: Result): String =
        Regex("""XQPLAYER\d+QX""", RegexOption.IGNORE_CASE).replace(translated) { m -> r.hebrew[m.value.uppercase()] ?: m.value }
}
