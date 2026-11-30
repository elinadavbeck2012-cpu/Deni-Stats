package il.deni.tracker.data.nba

import il.deni.tracker.data.*
import il.deni.tracker.domain.*
import kotlinx.serialization.json.JsonElement

/**
 * Backup source: NBA.com static "liveData" JSON on cdn.nba.com.
 *
 * NOTE: the sandbox this app was written in is blocked by NBA.com's Akamai edge (HTTP 403), so
 * these endpoints could NOT be called live during development. The parser follows NBA's public
 * schema and is covered by unit tests against a hand-written fixture. If NBA changes the format,
 * the app simply keeps using ESPN.
 *
 *  - schedule : /static/json/staticData/scheduleLeagueV2.json
 *  - today    : /static/json/liveData/scoreboard/todaysScoreboard_00.json
 *  - boxscore : /static/json/liveData/boxscore/boxscore_{gameId}.json  (players[].oncourt flag)
 *  - pbp      : /static/json/liveData/playbyplay/playbyplay_{gameId}.json
 */
class NbaSource(private val http: Http) : DataSource {
    override val name = "NBA.com"
    private val base = "https://cdn.nba.com/static/json"

    @Volatile private var scheduleCache: Pair<Long, JsonElement>? = null

    private suspend fun leagueSchedule(): JsonElement {
        scheduleCache?.let { (t, v) -> if (System.currentTimeMillis() - t < 10 * 60_000) return v }
        val v = parse(http.get("$base/staticData/scheduleLeagueV2.json"))
        scheduleCache = System.currentTimeMillis() to v
        return v
    }

    override suspend fun resolvePlayer(name: String): PlayerIdentity = throw UnsupportedBySource("NBA: resolvePlayer")
    override suspend fun currentTeam(player: PlayerIdentity): TeamRef = throw UnsupportedBySource("NBA: currentTeam")
    override suspend fun standings(season: Int): List<Standings> = throw UnsupportedBySource("NBA: standings")
    override suspend fun seasonAverages(player: PlayerIdentity, season: Int): SeasonAverages = throw UnsupportedBySource("NBA: averages")
    override suspend fun careerSeasons(player: PlayerIdentity): List<Int> = throw UnsupportedBySource("NBA: careerSeasons")
    override suspend fun careerGames(player: PlayerIdentity, season: Int): List<CareerGame> = throw UnsupportedBySource("NBA: gamelog")

    override suspend fun schedule(team: TeamRef, season: Int): List<GameSummary> =
        NbaParser.parseSchedule(leagueSchedule(), team.code)

    /** Find this game's NBA id (by tricodes + date) when we only know the ESPN game. */
    suspend fun nbaGameId(game: GameSummary): String? {
        game.nbaGameId?.let { return it }
        if (game.id.startsWith("nba:")) return game.id.removePrefix("nba:")
        return NbaParser.findGameId(leagueSchedule(), game)
    }

    override suspend fun gameDetail(game: GameSummary): GameDetail {
        val id = nbaGameId(game) ?: throw IllegalStateException("NBA.com: game not found in schedule")
        val box = parse(http.get("$base/liveData/boxscore/boxscore_$id.json"))
        return NbaParser.parseBoxscore(box, game, System.currentTimeMillis())
    }

    class Live(val flags: Map<String, Boolean>, val personId: String?)

    /**
     * Normalized-name -> on court?, from the NBA live boxscore `oncourt` flag (+ his NBA person id).
     * Returns null if the flag is not present (caller then uses play-by-play derivation).
     */
    suspend fun liveFlags(game: GameSummary, playerName: String): Live? {
        val id = nbaGameId(game) ?: return null
        val box = parse(http.get("$base/liveData/boxscore/boxscore_$id.json"))
        val flags = NbaParser.onCourtFlags(box) ?: return null
        return Live(flags, NbaParser.findPersonId(box, playerName))
    }

    /** First launch: find his NBA personId from the most recent finished boxscore of his team. */
    suspend fun findPersonId(playerName: String, teamCode: String): String? {
        val last = NbaParser.parseSchedule(leagueSchedule(), teamCode)
            .lastOrNull { it.status == GameStatus.FINAL } ?: return null
        val box = parse(http.get("$base/liveData/boxscore/boxscore_${last.nbaGameId}.json"))
        return NbaParser.findPersonId(box, playerName)
    }
}
