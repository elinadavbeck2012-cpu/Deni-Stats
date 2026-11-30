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
    ): String {
        val out = StringBuilder()
        out.append(teamHe).append(" - ").append(opponentHe).append('\n')
        out.append(teamScore).append(RLM).append('-').append(RLM).append(opponentScore).append('\n')

        if (line == null || !line.played) {
            out.append("*דני לא שיחק הלילה*")
            return out.toString()
        }

        out.append("*דני במשחק היום🇮🇱🔥:*").append('\n')
        out.append('\n')

        val lines = ArrayList<String>()
        lines += stat(line.minutes, "דקה", "דקות")
        lines += stat(line.pts, "נקודה", "נקודות", highs?.let { mark(line.pts, it, StatMaxes::pts) } ?: "")
        counting(lines, line.reb, "ריבאונד", "ריבאונדים", highs, StatMaxes::reb)
        counting(lines, line.ast, "אסיסט", "אסיסטים", highs, StatMaxes::ast)
        counting(lines, line.stl, "חטיפה", "חטיפות", highs, StatMaxes::stl)
        counting(lines, line.blk, "חסימה", "חסימות", highs, StatMaxes::blk)
        shooting(lines, line.fgm, line.fga, "מהשדה")
        shooting(lines, line.tpm, line.tpa, "מהשלוש")
        shooting(lines, line.ftm, line.fta, "מהקו")
        counting(lines, line.tov, "איבוד", "איבודים", null, null)
        line.plusMinus?.takeIf { it != 0 }?.let {
            lines += if (it > 0) "פלוס/מינוס $it+" else "פלוס/מינוס ${-it}-"
        }
        if (teamWins != null && teamLosses != null) {
            // numbers are swapped on purpose: in WhatsApp's RTL layout this displays as wins-losses
            lines += "מאזן ${teamHe}: $teamLosses$RLM-$RLM$teamWins"
        }

        out.append(lines.joinToString("\n") { " _${it}_" })
        return out.toString()
    }

    private fun stat(n: Int, singular: String, plural: String, suffix: String = ""): String =
        // exactly one: just the noun ("אסיסט"), no number
        "${if (n == 1) singular else "$n $plural"}$suffix"

    private fun counting(
        lines: MutableList<String>, n: Int, singular: String, plural: String,
        highs: Highs?, sel: ((StatMaxes) -> Int)?,
    ) {
        if (n == 0) return
        val suffix = if (highs != null && sel != null) mark(n, highs, sel) else ""
        lines += stat(n, singular, plural, suffix)
    }

    private fun shooting(lines: MutableList<String>, made: Int, att: Int, label: String) {
        if (att <= 0) return
        lines += "$made/$att $label - ${percent(made, att)}%"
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
        }
        return ""
    }
}
