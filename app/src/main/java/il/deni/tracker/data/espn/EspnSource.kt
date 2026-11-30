package il.deni.tracker.data.espn

import il.deni.tracker.data.*
import il.deni.tracker.domain.*
import java.net.URLEncoder

/**
 * Primary source: ESPN's unofficial public JSON API. All endpoints below were verified with real
 * calls (see docs in README): site.api.espn.com / site.web.api.espn.com.
 */
class EspnSource(
    private val http: Http,
    private val now: () -> Long = System::currentTimeMillis,
) : DataSource {
    override val name = "ESPN"

    private val site = "https://site.api.espn.com/apis/site/v2/sports/basketball/nba"
    private val web = "https://site.web.api.espn.com/apis/common/v3/sports/basketball/nba"

    override suspend fun resolvePlayer(name: String): PlayerIdentity {
        val q = URLEncoder.encode(name, "UTF-8")
        val res = parse(http.get("https://site.web.api.espn.com/apis/common/v3/search?query=$q&limit=5&type=player&sport=basketball&league=nba"))
        val hit = res["items"].arr().firstOrNull {
            it["type"].str() == "player" && normName(it["displayName"].str() ?: "") == normName(name)
        } ?: throw IllegalStateException("ESPN: player '$name' not found")
        val id = hit["id"].str()!!
        val ident = PlayerIdentity(id, null, hit["displayName"].str() ?: name, TeamRef("", "", ""))
        return ident.copy(team = currentTeam(ident))
    }

    override suspend fun currentTeam(player: PlayerIdentity): TeamRef {
        val a = parse(http.get("$web/athletes/${player.espnId}"))["athlete"]
        val t = a["team"] ?: throw IllegalStateException("ESPN: athlete has no team (free agent?)")
        val abbr = t["abbreviation"].str() ?: throw IllegalStateException("ESPN: athlete team without abbreviation")
        return TeamRef(TeamNames.canonicalCode(abbr), t["id"].str() ?: "", t["displayName"].str() ?: abbr)
    }

    override suspend fun schedule(team: TeamRef, season: Int): List<GameSummary> {
        require(team.espnId.isNotBlank()) { "ESPN team id missing" }
        val all = LinkedHashMap<String, GameSummary>()
        var regularOk = false
        // 2 = regular season (+ NBA Cup), 5 = play-in, 3 = playoffs. Empty/failed extras are normal.
        for (type in listOf(2, 5, 3)) {
            try {
                val games = EspnParser.parseSchedule(parse(http.get("$site/teams/${team.espnId}/schedule?season=$season&seasontype=$type")))
                if (type == 2) regularOk = true
                games.forEach { all[it.id] = it }
            } catch (e: Exception) {
                if (type == 2) throw e
            }
        }
        check(regularOk)
        return all.values.sortedBy { it.startUtcMs }
    }

    override suspend fun gameDetail(game: GameSummary): GameDetail {
        if (game.id.startsWith("nba:")) throw UnsupportedBySource("ESPN cannot load NBA-only game ids")
        return EspnParser.parseGameDetail(parse(http.get("$site/summary?event=${game.id}")), game, now())
    }

    override suspend fun standings(season: Int): List<Standings> =
        EspnParser.parseStandings(parse(http.get("https://site.api.espn.com/apis/v2/sports/basketball/nba/standings?season=$season")))

    override suspend fun seasonAverages(player: PlayerIdentity, season: Int): SeasonAverages =
        EspnParser.parseAverages(parse(http.get("$web/athletes/${player.espnId}/stats")), season)

    override suspend fun careerSeasons(player: PlayerIdentity): List<Int> =
        EspnParser.parseCareerSeasons(parse(http.get("$web/athletes/${player.espnId}/stats")))

    override suspend fun careerGames(player: PlayerIdentity, season: Int): List<CareerGame> =
        EspnParser.parseGamelog(parse(http.get("$web/athletes/${player.espnId}/gamelog?season=$season")), season)
}
