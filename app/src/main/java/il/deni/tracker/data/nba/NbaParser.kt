package il.deni.tracker.data.nba

import il.deni.tracker.data.*
import il.deni.tracker.domain.*
import kotlinx.serialization.json.JsonElement

object NbaParser {
    private fun status(code: Int?): GameStatus = when (code) {
        2 -> GameStatus.LIVE
        3 -> GameStatus.FINAL
        else -> GameStatus.SCHEDULED
    }

    private fun stage(gameId: String, label: String?): Stage = when {
        gameId.startsWith("001") -> Stage.PRESEASON
        gameId.startsWith("004") -> Stage.PLAYOFFS
        gameId.startsWith("005") -> Stage.PLAY_IN
        gameId.startsWith("006") -> Stage.CUP
        label?.contains("Cup", true) == true -> Stage.CUP
        else -> Stage.REGULAR
    }

    private fun side(t: JsonElement?, final: Boolean): Side {
        val code = TeamNames.canonicalCode(t["teamTricode"].str() ?: "???")
        val w = t["wins"].int(); val l = t["losses"].int()
        return Side(
            TeamRef(code, "", listOfNotNull(t["teamCity"].str(), t["teamName"].str()).joinToString(" ")),
            t["score"].int()?.takeIf { it > 0 || final },
            if (w != null && l != null) "$w-$l" else null,
        )
    }

    fun parseSchedule(root: JsonElement, teamCode: String): List<GameSummary> {
        val out = ArrayList<GameSummary>()
        for (day in root.path("leagueSchedule", "gameDates").arr()) {
            for (g in day["games"].arr()) {
                val h = g["homeTeam"]; val a = g["awayTeam"]
                val hc = TeamNames.canonicalCode(h["teamTricode"].str() ?: continue)
                val ac = TeamNames.canonicalCode(a["teamTricode"].str() ?: continue)
                if (hc != teamCode && ac != teamCode) continue
                val id = g["gameId"].str() ?: continue
                val st = status(g["gameStatus"].int())
                out += GameSummary(
                    id = "nba:$id",
                    nbaGameId = id,
                    startUtcMs = Time.parseIso(g["gameDateTimeUTC"].str() ?: continue),
                    status = st,
                    statusText = g["gameStatusText"].str() ?: "",
                    home = side(h, st == GameStatus.FINAL),
                    away = side(a, st == GameStatus.FINAL),
                    stage = stage(id, g["gameLabel"].str()),
                    stageNote = g["gameSubLabel"].str()?.takeIf { it.isNotBlank() } ?: g["gameLabel"].str(),
                    venue = g["arenaName"].str(),
                )
            }
        }
        return out.sortedBy { it.startUtcMs }
    }

    /** Same two teams within +-36h of the ESPN game's start. */
    fun findGameId(root: JsonElement, game: GameSummary): String? {
        for (day in root.path("leagueSchedule", "gameDates").arr()) {
            for (g in day["games"].arr()) {
                val hc = TeamNames.canonicalCode(g["homeTeam"]["teamTricode"].str() ?: continue)
                val ac = TeamNames.canonicalCode(g["awayTeam"]["teamTricode"].str() ?: continue)
                if (hc != game.home.team.code || ac != game.away.team.code) continue
                val t = runCatching { Time.parseIso(g["gameDateTimeUTC"].str() ?: "") }.getOrNull() ?: continue
                if (kotlin.math.abs(t - game.startUtcMs) < 36 * 3600_000L) return g["gameId"].str()
            }
        }
        return null
    }

    /** "PT05M30.00S" -> "5:30", "PT00M04.30S" -> "4.3" */
    fun clock(iso: String?): String {
        val m = Regex("PT(\\d+)M(\\d+)(?:\\.(\\d+))?S").matchEntire(iso ?: "") ?: return ""
        val min = m.groupValues[1].toInt()
        val sec = m.groupValues[2].toInt()
        val tenth = m.groupValues[3].take(1).ifEmpty { "0" }
        return if (min == 0 && sec < 10) "$sec.$tenth" else "%d:%02d".format(min, sec)
    }

