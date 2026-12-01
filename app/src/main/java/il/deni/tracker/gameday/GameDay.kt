package il.deni.tracker.gameday

import il.deni.tracker.data.*
import il.deni.tracker.domain.*
import il.deni.tracker.news.EspnNewsParser
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement

@Serializable
data class GameDaySettings(
    val enabled: Boolean = true,
    /** minutes before tip-off: 6 h 5 min = 365 */
    val leadMinutes: Int = 365,
    val messageHeader: String = "גיים דיי🏀🇮🇱:",
    val imageLabel: String = "GAME DAY",
    val useDeniPhoto: Boolean = true,
)

/** ESPN team logo URLs (the same pattern ESPN uses everywhere; "-dark" versions are made for dark backgrounds). */
object TeamLogos {
    private val espnAbbr = mapOf("GSW" to "gs", "NOP" to "no", "NYK" to "ny", "SAS" to "sa", "UTA" to "utah", "WAS" to "wsh")

    fun candidates(code: String): List<String> {
        val a = espnAbbr[code] ?: code.lowercase()
        return listOf("https://a.espncdn.com/i/teamlogos/nba/500-dark/$a.png", "https://a.espncdn.com/i/teamlogos/nba/500/$a.png")
    }
}

/** Picks a recent ESPN photo of Deni from the team news feed. */
object DeniPhoto {
    class Result(val photoUrls: List<String>, val headshotUrl: String)

    fun headshot(espnId: String) = "https://a.espncdn.com/i/headshots/nba/players/full/$espnId.png"

    /**
     * Newest article tagged with the player that has a plain editorial photo ("header" image).
     * For the latest game this is typically the game story / injury report with a Getty photo.
     */
    fun pick(teamNews: JsonElement, espnId: String): Result {
        val urls = ArrayList<String>()
        teamNews["articles"].arr()
            .filter { a -> a["categories"].arr().any { it["athleteId"].str() == espnId } }
            .sortedByDescending { it["published"].str() ?: "" }
            .forEach { a ->
                a["images"].arr().filter { it["type"].str() == "header" }.mapNotNull { it["url"].str() }.firstOrNull()
                    ?.let { urls += EspnNewsParser.imageCandidates(it) }
            }
        return Result(urls.distinct(), headshot(espnId))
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

/** Layout of the game-day graphic as fractions of the canvas (pure, so it can be tested). */
object GameDayLayout {
    const val W = 1080
    const val H = 1350
    const val PANEL_TOP = 0.50f
    const val SIDE = 0.06f

    /** panel bottom leaves room for the banner strip */
    fun panelBottom(bannerHeightPct: Int) = 1f - bannerHeightPct.coerceIn(5, 30) / 100f - 0.025f
}
