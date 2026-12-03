package il.deni.tracker

import il.deni.tracker.data.*
import il.deni.tracker.data.espn.EspnParser
import il.deni.tracker.data.nba.NbaParser
import il.deni.tracker.domain.*
import org.junit.Assert.*
import org.junit.Test

internal object Fx {
    fun text(name: String): String =
        Fx::class.java.classLoader!!.getResourceAsStream("fixtures/$name")!!.bufferedReader(Charsets.UTF_8).use { it.readText() }
    fun json(name: String) = parse(text(name))
}

class EspnParserTest {
    private val schedule by lazy { EspnParser.parseSchedule(Fx.json("schedule_por_2027.json")) }

    @Test fun scheduleHasAllGamesWithStagesAndResults() {
        assertTrue(schedule.size >= 80)
        val finals = schedule.filter { it.status == GameStatus.FINAL }
        assertEquals(20, finals.size)
        assertTrue(schedule.any { it.stage == Stage.CUP })
        val gs = schedule.first { it.id == "401909336" }
        assertEquals("POR", gs.home.team.code)
        assertEquals("GSW", gs.away.team.code) // ESPN says "GS"
        assertEquals(116, gs.home.score); assertEquals(94, gs.away.score)
        assertEquals("13-6", gs.home.record) // record AFTER that game
        assertEquals(Stage.CUP, gs.stage)
        // schedule is chronological
        assertEquals(schedule.sortedBy { it.startUtcMs }, schedule)
    }

    @Test fun finishedGameBoxscore_dennisLineMatchesRealGame() {
        val base = schedule.first { it.id == "401909336" }
        val d = EspnParser.parseGameDetail(Fx.json("summary_por_gs_final.json"), base, 0)
        assertEquals(GameStatus.FINAL, d.summary.status)
        val deni = d.players.first { it.espnId == "4683021" }
        assertEquals("POR", deni.teamCode)
        assertTrue(deni.starter); assertTrue(deni.played)
        assertEquals(37, deni.minutes); assertEquals(26, deni.pts); assertEquals(7, deni.reb)
        assertEquals(1, deni.oreb); assertEquals(6, deni.dreb); assertEquals(7, deni.ast)
        assertEquals(2, deni.stl); assertEquals(0, deni.blk); assertEquals(5, deni.tov); assertEquals(3, deni.pf)
        assertEquals(9, deni.fgm); assertEquals(21, deni.fga); assertEquals(0, deni.tpm); assertEquals(6, deni.tpa)
        assertEquals(8, deni.ftm); assertEquals(9, deni.fta); assertEquals(24, deni.plusMinus)
        assertEquals(116, d.summary.home.score); assertEquals(94, d.summary.away.score)
        assertTrue(d.players.map { it.teamCode }.toSet() == setOf("POR", "GSW"))
        assertTrue(d.players.size > 15)
    }

    @Test fun playersWhoDidNotPlayAreMarkedDnp() {
        val base = schedule.first { it.id == "401910058" }
        val d = EspnParser.parseGameDetail(Fx.json("summary_por_no_final.json"), base, 0)
        val jordan = d.players.first { it.name == "DeAndre Jordan" }
        assertTrue(jordan.dnp); assertFalse(jordan.played)
    }

    @Test fun standingsWestSortedBySeed() {
        val s = EspnParser.parseStandings(Fx.json("standings_2027.json"))
        val west = s.first { it.conference.startsWith("Western") }
        assertEquals(15, west.rows.size)
        assertEquals(west.rows.sortedBy { it.seed }.map { it.team.code }, west.rows.map { it.team.code })
        assertTrue(west.rows.any { it.team.code == "POR" })
    }

    @Test fun seasonAverages() {
        val a = EspnParser.parseAverages(Fx.json("athlete_stats.json"), 2027)
        assertEquals(setOf("GP", "MIN", "PTS", "REB", "AST", "STL", "BLK", "TO", "FG%", "3P%", "FT%"), a.values.keys.intersect(setOf("GP", "MIN", "PTS", "REB", "AST", "STL", "BLK", "TO", "FG%", "3P%", "FT%")))
        assertTrue(a.values["GP"]!!.toInt() in 10..30)
        assertTrue(EspnParser.parseCareerSeasons(Fx.json("athlete_stats.json")).containsAll(listOf(2021, 2022, 2027)))
    }

