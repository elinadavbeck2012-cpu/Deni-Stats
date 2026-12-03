package il.deni.tracker.data.espn

import il.deni.tracker.data.*
import il.deni.tracker.domain.*
import kotlinx.serialization.json.JsonElement

/** Pure parsing of ESPN's unofficial JSON into the normalized model. No I/O. */
object EspnParser {

    fun mapStatus(name: String, state: String, completed: Boolean): GameStatus = when {
        name.contains("POSTPONED", true) -> GameStatus.POSTPONED
        name.contains("CANCEL", true) -> GameStatus.CANCELED
        state == "in" -> GameStatus.LIVE
        state == "post" -> if (completed || name.contains("FINAL", true)) GameStatus.FINAL else GameStatus.POSTPONED
        else -> GameStatus.SCHEDULED
    }

    private fun team(t: JsonElement?): TeamRef {
        val abbr = t["abbreviation"].str() ?: "???"
        return TeamRef(
            code = TeamNames.canonicalCode(abbr),
            espnId = t["id"].str() ?: "",
            name = t["displayName"].str() ?: "",
            logo = t["logo"].str(),
        )
    }

    private fun record(competitor: JsonElement?): String? {
        val recs = competitor["record"].arr()
        val total = recs.firstOrNull { it["type"].str() == "total" } ?: recs.firstOrNull()
        return total["displayValue"].str() ?: total["summary"].str()
    }

    private fun side(c: JsonElement?): Side {
        val score = c["score"].let { it.str()?.toDoubleOrNull()?.toInt() ?: it["displayValue"].int() }
        return Side(team(c["team"]), score, record(c))
    }

    private fun stage(event: JsonElement?, note: String?): Stage {
        return when (event.path("seasonType", "type").int()) {
            1 -> Stage.PRESEASON
            3 -> Stage.PLAYOFFS
            5 -> Stage.PLAY_IN
            else -> when {
                note?.contains("Play-In", true) == true || note?.contains("Play In", true) == true -> Stage.PLAY_IN
                note?.contains("NBA Cup", true) == true || note?.contains("Emirates", true) == true -> Stage.CUP
                else -> Stage.REGULAR
            }
        }
    }

    fun parseSchedule(root: JsonElement): List<GameSummary> =
        root["events"].arr().mapNotNull { ev ->
            try {
                val comp = ev["competitions"].arr().firstOrNull() ?: return@mapNotNull null
                val comps = comp["competitors"].arr()
                val home = comps.firstOrNull { it["homeAway"].str() == "home" } ?: return@mapNotNull null
                val away = comps.firstOrNull { it["homeAway"].str() == "away" } ?: return@mapNotNull null
                val st = comp.path("status", "type")
                val status = mapStatus(st["name"].str() ?: "", st["state"].str() ?: "pre", st["completed"].bool() ?: false)
                val note = comp["notes"].arr().firstOrNull()["headline"].str()
                GameSummary(
                    id = ev["id"].str() ?: return@mapNotNull null,
                    startUtcMs = Time.parseIso(comp["date"].str() ?: ev["date"].str() ?: return@mapNotNull null),
                    status = status,
                    statusText = st["detail"].str() ?: "",
                    period = comp.path("status", "period").int() ?: 0,
                    clock = comp.path("status", "displayClock").str() ?: "",
                    home = side(home),
                    away = side(away),
                    stage = stage(ev, note),
                    stageNote = note,
                    venue = comp.path("venue", "fullName").str(),
                )
            } catch (e: Exception) {
                null // one malformed event must not break the whole schedule
            }
        }.sortedBy { it.startUtcMs }

    // ---- game summary / box score -------------------------------------------------------------

    private fun minutes(s: String?): Int? = s?.trim()?.toIntOrNull()

