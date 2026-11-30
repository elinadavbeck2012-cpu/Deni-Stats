package il.deni.tracker

import il.deni.tracker.domain.*
import il.deni.tracker.track.*
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class GameTrackerTest {
    private fun detail(status: GameStatus, h: Int = 0, a: Int = 0, period: Int = 1, pts: Int = 0) = GameDetail(
        GameSummary("g", 0, status, period = period, home = Side(TeamRef("POR"), h), away = Side(TeamRef("GSW"), a)),
        listOf(PlayerLine(name = "Deni Avdija", teamCode = "POR", minutes = 10, pts = pts)),
    )

    private class Host(val script: MutableList<Any>) : TrackerHost {
        var t = 0L
        val events = ArrayList<String>()
        var fetches = 0
        private var startFlag = false
        override suspend fun fetch(gameId: String): GameDetail {
            fetches++
            val next = if (script.size > 1) script.removeAt(0) else script[0]
            if (next is Exception) throw next
            return next as GameDetail
        }
        override suspend fun startNotified(gameId: String) = startFlag
        override suspend fun onStart(d: GameDetail, silent: Boolean) { startFlag = true; events += if (silent) "silentstart" else "start" }
        override suspend fun onProgress(d: GameDetail) { events += "progress(${d.summary.status})" }
        override suspend fun onFinalStable(d: GameDetail) { events += "END" }
        override suspend fun onPostponed(d: GameDetail) { events += "postponed" }
    }

    private fun tracker(h: Host, sleeps: MutableList<Long>) =
        GameTracker(h, now = { h.t }, sleep = { sleeps += it; h.t += it })

    @Test fun fullGame_startOnce_endOnlyAfterStabilization() = runBlocking {
        val h = Host(mutableListOf(
            detail(GameStatus.SCHEDULED), detail(GameStatus.LIVE, 2, 0), detail(GameStatus.LIVE, 5, 4, 2),
            detail(GameStatus.FINAL, 112, 109, 4, pts = 20),   // first final
            detail(GameStatus.FINAL, 112, 109, 4, pts = 21),   // stats corrected -> window restarts
            detail(GameStatus.FINAL, 112, 109, 4, pts = 21),
        ))
        val sleeps = ArrayList<Long>()
        val r = tracker(h, sleeps).run("g", 0)
        assertEquals(TrackerResult.FINISHED, r)
        assertEquals(listOf("start"), h.events.filter { it.endsWith("start") })
        assertEquals(1, h.events.count { it == "END" })
        assertEquals("END", h.events.last())
        // polled every 17s while live, 30s before tip-off
        assertEquals(30_000L, sleeps.first()); assertTrue(sleeps.contains(17_000L))
        // END only after >=120s of unchanged final box score
        assertTrue(sleeps.drop(sleeps.indexOf(20_000L)).sum() >= 120_000L)
    }

    @Test fun errorsBackOffExponentially_thenRecover() = runBlocking {
        val io = java.io.IOException("x")
        val h = Host(mutableListOf(io, io, io, io, io, io, detail(GameStatus.POSTPONED)))
        val sleeps = ArrayList<Long>()
        val r = tracker(h, sleeps).run("g", 0)
        assertEquals(TrackerResult.POSTPONED, r)
        assertEquals(listOf(15_000L, 30_000L, 60_000L, 120_000L, 120_000L, 120_000L), sleeps)
    }

    @Test fun gameThatNeverStartsStopsPolling() = runBlocking {
        val h = Host(mutableListOf(detail(GameStatus.SCHEDULED)))
        val sleeps = ArrayList<Long>()
        assertEquals(TrackerResult.NOT_STARTED, tracker(h, sleeps).run("g", 0))
        assertTrue(h.fetches < 120) // bounded: 45 min / 30 s
    }

    @Test fun openingMidGame_noStartNotificationSpam_forFinishedGame() = runBlocking {
        val h = Host(mutableListOf(detail(GameStatus.FINAL, 100, 90, 4)))
        val sleeps = ArrayList<Long>()
        assertEquals(TrackerResult.FINISHED, tracker(h, sleeps).run("g", 0))
        assertEquals(listOf("silentstart"), h.events.filter { it.endsWith("start") }) // flagged, never announced
    }
}