    @Test fun gamelogsParse_excludingPreseason() {
        val cur = EspnParser.parseGamelog(Fx.json("gamelog_2027.json"), 2027)
        assertEquals(18, cur.size) // he played 18 of the team's 20 games; preseason excluded
        val gs = cur.first { it.eventId == "401909336" }
        assertEquals(26, gs.pts); assertEquals(7, gs.reb); assertEquals(7, gs.ast); assertEquals(2, gs.stl); assertEquals(0, gs.blk)
        assertTrue(gs.dateMs > 0)
        val y25 = EspnParser.parseGamelog(Fx.json("gamelog_2026.json"), 2026)
        assertTrue(y25.size > 70) // regular + play-in + playoffs
    }
}

class NbaParserTest {
    @Test fun liveBoxscoreUsesOncourtFlag() {
        val base = GameSummary("x", 0, GameStatus.LIVE, home = Side(TeamRef("POR")), away = Side(TeamRef("GSW")))
        val d = NbaParser.parseBoxscore(Fx.json("nba_boxscore_live_synthetic.json"), base, 0)
        assertEquals(OnCourtMethod.NBA_FLAG, d.onCourtMethod)
        assertEquals(3, d.summary.period); assertEquals("5:30", d.summary.clock)
        assertEquals(71, d.summary.home.score)
        val deni = d.players.first { it.name == "Deni Avdija" }
        assertEquals(true, deni.onCourt); assertEquals(24, deni.minutes); assertEquals(18, deni.pts)
        assertEquals(false, d.players.first { it.name == "Bench Guy" }.onCourt)
        assertTrue(d.players.first { it.name == "Never Played" }.dnp)
        assertEquals(mapOf("deni avdija" to true, "bench guy" to false, "never played" to false), NbaParser.onCourtFlags(Fx.json("nba_boxscore_live_synthetic.json")))
    }

    @Test fun clockFormats() {
        assertEquals("5:30", NbaParser.clock("PT05M30.00S"))
        assertEquals("4.3", NbaParser.clock("PT00M04.30S"))
        assertEquals("12:00", NbaParser.clock("PT12M00.00S"))
    }

    @Test fun scheduleAndGameIdMatching() {
        val json = parse("""{"leagueSchedule":{"gameDates":[{"games":[
          {"gameId":"0022600300","gameStatus":1,"gameDateTimeUTC":"2026-12-01T03:00:00Z","gameLabel":"","homeTeam":{"teamTricode":"POR","wins":14,"losses":6},"awayTeam":{"teamTricode":"GSW"}},
          {"gameId":"0022600301","gameStatus":1,"gameDateTimeUTC":"2026-12-01T03:00:00Z","homeTeam":{"teamTricode":"LAL"},"awayTeam":{"teamTricode":"BOS"}}]}]}}""")
        val s = NbaParser.parseSchedule(json, "POR")
        assertEquals(1, s.size); assertEquals("nba:0022600300", s[0].id); assertEquals("0022600300", s[0].nbaGameId)
        val espnGame = GameSummary("401", Time.parseIso("2026-12-01T03:00Z"), GameStatus.LIVE, home = Side(TeamRef("POR")), away = Side(TeamRef("GSW")))
        assertEquals("0022600300", NbaParser.findGameId(json, espnGame))
    }
}

class OnCourtDerivationTest {
    /** Replays every substitution of a REAL finished game (POR 112-109 NO). */
    @Test fun replayRealGame_neverImpossible_alwaysFivePerTeam() {
        val root = Fx.json("summary_por_no_final.json")
        val schedule = EspnParser.parseSchedule(Fx.json("schedule_por_2027.json"))
        val base = schedule.first { it.id == "401910058" }
        val starters = HashMap<String, MutableSet<String>>()
        for (t in root.path("boxscore", "players").arr()) {
            val code = TeamNames.canonicalCode(t.path("team", "abbreviation").str()!!)
            for (a in t["statistics"].arr()[0]["athletes"].arr()) if (a["starter"].bool() == true) starters.getOrPut(code) { mutableSetOf() }.add(a.path("athlete", "id").str()!!)
        }
        assertEquals(setOf(5), starters.values.map { it.size }.toSet())
        val ev = ArrayList<SubEvent>()
        for (p in root["plays"].arr()) if (p.path("type", "text").str() == "Substitution") {
            val parts = p["participants"].arr().map { it.path("athlete", "id").str()!! }
            val code = if (p.path("team", "id").str() == "22") "POR" else "NOP"
            ev += SubEvent(p["sequenceNumber"].str()!!.toLong(), code, parts[0], parts[1])
        }
        assertTrue(ev.size > 50)
        // impossible-sub check
        val cur = starters.mapValues { it.value.toMutableSet() }
        for (e in ev.sortedBy { it.order }) { assertTrue("sub out not on floor", e.outId in cur[e.teamCode]!!); cur[e.teamCode]!!.remove(e.outId); cur[e.teamCode]!!.add(e.inId!!) }
        val onFloor = OnCourt.derive(starters, ev)
        assertEquals(10, onFloor.size)
        assertNotNull(base)
    }

