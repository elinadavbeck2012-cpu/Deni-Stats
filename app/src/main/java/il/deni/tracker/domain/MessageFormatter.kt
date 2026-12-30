package il.deni.tracker.domain

/**
 * Builds the WhatsApp message. The format is specified exactly by the user:
 * - RLM (U+200F) around the hyphen in scores and in the record,
 * - header wrapped in *...*, every stat line is " _..._" (one leading space),
 * - zero-valued counting stats are hidden, shooting lines shown when attempts > 0.
 */
object MessageFormatter {
    const val RLM = "‏"

    private const val RECORD_CAREER = " (שיא קריירה)"
    private const val RECORD_TIE = " (השוואת שיא קריירה)"
    private const val RECORD_SEASON = " (שיא עונתי)"
    private const val RECORD_SEASON_TIE = " (השווה שיא עונתי)"

    /** Seasons highs are not marked during the first 5 games of the season. */
    private const val SEASON_HIGH_MIN_GAME = 6

    fun format(
        teamHe: String,
        opponentHe: String,
        teamScore: Int,
        opponentScore: Int,
        teamWins: Int?,
        teamLosses: Int?,
        line: PlayerLine?,
        highs: Highs? = null,
        style: MessageStyle = MessageStyle.CLASSIC,
    ): String {
        val out = ArrayList<String>()
        out += "$teamHe - $opponentHe"
        out += "$teamScore$RLM-$RLM$opponentScore"

        if (line == null || !line.played) {
            out += style.headerWrap.apply(style.dnpText)
            return out.joinToString("\n")
        }

        val h = if (style.showMarks) highs else null
        if (style.frameTop.isNotEmpty()) out += style.frameTop
        out += style.headerWrap.apply(style.headerText)
        if (style.showDoubles) doubleLabel(line)?.let { out += style.headerWrap.apply(it) }
        out += ""

        val items = ArrayList<Pair<StatKey, String>>()
        items += StatKey.MIN to stat(line.minutes, "דקה", "דקות")
        items += StatKey.PTS to stat(line.pts, "נקודה", "נקודות", h?.let { mark(line.pts, it, StatMaxes::pts) } ?: "")
        counting(items, StatKey.REB, line.reb, "ריבאונד", "ריבאונדים", h, StatMaxes::reb)
        counting(items, StatKey.AST, line.ast, "אסיסט", "אסיסטים", h, StatMaxes::ast)
        counting(items, StatKey.STL, line.stl, "חטיפה", "חטיפות", h, StatMaxes::stl)
        counting(items, StatKey.BLK, line.blk, "חסימה", "חסימות", h, StatMaxes::blk)
        shooting(items, StatKey.FG, line.fgm, line.fga, "מהשדה")
        shooting(items, StatKey.TPT, line.tpm, line.tpa, "מהשלוש")
        shooting(items, StatKey.FT, line.ftm, line.fta, "מהקו")
        counting(items, StatKey.TOV, line.tov, "איבוד", "איבודים", null, null)
        line.plusMinus?.takeIf { it != 0 }?.let {
            items += StatKey.PM to (if (it > 0) "פלוס/מינוס $it+" else "פלוס/מינוס ${-it}-")
        }
        if (style.showRecord && teamWins != null && teamLosses != null) {
            // numbers are swapped on purpose: in WhatsApp's RTL layout this displays as wins-losses
            items += StatKey.REC to "מאזן ${teamHe}: $teamLosses$RLM-$RLM$teamWins"
        }

        fun decorated(key: StatKey, text: String): String = when (style.icons) {
            IconMode.NONE -> text
            IconMode.BULLET -> "• $text"
            IconMode.EMOJI -> {
                val icon = if (key == StatKey.PM && text.endsWith("-")) "📉" else key.emoji
                "$icon $text"
            }
        }

        when (style.layout) {
            Layout.LIST -> items.forEach { (k, t) -> out += style.linePrefix + style.lineWrap.apply(decorated(k, t)) }
            Layout.COMPACT -> {
                val groups = listOf(
                    listOf(StatKey.MIN, StatKey.PTS, StatKey.REB, StatKey.AST, StatKey.STL, StatKey.BLK),
                    listOf(StatKey.FG, StatKey.TPT, StatKey.FT),
                    listOf(StatKey.TOV, StatKey.PM),
                    listOf(StatKey.REC),
                )
                for (g in groups) {
                    val parts = items.filter { it.first in g }.map { (k, t) -> if (style.icons == IconMode.EMOJI) decorated(k, t) else t }
                    if (parts.isNotEmpty()) out += style.linePrefix + style.lineWrap.apply(parts.joinToString(" · "))
                }
            }
            Layout.MONO -> {
                out += "```"
                items.forEach { (k, t) -> out += decorated(k, t) }
                out += "```"
            }
        }
        if (style.frameBottom.isNotEmpty()) out += style.frameBottom
        return out.joinToString("\n")
    }

    fun quarterTitle(q: Int) = when (q) { 1 -> "סיכום רבע ראשון"; 2 -> "סיכום מחצית"; 3 -> "סיכום רבע שלישי"; else -> "סיכום רבע $q" }

    /** Categories with 10+ among points, rebounds, assists, steals, blocks. */
    fun doubleLabel(p: PlayerLine): String? = when (listOf(p.pts, p.reb, p.ast, p.stl, p.blk).count { it >= 10 }) {
        0, 1 -> null
        2 -> "דאבל דאבל"
        3 -> "טריפל דאבל"
        else -> "קוואדרופל דאבל"
    }

    private fun stat(n: Int, singular: String, plural: String, suffix: String = ""): String =
        // exactly one: just the noun ("אסיסט"), no number
        "${if (n == 1) singular else "$n $plural"}$suffix"

    private fun counting(
        items: MutableList<Pair<StatKey, String>>, key: StatKey, n: Int, singular: String, plural: String,
        highs: Highs?, sel: ((StatMaxes) -> Int)?,
    ) {
        if (n == 0) return
        val suffix = if (highs != null && sel != null) mark(n, highs, sel) else ""
        items += key to stat(n, singular, plural, suffix)
    }

    private fun shooting(items: MutableList<Pair<StatKey, String>>, key: StatKey, made: Int, att: Int, label: String) {
        if (att <= 0) return
        items += key to "$made/$att $label - ${percent(made, att)}%"
    }

    /** One decimal, half-up, ".0" dropped. Integer math so 12.5 / 6.25 style edge cases are exact. */
    fun percent(made: Int, att: Int): String {
        if (att <= 0) return "0"
        val tenths = (made * 2000L + att) / (2L * att) // round(made*1000/att) half-up
        return if (tenths % 10 == 0L) "${tenths / 10}" else "${tenths / 10}.${tenths % 10}"
    }

    private fun mark(value: Int, h: Highs, sel: (StatMaxes) -> Int): String {
        if (value <= 0) return ""
        h.career?.let { c ->
            val max = sel(c)
            if (value > max) return RECORD_CAREER
            if (value == max) return RECORD_TIE
        }
        h.season?.let { s ->
            if (h.seasonGameNumber >= SEASON_HIGH_MIN_GAME && value > sel(s)) return RECORD_SEASON
            if (h.seasonGameNumber >= SEASON_HIGH_MIN_GAME && value == sel(s) && value >= 3) return RECORD_SEASON_TIE
        }
        return ""
    }
}
