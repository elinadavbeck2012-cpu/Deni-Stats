package il.deni.tracker.gameday

import il.deni.tracker.domain.*
import kotlinx.serialization.Serializable

@Serializable
data class GameDaySettings(
    val enabled: Boolean = true,
    /** minutes before tip-off: 6 h 5 min = 365 */
    val leadMinutes: Int = 365,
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