    @Test fun ejectionRemovesPlayerFromFloor() {
        val on = OnCourt.derive(mapOf("POR" to setOf("a", "b", "c", "d", "e")), listOf(SubEvent(1, "POR", ejectedId = "c")))
        assertFalse("c" in on); assertEquals(4, on.size)
    }

    @Test fun liveGameDerivation_throughParser() {
        // Take the finished game and pretend it is live at the moment: status "in" -> derived on-court appears
        val txt = Fx.text("summary_por_no_final.json")
            .replace("\"state\":\"post\"", "\"state\":\"in\"").replace("\"completed\":true", "\"completed\":false")
            .replace("STATUS_FINAL", "STATUS_IN_PROGRESS")
        val base = EspnParser.parseSchedule(Fx.json("schedule_por_2027.json")).first { it.id == "401910058" }
        val d = EspnParser.parseGameDetail(parse(txt), base, 0)
        assertEquals(GameStatus.LIVE, d.summary.status)
        assertEquals(OnCourtMethod.ESPN_PBP_DERIVED, d.onCourtMethod)
        assertEquals(5, d.players.count { it.teamCode == "POR" && it.onCourt == true })
        assertEquals(5, d.players.count { it.teamCode == "NOP" && it.onCourt == true })
        assertTrue(d.summary.period >= 4)
    }

    // ---- regression: "רבע 2" shown in the 4th quarter ----------------------------------------------------------

    private fun liveBase() = GameSummary("401910084", 0, GameStatus.LIVE,
        home = Side(TeamRef("LAC", "12")), away = Side(TeamRef("MIN", "16")))

    @Test fun realLiveGame_periodClockAndOnCourt() {
        val d = EspnParser.parseGameDetail(Fx.json("summary_live_min_lac.json"), liveBase(), 0)
        assertEquals(GameStatus.LIVE, d.summary.status)
        assertEquals(4, d.summary.period); assertEquals("2:58", d.summary.clock)
        assertEquals(OnCourtMethod.ESPN_PBP_DERIVED, d.onCourtMethod)
        assertEquals(5, d.players.count { it.teamCode == "LAC" && it.onCourt == true })
        assertEquals(5, d.players.count { it.teamCode == "MIN" && it.onCourt == true })
    }

    @Test fun aLateCorrectedEarlierPlayWithAHugeSequenceNumberCannotMoveTheGameBackToQ2() {
        // exactly what ESPN does: a Q2 play (clock 7:03) re-entered later gets a sequence number above every Q4 play
        val txt = Fx.text("summary_live_min_lac.json").replaceFirst("\"plays\":[",
            "\"plays\":[{\"id\":\"x\",\"sequenceNumber\":\"999999\",\"type\":{\"text\":\"Driving Layup Shot\"},\"period\":{\"number\":2},\"clock\":{\"displayValue\":\"7:03\"}},")
        // and the header carries no period (as in a final) -> the plays have to be ordered by game time, not by sequence
            .replace("\"displayClock\":\"2:58\",\"period\":4", "\"x\":0")
        val d = EspnParser.parseGameDetail(parse(txt), liveBase(), 0)
        assertEquals(4, d.summary.period)
        assertNotEquals("7:03", d.summary.clock)
    }

    @Test fun liveHeaderIsTheSourceOfTruthForPeriodAndClock() {
        val txt = Fx.text("summary_live_min_lac.json").replace("\"displayClock\":\"2:58\",\"period\":4", "\"displayClock\":\"5:11\",\"period\":3")
        val d = EspnParser.parseGameDetail(parse(txt), liveBase(), 0)
        assertEquals(3, d.summary.period); assertEquals("5:11", d.summary.clock)
    }

    @Test fun onCourtFallsBackToEspnActiveFlagsIfTheReplayIsInconsistent() {
        // drop all substitutions: the replay would leave the starters (wrong), flags still say 5 -> keep consistent 5 per team
        val txt = Fx.text("summary_live_min_lac.json").replace("\"Substitution\"", "\"Timeout\"")
        val d = EspnParser.parseGameDetail(parse(txt), liveBase(), 0)
        assertEquals(5, d.players.count { it.teamCode == "LAC" && it.onCourt == true })
        assertEquals(5, d.players.count { it.teamCode == "MIN" && it.onCourt == true })
    }
}
