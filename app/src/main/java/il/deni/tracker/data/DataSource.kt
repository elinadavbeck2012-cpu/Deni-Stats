package il.deni.tracker.data

import il.deni.tracker.domain.*
import kotlin.coroutines.cancellation.CancellationException

/** A source that does not offer a given capability. Triggers the fallback source. */
class UnsupportedBySource(msg: String) : Exception(msg)

/**
 * Everything the app needs from a stats provider, in ONE normalized model.
 * Swap or add providers by implementing this interface; the UI never sees raw provider JSON.
 */
interface DataSource {
    val name: String

    /** Find the tracked player by name (first launch only). */
    suspend fun resolvePlayer(name: String): PlayerIdentity

    /** The team the player is on right now (detects trades). */
    suspend fun currentTeam(player: PlayerIdentity): TeamRef

    /** Every game of [team] in [season] (2027 = 2026-27): regular season, Cup, play-in, playoffs. */
    suspend fun schedule(team: TeamRef, season: Int): List<GameSummary>

    /** Live or final box score for one game. */
    suspend fun gameDetail(game: GameSummary): GameDetail

    suspend fun standings(season: Int): List<Standings>

    suspend fun seasonAverages(player: PlayerIdentity, season: Int): SeasonAverages

    /** Seasons the player has played in (for the career game log). */
    suspend fun careerSeasons(player: PlayerIdentity): List<Int>

    /** The player's game log for one season (regular season + playoffs, no preseason). */
    suspend fun careerGames(player: PlayerIdentity, season: Int): List<CareerGame>
}

/**
 * Tries [primary]; on any failure (network error, changed JSON structure, unsupported call)
 * automatically uses [secondary]. Remembers which source answered last.
 */
class FallbackDataSource(private val primary: DataSource, private val secondary: DataSource?) : DataSource {
    override val name get() = primary.name

    @Volatile var lastUsed: String = primary.name
        private set

    private suspend fun <T> run(call: suspend (DataSource) -> T): T {
        try {
            val r = call(primary)
            lastUsed = primary.name
            return r
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            val s = secondary ?: throw e
            try {
                val r = call(s)
                lastUsed = s.name
                return r
            } catch (e2: CancellationException) {
                throw e2
            } catch (e2: Exception) {
                e.addSuppressed(e2)
                throw e
            }
        }
    }

    override suspend fun resolvePlayer(name: String) = run { it.resolvePlayer(name) }
    override suspend fun currentTeam(player: PlayerIdentity) = run { it.currentTeam(player) }
    override suspend fun schedule(team: TeamRef, season: Int) = run { it.schedule(team, season) }
    override suspend fun gameDetail(game: GameSummary): GameDetail =
        // games that only exist in the fallback's id space go straight there
        if (game.id.startsWith("nba:") && secondary != null) secondary.gameDetail(game) else run { it.gameDetail(game) }
    override suspend fun standings(season: Int) = run { it.standings(season) }
    override suspend fun seasonAverages(player: PlayerIdentity, season: Int) = run { it.seasonAverages(player, season) }
    override suspend fun careerSeasons(player: PlayerIdentity) = run { it.careerSeasons(player) }
    override suspend fun careerGames(player: PlayerIdentity, season: Int) = run { it.careerGames(player, season) }
}
