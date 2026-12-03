package il.deni.tracker.gameday

import il.deni.tracker.domain.*
import kotlinx.serialization.Serializable

enum class GameDayTimingMode(val label: String) { BEFORE("כמה זמן לפני המשחק"), CLOCK("בשעה קבועה") }

@Serializable
data class GameDaySettings(
    val enabled: Boolean = true,
    /** minutes before tip-off: 6 h 5 min = 365 */
    val leadMinutes: Int = 365,
    /** BEFORE = [leadMinutes] before tip-off; CLOCK = at the same clock time ([clockHour]:[clockMinute], Israel time) every game day */
    val timing: GameDayTimingMode = GameDayTimingMode.BEFORE,
    val clockHour: Int = 20,
    val clockMinute: Int = 0,
    val messageHeader: String = "גיים דיי🏀🇮🇱:",
    /** the look of the graphic: template, colours, what to show */
    val style: GameDayStyle = GameDayStyle(),
)

/** ESPN team logo URLs (the same pattern ESPN uses everywhere; "-dark" versions are made for dark backgrounds). */
object TeamLogos {
    private val espnAbbr = mapOf("GSW" to "gs", "NOP" to "no", "NYK" to "ny", "SAS" to "sa", "UTA" to "utah", "WAS" to "wsh")

    fun candidates(code: String): List<String> {
        val a = espnAbbr[code] ?: code.lowercase()
        return listOf("https://a.espncdn.com/i/teamlogos/nba/500-dark/$a.png", "https://a.espncdn.com/i/teamlogos/nba/500/$a.png")
    }
}

/** The WhatsApp text for game day. */
object GameDayMessage {
    fun format(game: GameSummary, myCode: String, s: GameDaySettings): String {
        val mine = game.side(myCode) ?: game.home
        val opp = game.opponentOf(mine.team.code) ?: game.away
        val home = game.home.team.code == mine.team.code
        val lines = ArrayList<String>()
        lines += "*${s.messageHeader}*"
        lines += "${TeamNames.he(mine.team)} - ${TeamNames.he(opp.team)}"
        lines += "📅 ${Time.day(game.startUtcMs)}"
        lines += "🕒 ${Time.hour(game.startUtcMs)} (שעון ישראל)"
        lines += if (home) "🏠 משחק בית" else "✈️ משחק חוץ"
        if (game.stage != Stage.REGULAR) lines += "🏆 ${Hebrew.stageLabel(game.stage, game.stageNote)}"
        return lines.joinToString("\n")
    }

    fun notificationText(game: GameSummary, myCode: String): String {
        val mine = game.side(myCode) ?: game.home
        val opp = game.opponentOf(mine.team.code) ?: game.away
        return "${TeamNames.he(mine.team)} נגד ${TeamNames.he(opp.team)} · ${Time.hour(game.startUtcMs)} (שעון ישראל)"
    }
}

/** When the game-day notification fires. Pure, so it can be unit tested. */
object GameDayTiming {
    /** a clock time must be at least this long before tip-off, otherwise the previous day's time is used */
    private const val MIN_GAP_MS = 15 * 60_000L

    fun fireTime(startUtcMs: Long, s: GameDaySettings): Long = when (s.timing) {
        GameDayTimingMode.BEFORE -> startUtcMs - s.leadMinutes * 60_000L
        GameDayTimingMode.CLOCK -> {
            // the latest HH:mm (Israel time) that is still before the game: a 03:00 game with 20:00 -> 20:00 the evening before
            val start = il.deni.tracker.domain.Time.israel(startUtcMs)
            var c = start.toLocalDate().atTime(s.clockHour.coerceIn(0, 23), s.clockMinute.coerceIn(0, 59)).atZone(il.deni.tracker.domain.Time.ISRAEL)
            if (c.toInstant().toEpochMilli() > startUtcMs - MIN_GAP_MS) c = c.minusDays(1)
            c.toInstant().toEpochMilli()
        }
    }

    fun label(s: GameDaySettings): String = when (s.timing) {
        GameDayTimingMode.BEFORE -> {
            val h = s.leadMinutes / 60; val m = s.leadMinutes % 60
            (when { h == 0 -> "$m דק׳"; m == 0 -> "$h שעות"; else -> "$h שעות ו-$m דק׳" }) + " לפני המשחק"
        }
        GameDayTimingMode.CLOCK -> "בשעה %02d:%02d (שעון ישראל)".format(s.clockHour, s.clockMinute)
    }
}
