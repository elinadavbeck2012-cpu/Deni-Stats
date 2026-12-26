package il.deni.tracker.data

import il.deni.tracker.data.db.*
import il.deni.tracker.data.nba.NbaSource
import il.deni.tracker.domain.*
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.encodeToString
import kotlinx.serialization.decodeFromString
import kotlin.coroutines.cancellation.CancellationException

data class Cached<T>(val value: T, val updatedAtMs: Long)

/**
 * The single place the UI / service talk to. Sources (ESPN primary, NBA.com backup) are hidden
 * behind [DataSource]; everything is cached in Room so the app works offline.
 */
class Repository(
    private val dao: AppDao,
    private val source: FallbackDataSource,
    private val nba: NbaSource?,
    private val news: il.deni.tracker.news.EspnNewsSource? = null,
    private val translator: il.deni.tracker.news.Translator? = null,
    private val writer: il.deni.tracker.news.HebrewWriter? = null,
    private val now: () -> Long = System::currentTimeMillis,
) {
    companion object {
        const val PLAYER_NAME = "Deni Avdija"
        const val KEY_IDENTITY = "identity"
        const val KEY_SCHEDULE = "schedule"
        const val KEY_AVERAGES = "averages"
        const val KEY_STANDINGS = "standings"
        const val KEY_STYLE = "message_style"
        const val KEY_NEWS = "news_items"
        const val KEY_NEWS_SEEN = "news_seen"
        const val KEY_NEWS_SETTINGS = "news_settings"
        const val KEY_GAMEDAY = "gameday_settings"
        const val KEY_UPDATE = "update_settings"
        const val KEY_ALARM = "alarm_settings"
        const val KEY_ALLSTAR = "allstar_settings"
        const val KEY_PLAYER_NAMES = "player_names_user"
        fun gameKey(id: String) = "game:$id"
        fun messageKey(id: String) = "message:$id"
    }

    private val scheduleLock = Mutex()
    val lastSourceUsed: String get() = source.lastUsed

    // ---- generic cache --------------------------------------------------------------------

    private suspend inline fun <reified T> put(key: String, value: T) =
        dao.put(CacheEntry(key, appJson.encodeToString(value), now()))

    private suspend inline fun <reified T> read(key: String): Cached<T>? =
        dao.get(key)?.let { runCatching { Cached(appJson.decodeFromString<T>(it.json), it.updatedAtMs) }.getOrNull() }

    private inline fun <reified T> flow(key: String): Flow<Cached<T>?> =
        dao.observe(key).map { e -> e?.let { runCatching { Cached(appJson.decodeFromString<T>(it.json), it.updatedAtMs) }.getOrNull() } }

    suspend fun flag(key: String): Boolean = dao.get(key) != null
    suspend fun setFlag(key: String) = dao.put(CacheEntry(key, "1", now()))
    suspend fun clearFlag(key: String) = dao.delete(key)

    suspend fun text(key: String): String? = dao.get(key)?.json
    suspend fun putText(key: String, value: String) = dao.put(CacheEntry(key, value, now()))

    // ---- identity (tracked by player id, not by team) ------------------------------------------

    fun identityFlow() = flow<PlayerIdentity>(KEY_IDENTITY)
    suspend fun cachedIdentity(): PlayerIdentity? = read<PlayerIdentity>(KEY_IDENTITY)?.value

    /** First launch: resolve ESPN id (+ NBA id when reachable) once and store it. */
    suspend fun ensureIdentity(): PlayerIdentity {
        cachedIdentity()?.let { return it }
        var id = source.resolvePlayer(PLAYER_NAME)
        id = tryResolveNbaId(id)
        put(KEY_IDENTITY, id)
        return id
    }

    private suspend fun tryResolveNbaId(id: PlayerIdentity): PlayerIdentity {
        if (id.nbaId != null || nba == null) return id
        return try {
            val nbaId = nba.findPersonId(id.name, id.team.code)
            if (nbaId != null) id.copy(nbaId = nbaId) else id
        } catch (e: CancellationException) { throw e } catch (e: Exception) { id }
    }

    /**
     * Daily / on-open check: has he changed team? If so his new team becomes "his team"
     * everywhere (schedule, messages, standings) and the old team's schedule is dropped.
     */
    suspend fun refreshIdentity(): PlayerIdentity {
        var cur = ensureIdentity()
        val team = source.currentTeam(cur)
        if (team.code != cur.team.code || cur.team.espnId != team.espnId) {
            cur = cur.copy(team = team)
            dao.delete(KEY_SCHEDULE)
        }
        cur = tryResolveNbaId(cur)
        put(KEY_IDENTITY, cur)
        return cur
    }

    // ---- schedule -------------------------------------------------------------------------------

    fun scheduleFlow() = flow<List<GameSummary>>(KEY_SCHEDULE)
    suspend fun cachedSchedule(): List<GameSummary> = read<List<GameSummary>>(KEY_SCHEDULE)?.value ?: emptyList()

    suspend fun refreshSchedule(): List<GameSummary> = scheduleLock.withLock {
        val id = ensureIdentity()
        val games = source.schedule(id.team, Time.seasonOf(now()))
        put(KEY_SCHEDULE, games)
        games
    }

    private suspend fun patchSchedule(s: GameSummary) = scheduleLock.withLock {
        val list = cachedSchedule()
        if (list.none { it.id == s.id }) return@withLock
        put(KEY_SCHEDULE, list.map { if (it.id == s.id) s else it })
    }

    // ---- game detail ----------------------------------------------------------------------------

    fun gameFlow(id: String) = flow<GameDetail>(gameKey(id))
    suspend fun cachedGame(id: String): GameDetail? = read<GameDetail>(gameKey(id))?.value
    suspend fun gameSummary(id: String): GameSummary? =
        cachedSchedule().firstOrNull { it.id == id } ?: cachedGame(id)?.summary

    /** One network refresh of a game (live or final). Used by the tracker and the screens. */
    suspend fun refreshGame(id: String): GameDetail {
        val base = gameSummary(id) ?: run {
            refreshSchedule()
            gameSummary(id) ?: throw IllegalStateException("Unknown game $id")
        }
        var d = source.gameDetail(base)
        if (d.summary.status == GameStatus.LIVE) d = withNbaOnCourt(d)
        d = d.copy(summary = d.summary.copy(nbaGameId = d.summary.nbaGameId ?: base.nbaGameId))
        put(gameKey(id), d)
        patchSchedule(d.summary)
        return d
    }

    /**
     * On-court status, in order of preference:
     *  1. NBA.com live boxscore `oncourt` flag
     *  2. substitutions replayed from the play-by-play (already applied by the ESPN parser)
     */
    @Volatile private var nbaSkipUntil = 0L

    private suspend fun withNbaOnCourt(d: GameDetail): GameDetail {
        val nba = nba ?: return d
        if (now() < nbaSkipUntil) return d // NBA.com recently failed: don't add a failing request to every poll
        return try {
            val me = cachedIdentity()
            val live = nba.liveFlags(d.summary, me?.name ?: PLAYER_NAME) ?: return d
            if (me != null && me.nbaId == null && live.personId != null) put(KEY_IDENTITY, me.copy(nbaId = live.personId))
            val players = d.players.map { p ->
                val f = live.flags[normName(p.name)]
                if (f != null && !p.dnp) p.copy(onCourt = f, nbaId = p.nbaId ?: live.personId.takeIf { normName(p.name) == normName(me?.name ?: "") }) else p
            }
            d.copy(players = players, onCourtMethod = OnCourtMethod.NBA_FLAG)
        } catch (e: CancellationException) { throw e } catch (e: Exception) {
            nbaSkipUntil = now() + 5 * 60_000
            d
        }
    }

    fun findDeni(d: GameDetail, me: PlayerIdentity?): PlayerLine? {
        me ?: return d.players.firstOrNull { normName(it.name) == normName(PLAYER_NAME) }
        return d.players.firstOrNull { it.espnId == me.espnId || (me.nbaId != null && it.nbaId == me.nbaId) }
            ?: d.players.firstOrNull { normName(it.name) == normName(me.name) }
    }

    // ---- season stats / standings ---------------------------------------------------------------

    fun averagesFlow() = flow<SeasonAverages>(KEY_AVERAGES)
    suspend fun refreshAverages(): SeasonAverages {
        val id = ensureIdentity()
        val season = Time.seasonOf(now())
        val a = try { source.seasonAverages(id, season) } catch (e: CancellationException) { throw e } catch (e: Exception) {
            // before his first game of a new season ESPN has no row yet: show last season's
            source.seasonAverages(id, season - 1)
        }
        put(KEY_AVERAGES, a)
        return a
    }

    fun standingsFlow() = flow<List<Standings>>(KEY_STANDINGS)
    suspend fun refreshStandings(): List<Standings> {
        val s = source.standings(Time.seasonOf(now()))
        put(KEY_STANDINGS, s)
        return s
    }

    // ---- career game log (for career / season highs) --------------------------------------------

    fun careerFlow(): Flow<List<CareerGameEntity>> = dao.observeCareer()

    /** Past seasons are fetched once and kept forever; the current season is re-fetched each time. */
    suspend fun refreshCareer() {
        val id = ensureIdentity()
        val season = Time.seasonOf(now())
        val seasons = try { source.careerSeasons(id) } catch (e: CancellationException) { throw e } catch (e: Exception) { (2021..season).toList() }
        for (s in (seasons + season).distinct().sorted()) {
            if (s < season && flag("career_done:$s")) continue
            val games = try { source.careerGames(id, s) } catch (e: CancellationException) { throw e } catch (e: Exception) {
                if (s == season) continue else throw e
            }
            dao.replaceSeason(s, games.map { CareerGameEntity(it.eventId, it.season, it.dateMs, it.pts, it.reb, it.ast, it.stl, it.blk) })
            if (s < season) setFlag("career_done:$s")
        }
    }

    suspend fun highsFor(game: GameSummary, schedule: List<GameSummary>): Highs? {
        if (game.stage == Stage.PRESEASON) return null
        val prior = dao.allCareer().filter { it.dateMs < game.startUtcMs && it.eventId != game.id }
        if (prior.isEmpty()) return null
        fun max(l: List<CareerGameEntity>) = StatMaxes(
            l.maxOf { it.pts }, l.maxOf { it.reb }, l.maxOf { it.ast }, l.maxOf { it.stl }, l.maxOf { it.blk },
        )
        val season = Time.seasonOf(game.startUtcMs)
        val seasonPrior = prior.filter { it.season == season }
        val n = schedule.count { it.stage != Stage.PRESEASON && it.startUtcMs <= game.startUtcMs }
            .takeIf { it > 0 } ?: (seasonPrior.size + 1)
        return Highs(max(prior), seasonPrior.takeIf { it.isNotEmpty() }?.let(::max), n)
    }

    // ---- message style (settings) ------------------------------------------------------------------

    fun styleFlow(): Flow<MessageStyle> = flow<MessageStyle>(KEY_STYLE).map { it?.value ?: MessageStyle.CLASSIC }
    suspend fun currentStyle(): MessageStyle = read<MessageStyle>(KEY_STYLE)?.value ?: MessageStyle.CLASSIC
    suspend fun saveStyle(style: MessageStyle) = put(KEY_STYLE, style)

    // ---- app updates --------------------------------------------------------------------------------

    suspend fun updateSettings(): il.deni.tracker.update.UpdateSettings = read<il.deni.tracker.update.UpdateSettings>(KEY_UPDATE)?.value ?: il.deni.tracker.update.UpdateSettings()
    suspend fun alarmSettings(): il.deni.tracker.alarm.AlarmSettings = read<il.deni.tracker.alarm.AlarmSettings>(KEY_ALARM)?.value ?: il.deni.tracker.alarm.AlarmSettings()
    suspend fun saveAlarmSettings(s: il.deni.tracker.alarm.AlarmSettings) = put(KEY_ALARM, s)
    suspend fun allStarSettings(): il.deni.tracker.allstar.AllStarSettings = read<il.deni.tracker.allstar.AllStarSettings>(KEY_ALLSTAR)?.value ?: il.deni.tracker.allstar.AllStarSettings()
    suspend fun saveAllStarSettings(s: il.deni.tracker.allstar.AllStarSettings) = put(KEY_ALLSTAR, s)
    suspend fun saveUpdateSettings(s: il.deni.tracker.update.UpdateSettings) = put(KEY_UPDATE, s)

    // ---- player names (Hebrew spellings you corrected) ----------------------------------------------

    fun playerNamesFlow(): Flow<Map<String, String>> = flow<Map<String, String>>(KEY_PLAYER_NAMES).map { it?.value.orEmpty() }
    suspend fun playerNameOverrides(): Map<String, String> = read<Map<String, String>>(KEY_PLAYER_NAMES)?.value.orEmpty()
    suspend fun savePlayerNameOverrides(m: Map<String, String>) = put(KEY_PLAYER_NAMES, m)

    /** The short Hebrew wording for common report types (firing, contract, injury, waive, hire), or null. */
    suspend fun composeReport(item: il.deni.tracker.news.NewsItem): String? {
        val ov = playerNameOverrides()
        val src = item.storyLead.ifBlank { item.lead }
        return il.deni.tracker.trade.ReportComposer.compose(src, newsSettings().reportEmoji) { il.deni.tracker.trade.PlayerNames.resolve(it, ov) }?.text
    }

    /**
     * Hebrew for a report that is not a trade/known pattern: first the optional Claude writer (a composed sentence),
     * otherwise on-device translation. Either way the result must pass [il.deni.tracker.news.HebrewChecker]; if it does
     * not, we return null (the English stays) instead of publishing nonsense.
     */
    suspend fun translateReport(item: il.deni.tracker.news.NewsItem): String? {
        val ov = playerNameOverrides()
        val english = item.storyLead.ifBlank { item.lead }
        val key = newsSettings().claudeKey.trim()
        if (key.isNotBlank() && writer != null) {
            val names = il.deni.tracker.trade.TradeParser.names(english).distinct().associateWith { il.deni.tracker.trade.PlayerNames.resolve(it, ov) }
            val he = writer.write(key, english, names)
            if (he != null && il.deni.tracker.news.HebrewChecker.check(he, english).ok) return he
        }
        val tr = translator ?: return null
        val prot = il.deni.tracker.trade.NamesProtector.protect(item.lead, item.athletes) { il.deni.tracker.trade.PlayerNames.resolve(it, ov) }
        val out = tr.translate(prot.text) ?: return null
        val he = il.deni.tracker.trade.NamesProtector.restore(out, prot)
        return he.takeIf { il.deni.tracker.news.HebrewChecker.check(it, item.lead).ok }
    }

    /** The Hebrew trade sentence in the "הסאנס מעבירים את … בטרייד ל… תמורת …" style. */
    suspend fun tradeHebrew(t: il.deni.tracker.trade.TradeInfo): String {
        val ov = playerNameOverrides()
        val resolved = t.allPlayers().associateWith { il.deni.tracker.trade.PlayerNames.resolve(it, ov) }
        return il.deni.tracker.trade.TradeHebrew.compose(t) { resolved[it] ?: it }
    }

    /** parse the trade again from the article text (picks the old parser missed); falls back to the stored one */
    private fun reparsedTrade(item: il.deni.tracker.news.NewsItem): il.deni.tracker.trade.TradeInfo? =
        il.deni.tracker.trade.TradeParser.parse(item.storyLead.ifBlank { item.lead })?.let { n -> n.copy() } ?: item.trade

    /** Rebuild a trade's Hebrew text (e.g. after you added a player name to the dictionary). */
    suspend fun rebuildTradeText(id: String): il.deni.tracker.news.NewsItem? {
        val item = newsItems().firstOrNull { it.id == id } ?: return null
        val t = reparsedTrade(item) ?: return item
        return item.copy(trade = t, hebrew = tradeHebrew(t)).also { storeNews(it) }
    }

    // ---- game day -----------------------------------------------------------------------------------

    suspend fun gameDaySettings(): il.deni.tracker.gameday.GameDaySettings = read<il.deni.tracker.gameday.GameDaySettings>(KEY_GAMEDAY)?.value ?: il.deni.tracker.gameday.GameDaySettings()
    suspend fun saveGameDaySettings(s: il.deni.tracker.gameday.GameDaySettings) = put(KEY_GAMEDAY, s)

    // ---- Shams reports (ESPN) ---------------------------------------------------------------------

    fun newsFlow(): Flow<List<il.deni.tracker.news.NewsItem>> = flow<List<il.deni.tracker.news.NewsItem>>(KEY_NEWS).map { it?.value.orEmpty() }
    suspend fun newsItems(): List<il.deni.tracker.news.NewsItem> = read<List<il.deni.tracker.news.NewsItem>>(KEY_NEWS)?.value.orEmpty()
    suspend fun newsSettings(): il.deni.tracker.news.NewsSettings = read<il.deni.tracker.news.NewsSettings>(KEY_NEWS_SETTINGS)?.value ?: il.deni.tracker.news.NewsSettings()
    suspend fun saveNewsSettings(s: il.deni.tracker.news.NewsSettings) = put(KEY_NEWS_SETTINGS, s)
    val translatorOrNull get() = translator

    suspend fun setCustomMessage(id: String, text: String?) {
        newsItems().firstOrNull { it.id == id }?.let { storeNews(it.copy(customMessage = text)) }
    }

    suspend fun saveNews(item: il.deni.tracker.news.NewsItem) = storeNews(item)

    private suspend fun storeNews(item: il.deni.tracker.news.NewsItem) {
        val list = newsItems().filter { it.id != item.id }
        put(KEY_NEWS, (listOf(item) + list).sortedByDescending { it.publishedMs }.take(60))
    }

    private fun relevantToDeni(item: il.deni.tracker.news.NewsItem, me: PlayerIdentity?) =
        item.mentionsDeni || (me != null && me.team.code in item.teamCodes)

    /**
     * One check of ESPN's NBA news. Returns the NEW Shams reports (stored, translated).
     * The very first check only records what already exists, so you never get a backlog of old news.
     */
    suspend fun pollNews(): List<il.deni.tracker.news.NewsItem> = newsLock.withLock { pollNewsLocked() }

    private val newsLock = Mutex()

    private suspend fun pollNewsLocked(): List<il.deni.tracker.news.NewsItem> {
        val src = news ?: return emptyList()
        val settings = newsSettings()
        val feed = src.feed()
        val seenCached = read<List<String>>(KEY_NEWS_SEEN)
        if (seenCached == null) { put(KEY_NEWS_SEEN, feed.map { it.id }); return emptyList() }
        val seen = seenCached.value.toMutableSet()
        val me = cachedIdentity()
        val out = ArrayList<il.deni.tracker.news.NewsItem>()
        val candidates = feed.filter(il.deni.tracker.news.EspnNewsParser::isCandidate)
        for (e in candidates.filter { it.id !in seen }.sortedBy { it.publishedMs }) {
            val item = try { src.report(e.id) } catch (ex: CancellationException) { throw ex } catch (ex: Exception) { continue } // retry next poll
            seen += e.id
            if (item == null) continue
            if (settings.onlyDeniAndTeam && !relevantToDeni(item, me)) continue
            val full = item.copy(hebrew = item.trade?.let { tradeHebrew(it) } ?: composeReport(item) ?: translateReport(item))
            storeNews(full)
            out += full
        }
        seen += feed.map { it.id }
        put(KEY_NEWS_SEEN, seen.toList().takeLast(500))
        return out
    }

    /** Translate again (e.g. after the offline model finished downloading). */
    suspend fun retranslate(id: String): il.deni.tracker.news.NewsItem? {
        val item = newsItems().firstOrNull { it.id == id } ?: return null
        val trade = if (item.trade != null) reparsedTrade(item) else null
        val he = (trade?.let { tradeHebrew(it) } ?: composeReport(item) ?: translateReport(item)) ?: return item
        return item.copy(hebrew = he, trade = trade ?: item.trade).also { storeNews(it) }
    }

    // ---- message ----------------------------------------------------------------------------------

    /** His team's W-L after [game], computed from results so it never lags the provider's record field. */
    internal fun recordAfter(game: GameSummary, detail: GameDetail, teamCode: String, schedule: List<GameSummary>): Pair<Int, Int>? {
        if (game.stage == Stage.PRESEASON) return null
        val counts = setOf(Stage.REGULAR, Stage.CUP)
        var w = 0; var l = 0
        var complete = true
        for (g in schedule) {
            if (g.stage !in counts || g.id == game.id || g.startUtcMs >= game.startUtcMs) continue
            if (g.status == GameStatus.POSTPONED || g.status == GameStatus.CANCELED) continue
            val me = g.side(teamCode); val opp = g.opponentOf(teamCode)
            if (g.status != GameStatus.FINAL || me?.score == null || opp?.score == null) { complete = false; break }
            if (me.score > opp.score) w++ else l++
        }
        val me = detail.summary.side(teamCode); val opp = detail.summary.opponentOf(teamCode)
        if (complete && me?.score != null && opp?.score != null) {
            if (game.stage in counts) { if (me.score > opp.score) w++ else l++ }
            return w to l
        }
        // fallback: the provider's own record for this game
        val rec = me?.record ?: game.side(teamCode)?.record
        return rec?.split("-")?.takeIf { it.size == 2 }?.let { (a, b) ->
            val x = a.trim().toIntOrNull(); val y = b.trim().toIntOrNull()
            if (x != null && y != null) x to y else null
        }
    }

    /** [style] = null uses the style chosen in settings. */
    // ---- quarter summaries (per game switch) ---------------------------------------------------------
    suspend fun quartersOn(gameId: String) = flag("quarters:$gameId")
    suspend fun setQuarters(gameId: String, on: Boolean) = if (on) setFlag("quarters:$gameId") else clearFlag("quarters:$gameId")

    /** Same message as the game summary, but with the stats up to the end of quarter [q] and a title line. Null if Deni has not played yet. */
    suspend fun quarterMessage(detail: GameDetail, q: Int): String? {
        val me = cachedIdentity()
        val line = findDeni(detail, me)?.takeIf { it.played } ?: return null
        val game = detail.summary
        val teamCode = line.teamCode
        val mine = game.side(teamCode) ?: return null
        val opp = game.opponentOf(teamCode) ?: return null
        val body = MessageFormatter.format(
            teamHe = TeamNames.he(mine.team), opponentHe = TeamNames.he(opp.team),
            teamScore = mine.score ?: 0, opponentScore = opp.score ?: 0,
            teamWins = null, teamLosses = null, line = line, highs = null, style = currentStyle(),
        )
        return "*${MessageFormatter.quarterTitle(q)}*\n$body"
    }

    suspend fun messageFor(detail: GameDetail, style: MessageStyle? = null): String {
        val me = cachedIdentity()
        val schedule = cachedSchedule()
        val game = detail.summary
        val line = findDeni(detail, me)
        val teamCode = line?.teamCode
            ?: me?.team?.code?.takeIf { game.involves(it) }
            ?: game.home.team.code
        val mine = game.side(teamCode)!!
        val opp = game.opponentOf(teamCode)!!
        val rec = recordAfter(game, detail, teamCode, schedule)
        val highs = if (line?.played == true) highsFor(game, schedule) else null
        return MessageFormatter.format(
            teamHe = TeamNames.he(mine.team), opponentHe = TeamNames.he(opp.team),
            teamScore = mine.score ?: 0, opponentScore = opp.score ?: 0,
            teamWins = rec?.first, teamLosses = rec?.second, line = line, highs = highs,
            style = style ?: currentStyle(),
        )
    }
}