    fun parseGameDetail(root: JsonElement, base: GameSummary, nowMs: Long): GameDetail {
        val headerComp = root.path("header", "competitions").arr().firstOrNull()
            ?: throw IllegalStateException("ESPN summary: no header.competitions")
        val st = headerComp.path("status", "type")
        val status = mapStatus(st["name"].str() ?: "", st["state"].str() ?: "pre", st["completed"].bool() ?: false)
        val comps = headerComp["competitors"].arr()
        fun sideFor(homeAway: String, fb: Side): Side {
            val c = comps.firstOrNull { it["homeAway"].str() == homeAway } ?: return fb
            val s = side(c)
            return s.copy(team = fb.team.copy(name = s.team.name.ifBlank { fb.team.name }, code = fb.team.code.ifBlank { s.team.code }))
        }
        val home = sideFor("home", base.home)
        val away = sideFor("away", base.away)

        // ---- plays: clock, substitutions, ejections
        val plays = root["plays"].arr()
        // ESPN's sequenceNumber is NOT chronological: plays corrected later get a huge number (a Q3 play can come
        // after the last Q4 play). So order by game time: period, then clock (less time left = later), then seq.
        val sorted = plays.sortedWith(
            compareBy<JsonElement>(
                { it.path("period", "number").int() ?: 0 },
                { -(clockSecs(it.path("clock", "displayValue").str()) ?: 0.0) },
                { it["sequenceNumber"].str()?.toLongOrNull() ?: 0L },
            )
        )
        val last = sorted.lastOrNull { it["period"] != null && it.path("type", "text").str() != "End Game" } ?: sorted.lastOrNull()
        val lastPeriod = last.path("period", "number").int()
        val hdrStatus = headerComp["status"]
        val period = (if (status == GameStatus.LIVE) hdrStatus["period"].int()?.takeIf { it > 0 } else null) ?: lastPeriod ?: base.period
        val lastIsEndPeriod = last.path("type", "text").str() == "End Period"
        val stName = st["name"].str() ?: ""
        val onBreak = status == GameStatus.LIVE &&
            (lastIsEndPeriod || stName.contains("HALFTIME", true) || stName.contains("END_PERIOD", true))
        // the live header carries the exact period and clock; the plays are the fallback
        val clock = if (status == GameStatus.LIVE) hdrStatus["displayClock"].str() ?: last.path("clock", "displayValue").str() ?: "" else ""

        val codeById = HashMap<String, String>()
        val subEvents = ArrayList<SubEvent>()
        val teamCodeByEspnTeamId = HashMap<String, String>()
        (listOf(home, away)).forEach { teamCodeByEspnTeamId[it.team.espnId] = it.team.code }
        for ((idx, p) in sorted.withIndex()) {
            val type = p.path("type", "text").str() ?: ""
            val seq = idx.toLong()
            val teamId = p.path("team", "id").str()
            val parts = p["participants"].arr().mapNotNull { it.path("athlete", "id").str() }
            if (type == "Substitution" && parts.size >= 2 && teamId != null) {
                subEvents += SubEvent(seq, teamCodeByEspnTeamId[teamId] ?: teamId, inId = parts[0], outId = parts[1])
            } else if (parts.isNotEmpty() &&
                (type.contains("Ejection", true) || (p["text"].str() ?: "").contains("ejected", true))
            ) {
                subEvents += SubEvent(seq, teamCodeByEspnTeamId[teamId] ?: "", ejectedId = parts[0])
            }
        }
        val ejectedIds = subEvents.mapNotNull { it.ejectedId }.toSet()

        // ---- players
        val players = ArrayList<PlayerLine>()
        val starters = HashMap<String, MutableSet<String>>()
        val activeFlags = HashMap<String, MutableSet<String>>()
        for (t in root.path("boxscore", "players").arr()) {
            val code = TeamNames.canonicalCode(t.path("team", "abbreviation").str() ?: continue)
            val block = t["statistics"].arr().firstOrNull() ?: continue
            val keys = block["keys"].arr().mapNotNull { it.str() }
            for (a in block["athletes"].arr()) {
                val id = a.path("athlete", "id").str() ?: continue
                val vals = a["stats"].arr().map { it.str() }
                fun v(key: String) = keys.indexOf(key).let { i -> if (i in vals.indices) vals[i] else null }
                fun n(key: String) = v(key)?.replace("+", "")?.trim()?.toIntOrNull() ?: 0
                val min = minutes(v("minutes"))
                val dnp = (a["didNotPlay"].bool() == true) || min == null
                val (fgm, fga) = madeAtt(v("fieldGoalsMade-fieldGoalsAttempted"))
                val (tpm, tpa) = madeAtt(v("threePointFieldGoalsMade-threePointFieldGoalsAttempted"))
                val (ftm, fta) = madeAtt(v("freeThrowsMade-freeThrowsAttempted"))
                val starter = a["starter"].bool() == true
                if (a["active"].bool() == true) activeFlags.getOrPut(code) { mutableSetOf() }.add(id)
                if (starter) starters.getOrPut(code) { mutableSetOf() }.add(id)
                players += PlayerLine(
                    espnId = id,
                    name = a.path("athlete", "displayName").str() ?: "?",
                    teamCode = code,
                    starter = starter,
                    dnp = dnp,
                    dnpReason = if (dnp) a["reason"].str() else null,
                    ejected = id in ejectedIds,
                    minutes = min ?: 0,
                    pts = n("points"), reb = n("rebounds"), oreb = n("offensiveRebounds"), dreb = n("defensiveRebounds"),
                    ast = n("assists"), stl = n("steals"), blk = n("blocks"), tov = n("turnovers"), pf = n("fouls"),
                    fgm = fgm, fga = fga, tpm = tpm, tpa = tpa, ftm = ftm, fta = fta,
                    plusMinus = v("plusMinus")?.replace("+", "")?.trim()?.toIntOrNull(),
                )
            }
            codeById.putAll(block["athletes"].arr().mapNotNull { a -> a.path("athlete", "id").str()?.let { it to code } })
        }

        var method = OnCourtMethod.UNKNOWN
        val finalPlayers = if (status == GameStatus.LIVE && starters.isNotEmpty()) {
            val derived = OnCourt.derive(starters, subEvents)
            // per team: the replay of substitutions; if it does not give exactly five players, ESPN's own
            // `active` flags (which matched the replay on a real live game) are used instead
            val onFloor = HashSet<String>()
            for (code in players.map { it.teamCode }.toSet()) {
                val ids = players.filter { it.teamCode == code }.mapNotNull { it.espnId }.toSet()
                val mine = derived.filter { it in ids }.toSet()
                val flags = activeFlags[code].orEmpty()
                onFloor += if (mine.size != 5 && flags.size == 5) flags else mine
            }
            method = OnCourtMethod.ESPN_PBP_DERIVED
            players.map { it.copy(onCourt = !it.dnp && it.espnId in onFloor && !it.ejected) }
        } else players

        val summary = base.copy(
            status = status,
            statusText = st["detail"].str() ?: base.statusText,
            period = period,
            clock = clock,
            onBreak = onBreak,
            home = home,
            away = away,
        )
        return GameDetail(summary, finalPlayers, method, "ESPN", nowMs)
    }