    private fun minutesOf(iso: String?): Int =
        Regex("PT(\\d+)M").find(iso ?: "")?.groupValues?.get(1)?.toIntOrNull() ?: 0

    fun parseBoxscore(root: JsonElement, base: GameSummary, nowMs: Long): GameDetail {
        val g = root["game"] ?: throw IllegalStateException("NBA boxscore: no game")
        val st = status(g["gameStatus"].int())
        val players = ArrayList<PlayerLine>()
        var sawFlag = false
        fun team(t: JsonElement?): String {
            val code = TeamNames.canonicalCode(t["teamTricode"].str() ?: "???")
            for (p in t["players"].arr()) {
                val s = p["statistics"]
                val onField = p["oncourt"].str()
                if (onField != null) sawFlag = true
                val inactive = p["status"].str() == "INACTIVE" || p["played"].str() == "0"
                players += PlayerLine(
                    nbaId = p["personId"].str(),
                    name = p["name"].str() ?: "?",
                    teamCode = code,
                    starter = p["starter"].str() == "1",
                    dnp = inactive,
                    dnpReason = p["notPlayingReason"].str(),
                    onCourt = if (st == GameStatus.LIVE && onField != null) onField == "1" else null,
                    minutes = minutesOf(s["minutes"].str()),
                    pts = s["points"].int() ?: 0,
                    reb = s["reboundsTotal"].int() ?: 0,
                    oreb = s["reboundsOffensive"].int() ?: 0,
                    dreb = s["reboundsDefensive"].int() ?: 0,
                    ast = s["assists"].int() ?: 0,
                    stl = s["steals"].int() ?: 0,
                    blk = s["blocks"].int() ?: 0,
                    tov = s["turnovers"].int() ?: 0,
                    pf = s["foulsPersonal"].int() ?: 0,
                    fgm = s["fieldGoalsMade"].int() ?: 0, fga = s["fieldGoalsAttempted"].int() ?: 0,
                    tpm = s["threePointersMade"].int() ?: 0, tpa = s["threePointersAttempted"].int() ?: 0,
                    ftm = s["freeThrowsMade"].int() ?: 0, fta = s["freeThrowsAttempted"].int() ?: 0,
                    plusMinus = s["plusMinusPoints"].int(),
                )
            }
            return code
        }
        team(g["homeTeam"]); team(g["awayTeam"])
        val hs = g["homeTeam"]["score"].int(); val aws = g["awayTeam"]["score"].int()
        val period = g["period"].int() ?: base.period
        val clock = if (st == GameStatus.LIVE) clock(g["gameClock"].str()) else ""
        val summary = base.copy(
            status = st,
            period = period,
            clock = clock,
            onBreak = st == GameStatus.LIVE && clock.isEmpty(),
            home = base.home.copy(score = hs ?: base.home.score),
            away = base.away.copy(score = aws ?: base.away.score),
        )
        return GameDetail(
            summary, players,
            if (st == GameStatus.LIVE && sawFlag) OnCourtMethod.NBA_FLAG else OnCourtMethod.UNKNOWN,
            "NBA.com", nowMs,
        )
    }

    fun onCourtFlags(root: JsonElement): Map<String, Boolean>? {
        val out = HashMap<String, Boolean>()
        for (side in listOf("homeTeam", "awayTeam")) {
            for (p in root.path("game", side, "players").arr()) {
                val f = p["oncourt"].str() ?: continue
                out[normName(p["name"].str() ?: continue)] = f == "1"
            }
        }
        return out.takeIf { it.isNotEmpty() }
    }

    fun findPersonId(root: JsonElement, playerName: String): String? {
        val want = normName(playerName)
        for (side in listOf("homeTeam", "awayTeam")) {
            for (p in root.path("game", side, "players").arr()) {
                if (normName(p["name"].str() ?: "") == want) return p["personId"].str()
            }
        }
        return null
    }
}
