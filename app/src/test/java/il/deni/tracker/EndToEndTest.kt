package il.deni.tracker

import il.deni.tracker.data.*
import il.deni.tracker.data.db.*
import il.deni.tracker.data.espn.EspnSource
import il.deni.tracker.domain.*
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test

class FakeDao : AppDao {
    val cache = MutableStateFlow<Map<String, CacheEntry>>(emptyMap())
    val career = MutableStateFlow<Map<String, CareerGameEntity>>(emptyMap())
    override fun observe(key: String): Flow<CacheEntry?> = cache.map { it[key] }
    override suspend fun get(key: String) = cache.value[key]
    override suspend fun put(e: CacheEntry) { cache.value = cache.value + (e.key to e) }
    override suspend fun delete(key: String) { cache.value = cache.value - key }
    override suspend fun allCareer() = career.value.values.toList()
    override fun observeCareer(): Flow<List<CareerGameEntity>> = career.map { it.values.toList() }
    override suspend fun deleteSeason(season: Int) { career.value = career.value.filterValues { it.season != season } }
    override suspend fun putCareer(list: List<CareerGameEntity>) { career.value = career.value + list.associateBy { it.eventId } }
}

/** Serves the REAL ESPN responses captured on 2026-11-30 from test resources. */
class FixtureHttp(private val failEverything: Boolean = false) : Http {
    val calls = ArrayList<String>()
    override suspend fun get(url: String): String {
        calls += url
        if (failEverything) throw java.io.IOException("offline")
        val f = when {
            "/search?" in url -> "search.json"
            "/athletes/4683021/stats" in url -> "athlete_stats.json"
            "/athletes/4683021/gamelog?season=" in url -> "gamelog_${url.substringAfter("season=")}.json"
            "/athletes/4683021" in url -> "athlete.json"
            "/teams/22/schedule" in url && "seasontype=2" in url -> "schedule_por_2027.json"
            "summary?event=401909336" in url -> "summary_por_gs_final.json"
            "summary?event=401910058" in url -> "summary_por_no_final.json"
            "standings" in url -> "standings_2027.json"
            else -> throw HttpStatusException(404, url)
        }
        return Fx.text(f)
    }
}

class EndToEndTest {
    private val nowMs = Time.parseIso("2026-11-30T20:00Z")
    private fun repo(http: Http = FixtureHttp(), dao: AppDao = FakeDao()) =
        Repository(dao, FallbackDataSource(EspnSource(http) { nowMs }, null), null) { nowMs }

    @Test fun firstLaunchResolvesPlayerAndTeam_thenMessageForRealGame() = runBlocking {
        val r = repo()
        val id = r.ensureIdentity()
        assertEquals("4683021", id.espnId); assertEquals("POR", id.team.code); assertEquals("22", id.team.espnId)
        r.refreshSchedule(); r.refreshCareer()
        val d = r.refreshGame("401909336")
        val msg = r.messageFor(d)
        println("=== message for POR 116-94 GSW (real data, captured fixtures) ===\n$msg\n=== end ===")
        val lines = msg.split("\n")
        assertEquals("פורטלנד - גולדן סטייט", lines[0])
        assertEquals("116‏-‏94", lines[1])
        assertEquals("*דני במשחק היום🇮🇱🔥:*", lines[2]); assertEquals("", lines[3])
        assertEquals(" _37 דקות_", lines[4])
        assertTrue(lines[5].startsWith(" _26 נקודות"))
        assertEquals(" _9/21 מהשדה - 42.9%_", lines.first { it.contains("מהשדה") })
        assertEquals(" _פלוס/מינוס 24+_", lines.first { it.contains("פלוס") })
        assertEquals(" _מאזן פורטלנד: 6‏-‏13_", lines.last())
        assertFalse("0 blocks must be hidden", msg.contains("חסימ"))
    }

    @Test fun recordIsComputedFromResults_notFromProviderField() = runBlocking {
        val r = repo(); r.ensureIdentity(); r.refreshSchedule()
        val d = r.refreshGame("401910058") // latest game POR 112-109 NO
        val rec = r.messageFor(d).split("\n").last()
        assertEquals(" _מאזן פורטלנד: 6‏-‏14_", rec)
    }

    @Test fun tradeMakesNewTeamHisTeam() = runBlocking {
        val dao = FakeDao()
        val r = repo(dao = dao); r.ensureIdentity(); r.refreshSchedule()
        // simulate: ESPN now says he plays for Golden State (id 9)
        val traded = object : DataSource by EspnSource(FixtureHttp()) {
            override suspend fun currentTeam(player: PlayerIdentity) = TeamRef("GSW", "9", "Golden State Warriors")
        }
        val r2 = Repository(dao, FallbackDataSource(traded, null), null) { nowMs }
        assertEquals("GSW", r2.refreshIdentity().team.code)
        assertTrue("old team's schedule must be dropped", r2.cachedSchedule().isEmpty())
    }

    @Test fun offlineKeepsCachedData() = runBlocking {
        val dao = FakeDao()
        repo(dao = dao).apply { ensureIdentity(); refreshSchedule() }
        val offline = repo(FixtureHttp(failEverything = true), dao)
        assertEquals(82 - 1, offline.cachedSchedule().size)
        assertNotNull(offline.cachedIdentity())
        try { offline.refreshSchedule(); fail() } catch (e: java.io.IOException) { /* expected: UI shows cached + "last updated" */ }
        assertEquals(81, offline.cachedSchedule().size)
    }

    @Test fun fallbackSourceIsUsedWhenPrimaryFails() = runBlocking {
        val failing = object : DataSource by EspnSource(FixtureHttp(true)) {}
        val backup = object : DataSource by EspnSource(FixtureHttp()) { override val name = "backup" }
        val f = FallbackDataSource(failing, backup)
        assertEquals("POR", f.currentTeam(PlayerIdentity("4683021", null, "Deni", TeamRef("POR"))).code)
        assertEquals("backup", f.lastUsed)
    }

    /** Hits the REAL ESPN API. Run with:  DENI_LIVE=1 ./gradlew :app:testDebugUnitTest --tests '*liveEspn*' -i */
    @Test fun liveEspn_realRecentGame() = runBlocking {
        assumeTrue(System.getenv("DENI_LIVE") == "1")
        val dao = FakeDao()
        val now = System.currentTimeMillis()
        val r = Repository(dao, FallbackDataSource(EspnSource(OkHttpHttp()), null), null) { now }
        val id = r.refreshIdentity()
        println("LIVE identity: ${id.name} espn=${id.espnId} team=${id.team.code}")
        val games = r.refreshSchedule()
        println("LIVE schedule: ${games.size} games, finals=${games.count { it.status == GameStatus.FINAL }}")
        r.refreshCareer()
        println("LIVE career games cached: ${dao.allCareer().size}")
        val last = games.last { it.status == GameStatus.FINAL }
        val d = r.refreshGame(last.id)
        println("LIVE message for ${last.id}:\n${r.messageFor(d)}\n--- end ---")
        val played = dao.allCareer().map { it.eventId }.toSet()
        games.filter { it.status == GameStatus.FINAL && it.id !in played }.forEach { g ->
            println("LIVE DNP check ${g.id} (${Time.shortDay(g.startUtcMs)}):\n${r.messageFor(r.refreshGame(g.id))}\n--- end ---")
        }
        println("LIVE averages: ${r.refreshAverages().values}")
        println("LIVE west standings top3: ${r.refreshStandings().first { it.conference.startsWith("West") }.rows.take(3).map { it.team.code + " " + it.wins + "-" + it.losses }}")
    }
}
