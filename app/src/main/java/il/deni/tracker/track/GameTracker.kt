package il.deni.tracker.track

import il.deni.tracker.domain.GameDetail
import il.deni.tracker.domain.GameStatus
import kotlin.coroutines.cancellation.CancellationException

/** Side effects of tracking; implemented by the Android service, faked in tests. */
interface TrackerHost {
    suspend fun fetch(gameId: String): GameDetail
    suspend fun startNotified(gameId: String): Boolean
    /** [silent] = we joined late (after Q1 or after the final): only record the flag, no notification. */
    suspend fun onStart(d: GameDetail, silent: Boolean)
    suspend fun onProgress(d: GameDetail)
    /** Boxscore is final and stable: send the end notification, store the message. */
    suspend fun onFinalStable(d: GameDetail)
    suspend fun onPostponed(d: GameDetail)
}

enum class TrackerResult { FINISHED, POSTPONED, NOT_STARTED, TIMED_OUT }

/**
 * Polls ONE game. Rules:
 *  - 17 s between polls while the game is live; never polls outside the tip-off window / live game
 *  - exponential back-off on errors (15 s -> 120 s), reset on first success
 *  - after "final", waits until the box score has been unchanged for [stabilizeMs] before the
 *    end notification (a changed box score restarts the window)
 */
class GameTracker(
    private val host: TrackerHost,
    private val now: () -> Long,
    private val sleep: suspend (Long) -> Unit,
    private val pollMs: Long = 17_000,
    private val preGameMs: Long = 30_000,
    private val finalPollMs: Long = 20_000,
    private val stabilizeMs: Long = 120_000,
    private val waitForTipOffMs: Long = 45 * 60_000,
    private val maxRunMs: Long = 6 * 3600_000,
) {
    fun backoff(errors: Int): Long = minOf(15_000L shl (errors - 1).coerceIn(0, 4), 120_000L)

    private fun signature(d: GameDetail): String =
        buildString {
            append(d.summary.home.score).append('-').append(d.summary.away.score)
            d.players.forEach { p -> append('|').append(p.name).append(p.minutes).append(',').append(p.pts).append(',').append(p.reb).append(',')
                .append(p.ast).append(',').append(p.stl).append(',').append(p.blk).append(',').append(p.tov).append(',').append(p.pf)
                .append(',').append(p.fgm).append('/').append(p.fga).append(',').append(p.tpm).append('/').append(p.tpa)
                .append(',').append(p.ftm).append('/').append(p.fta).append(',').append(p.plusMinus) }
        }

    suspend fun run(gameId: String, tipOffMs: Long): TrackerResult {
        val began = now()
        var errors = 0
        var finalSince: Long? = null
        var lastSig: String? = null
        while (true) {
            if (now() - began > maxRunMs) return TrackerResult.TIMED_OUT
            val d = try {
                host.fetch(gameId).also { errors = 0 }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                errors++
                sleep(backoff(errors)); continue
            }
            when (d.summary.status) {
                GameStatus.POSTPONED, GameStatus.CANCELED -> { host.onPostponed(d); return TrackerResult.POSTPONED }
                GameStatus.SCHEDULED -> {
                    if (now() > tipOffMs + waitForTipOffMs) return TrackerResult.NOT_STARTED
                    sleep(preGameMs)
                }
                GameStatus.LIVE -> {
                    finalSince = null; lastSig = null
                    if (!host.startNotified(gameId)) host.onStart(d, silent = d.summary.period > 1)
                    host.onProgress(d)
                    sleep(pollMs)
                }
                GameStatus.FINAL -> {
                    if (!host.startNotified(gameId)) host.onStart(d, silent = true)
                    host.onProgress(d)
                    val sig = signature(d)
                    if (finalSince == null || sig != lastSig) { finalSince = now(); lastSig = sig }
                    if (now() - finalSince >= stabilizeMs) { host.onFinalStable(d); return TrackerResult.FINISHED }
                    sleep(finalPollMs)
                }
            }
        }
    }
}
