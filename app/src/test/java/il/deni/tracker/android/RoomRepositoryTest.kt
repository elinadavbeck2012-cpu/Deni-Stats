package il.deni.tracker.android

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import il.deni.tracker.*
import il.deni.tracker.data.*
import il.deni.tracker.data.db.AppDb
import il.deni.tracker.data.espn.EspnSource
import il.deni.tracker.domain.*
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The REAL Room schema/DAO (in-memory SQLite under Robolectric) + repository + real captured ESPN data. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class)
class RoomRepositoryTest {
    private lateinit var db: AppDb
    private val nowMs = Time.parseIso("2026-11-30T20:00Z")

    @Before fun setUp() {
        db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(), AppDb::class.java).allowMainThreadQueries().build()
    }
    @After fun tearDown() = db.close()

    private fun repo() = Repository(db.dao(), FallbackDataSource(EspnSource(FixtureHttp()) { nowMs }, null), null) { nowMs }

    @Test fun cachePersistsAndFlowsEmit() = runBlocking {
        val r = repo()
        assertNull(r.identityFlow().first())
        r.ensureIdentity(); r.refreshSchedule(); r.refreshCareer()
        assertEquals("POR", r.identityFlow().first()!!.value.team.code)
        assertEquals(81, r.scheduleFlow().first()!!.value.size)
        assertTrue(r.careerFlow().first().size > 400)
        val d = r.refreshGame("401909336")
        assertEquals(d.summary.id, r.gameFlow("401909336").first()!!.value.summary.id)
        // schedule entry patched by game refresh
        assertEquals(GameStatus.FINAL, r.cachedSchedule().first { it.id == "401909336" }.status)
    }

    @Test fun pastSeasonsFetchedOnce() = runBlocking {
        val http = FixtureHttp()
        val r = Repository(db.dao(), FallbackDataSource(EspnSource(http) { nowMs }, null), null) { nowMs }
        r.ensureIdentity(); r.refreshCareer()
        val first = http.calls.count { "gamelog" in it }
        r.refreshCareer()
        val second = http.calls.count { "gamelog" in it } - first
        assertEquals("only the current season is re-fetched", 1, second)
    }

    @Test fun careerHighLogic_withRealGameLog() = runBlocking {
        val r = repo(); r.ensureIdentity(); r.refreshSchedule(); r.refreshCareer()
        val sched = r.cachedSchedule()
        val game = sched.first { it.id == "401909336" }
        val highs = r.highsFor(game, sched)!!
        println("career max before GS game: ${highs.career}  season max: ${highs.season}  game#: ${highs.seasonGameNumber}")
        assertTrue(highs.career!!.pts >= 40) // Deni's career high is well above 40
        assertTrue(highs.seasonGameNumber in 15..19)
        // an invented monster game would be flagged as a career high
        val d = r.refreshGame("401909336")
        val monster = d.copy(players = d.players.map { if (it.espnId == "4683021") it.copy(pts = 99, reb = 40) else it })
        val msg = r.messageFor(monster)
        assertTrue(msg, msg.contains(" _99 נקודות (שיא קריירה)_"))
        assertTrue(msg, msg.contains(" _40 ריבאונדים (שיא קריירה)_"))
    }

    @Test fun messageHeadlineMatchesRealGame() = runBlocking {
        val r = repo(); r.ensureIdentity(); r.refreshSchedule(); r.refreshCareer()
        val msg = r.messageFor(r.refreshGame("401909336"))
        assertTrue(msg.startsWith("פורטלנד - גולדן סטייט\n116‏-‏94\n*דני במשחק היום🇮🇱🔥:*\n\n _37 דקות_\n _26 נקודות_"))
    }
}
