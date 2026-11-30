package il.deni.tracker.domain

import kotlinx.serialization.Serializable

/** Teams are identified by the canonical NBA tricode (GSW, NOP, ...), whatever the data source says. */
@Serializable
data class TeamRef(
    val code: String,
    val espnId: String = "",
    val name: String = "",
    val logo: String? = null,
)

enum class GameStatus { SCHEDULED, LIVE, FINAL, POSTPONED, CANCELED }

enum class Stage { REGULAR, CUP, PLAY_IN, PLAYOFFS, PRESEASON }

@Serializable
data class Side(val team: TeamRef, val score: Int? = null, val record: String? = null)

@Serializable
data class GameSummary(
    val id: String,
    val startUtcMs: Long,
    val status: GameStatus,
    val statusText: String = "",
    val period: Int = 0,
    val clock: String = "",
    /** true while the game is paused between quarters / at halftime */
    val onBreak: Boolean = false,
    val home: Side,
    val away: Side,
    val stage: Stage = Stage.REGULAR,
    val stageNote: String? = null,
    val venue: String? = null,
    val nbaGameId: String? = null,
) {
    fun side(teamCode: String): Side? = listOf(home, away).firstOrNull { it.team.code == teamCode }
    fun opponentOf(teamCode: String): Side? = listOf(home, away).firstOrNull { it.team.code != teamCode }
    fun involves(teamCode: String) = home.team.code == teamCode || away.team.code == teamCode
}

@Serializable
data class PlayerLine(
    val espnId: String? = null,
    val nbaId: String? = null,
    val name: String,
    val teamCode: String,
    val starter: Boolean = false,
    val dnp: Boolean = false,
    val dnpReason: String? = null,
    /** null = unknown */
    val onCourt: Boolean? = null,
    val ejected: Boolean = false,
    val minutes: Int = 0,
    val pts: Int = 0,
    val reb: Int = 0,
    val oreb: Int = 0,
    val dreb: Int = 0,
    val ast: Int = 0,
    val stl: Int = 0,
    val blk: Int = 0,
    val tov: Int = 0,
    val pf: Int = 0,
    val fgm: Int = 0,
    val fga: Int = 0,
    val tpm: Int = 0,
    val tpa: Int = 0,
    val ftm: Int = 0,
    val fta: Int = 0,
    val plusMinus: Int? = null,
) {
    private val anyStat get() = pts + reb + ast + stl + blk + tov + pf + fga + fta + tpa > 0

    /** Did he actually take part in the game? */
    val played: Boolean get() = !dnp && (minutes > 0 || anyStat)
}

enum class OnCourtMethod { NBA_FLAG, ESPN_PBP_DERIVED, UNKNOWN }

@Serializable
data class GameDetail(
    val summary: GameSummary,
    val players: List<PlayerLine>,
    val onCourtMethod: OnCourtMethod = OnCourtMethod.UNKNOWN,
    val source: String = "",
    val fetchedAtMs: Long = 0,
) {
    fun playersOf(teamCode: String) = players.filter { it.teamCode == teamCode }
}

@Serializable
data class StandingRow(
    val team: TeamRef,
    val wins: Int,
    val losses: Int,
    val seed: Int,
    val gamesBehind: String = "",
    val streak: String = "",
    val lastTen: String = "",
)

@Serializable
data class Standings(val conference: String, val rows: List<StandingRow>)

@Serializable
data class SeasonAverages(
    val season: Int,
    val teamCode: String = "",
    /** label (GP, MIN, PTS, REB, AST, STL, BLK, TO, FG%, 3P%, FT%, ...) -> display value */
    val values: Map<String, String>,
)

/** Who we are tracking. Stored once, refreshed when he changes teams. */
@Serializable
data class PlayerIdentity(
    val espnId: String,
    val nbaId: String? = null,
    val name: String,
    val team: TeamRef,
)

@Serializable
data class CareerGame(
    val eventId: String,
    val season: Int,
    val dateMs: Long,
    val pts: Int,
    val reb: Int,
    val ast: Int,
    val stl: Int,
    val blk: Int,
)

data class StatMaxes(val pts: Int = 0, val reb: Int = 0, val ast: Int = 0, val stl: Int = 0, val blk: Int = 0)

/**
 * Context for the "(שיא קריירה)" / "(שיא עונתי)" suffixes.
 * [career] / [season] are maxima over all PREVIOUS games (the game being described is excluded).
 */
data class Highs(
    val career: StatMaxes?,
    val season: StatMaxes?,
    /** 1-based number of the described game within its season (team games). */
    val seasonGameNumber: Int,
)