    private fun clockSecs(c: String?): Double? {
        c ?: return null
        return if (c.contains(':')) {
            val (m, sec) = c.split(":")
            (m.toDoubleOrNull() ?: return null) * 60 + (sec.toDoubleOrNull() ?: return null)
        } else c.toDoubleOrNull()
    }

    // ---- standings -----------------------------------------------------------------------------

    fun parseStandings(root: JsonElement): List<Standings> =
        root["children"].arr().map { conf ->
            val rows = conf.path("standings", "entries").arr().mapNotNull { e ->
                val stats = e["stats"].arr().associate { (it["name"].str() ?: "") to (it["displayValue"].str() ?: "") }
                val t = e["team"]
                val abbr = t["abbreviation"].str() ?: return@mapNotNull null
                StandingRow(
                    team = TeamRef(TeamNames.canonicalCode(abbr), t["id"].str() ?: "", t["displayName"].str() ?: abbr),
                    wins = stats["wins"]?.toDoubleOrNull()?.toInt() ?: 0,
                    losses = stats["losses"]?.toDoubleOrNull()?.toInt() ?: 0,
                    seed = stats["playoffSeed"]?.toDoubleOrNull()?.toInt() ?: 99,
                    gamesBehind = stats["gamesBehind"] ?: "",
                    streak = stats["streak"] ?: "",
                    lastTen = stats["Last Ten Games"] ?: "",
                )
            }.sortedWith(compareBy({ it.seed }, { -it.wins }))
            Standings(conf["name"].str() ?: "", rows)
        }

    // ---- athlete -------------------------------------------------------------------------------

    fun parseAverages(root: JsonElement, season: Int): SeasonAverages {
        val cat = root["categories"].arr().firstOrNull { it["name"].str() == "averages" }
            ?: throw IllegalStateException("ESPN stats: no averages category")
        val labels = cat["labels"].arr().mapNotNull { it.str() }
        val stats = cat["statistics"].arr()
        val row = stats.lastOrNull { it.path("season", "year").int() == season }
            ?: throw IllegalStateException("ESPN stats: no row for season $season")
        val vals = row["stats"].arr().map { it.str() ?: "" }
        return SeasonAverages(season, "", labels.zip(vals).toMap())
    }

    fun parseCareerSeasons(root: JsonElement): List<Int> {
        val cat = root["categories"].arr().firstOrNull { it["name"].str() == "averages" } ?: return emptyList()
        return cat["statistics"].arr().mapNotNull { it.path("season", "year").int() }.distinct().sorted()
    }

    fun parseGamelog(root: JsonElement, season: Int): List<CareerGame> {
        val names = root["names"].arr().mapNotNull { it.str() }
        fun idx(n: String) = names.indexOf(n)
        val iPts = idx("points"); val iReb = idx("totalRebounds"); val iAst = idx("assists")
        val iStl = idx("steals"); val iBlk = idx("blocks")
        if (listOf(iPts, iReb, iAst, iStl, iBlk).any { it < 0 }) throw IllegalStateException("ESPN gamelog: unexpected stat names $names")
        val eventsMeta = root["events"].obj()
        val out = LinkedHashMap<String, CareerGame>()
        for (stype in root["seasonTypes"].arr()) {
            if ((stype["displayName"].str() ?: "").contains("Preseason", true)) continue
            for (cat in stype["categories"].arr()) {
                for (e in cat["events"].arr()) {
                    val id = e["eventId"].str() ?: continue
                    val s = e["stats"].arr().map { it.str() }
                    fun n(i: Int) = s.getOrNull(i)?.toIntOrNull() ?: 0
                    val date = eventsMeta?.get(id)["gameDate"].str()?.let { runCatching { Time.parseIso(it) }.getOrNull() } ?: 0L
                    out[id] = CareerGame(id, season, date, n(iPts), n(iReb), n(iAst), n(iStl), n(iBlk))
                }
            }
        }
        return out.values.toList()
    }
}
