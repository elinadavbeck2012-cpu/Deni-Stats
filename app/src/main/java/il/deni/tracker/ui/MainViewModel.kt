package il.deni.tracker.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import il.deni.tracker.DeniApp
import il.deni.tracker.data.Cached
import il.deni.tracker.data.db.CareerGameEntity
import il.deni.tracker.domain.*
import il.deni.tracker.track.refreshEverything
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class MainViewModel(app: Application) : AndroidViewModel(app) {
    private val c = (app as DeniApp).container
    val repo = c.repo

    private fun <T> Flow<T>.state(initial: T) = stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), initial)

    val identity = repo.identityFlow().state(null)
    val schedule = repo.scheduleFlow().state(null)
    val averages = repo.averagesFlow().state(null)
    val standings = repo.standingsFlow().state(null)
    val career: StateFlow<List<CareerGameEntity>> = repo.careerFlow().state(emptyList())

    // synchronous source of truth for the settings screen (text fields must not lag behind the DB)
    private val _style = MutableStateFlow(MessageStyle.CLASSIC)
    val style: StateFlow<MessageStyle> = _style
    private var styleEdited = false
    init { viewModelScope.launch { val saved = repo.currentStyle(); if (!styleEdited) _style.value = saved } }
    fun saveStyle(s: MessageStyle) {
        styleEdited = true
        _style.value = s
        viewModelScope.launch { repo.saveStyle(s) }
    }
    fun setQuarters(gameId: String, on: Boolean) { viewModelScope.launch { repo.setQuarters(gameId, on) } }
    fun testNotification() = c.notifier.test()

    /** Sends a REAL notification of the given kind with realistic content, so you can see and tap it. */
    fun testNotification(kind: String, onResult: (String) -> Unit) {
        viewModelScope.launch {
            val now = System.currentTimeMillis()
            val sched = repo.cachedSchedule()
            val me = repo.cachedIdentity()
            val next = sched.firstOrNull { it.status == GameStatus.SCHEDULED }
            val last = sched.lastOrNull { it.status == GameStatus.FINAL }
            fun codeOf(g: GameSummary) = me?.team?.code?.takeIf { g.involves(it) } ?: g.home.team.code
            when (kind) {
                "report", "trade" -> {
                    val trade = kind == "trade"
                    val item = il.deni.tracker.news.NewsItem(
                        id = "test-$kind", publishedMs = now, headline = "TEST",
                        lead = if (trade) "The Suns are trading Jalen Green to the Pelicans for Dejounte Murray, a second-round pick and a second-round swap."
                        else "Deni Avdija has agreed to a four-year, \$156 million contract extension with the Portland Trail Blazers.",
                        kind = if (trade) il.deni.tracker.news.NewsKind.TRADE else il.deni.tracker.news.NewsKind.REPORT,
                        hebrew = if (trade) "הסאנס מעבירים את ג'יילן גרין בטרייד לפליקנס תמורת דז'נטה מארי, בחירת סיבוב שני והחלפת בחירת סיבוב שני"
                        else "דני אבדיה חתם על חוזה של 156 מיליון דולר ל4 שנים עם הבלייזרס",
                        teamCodes = if (trade) listOf("PHX", "NOP") else listOf("POR"),
                        athletes = if (trade) listOf(il.deni.tracker.trade.AthleteRef("4437244", "Jalen Green"), il.deni.tracker.trade.AthleteRef("3907497", "Dejounte Murray")) else emptyList(),
                        trade = if (trade) il.deni.tracker.trade.TradeParser.parse("The Phoenix Suns are trading Jalen Green to the New Orleans Pelicans for Dejounte Murray, a second-round pick and a second-round swap") else null,
                    )
                    repo.saveNews(item); c.notifier.news(item); onResult("נשלחה התראת ${if (trade) "טרייד" else "דיווח"}. לחץ עליה כדי לפתוח.")
                }
                "gameday" -> if (next == null) onResult("אין משחק עתידי בלוח") else { c.notifier.gameDay(next, codeOf(next)); onResult("נשלחה התראת גיים דיי") }
                "start" -> (next ?: last)?.let { g ->
                    val code = codeOf(g)
                    c.notifier.gameStarted(g.id, il.deni.tracker.domain.TeamNames.he(g.side(code)!!.team), il.deni.tracker.domain.TeamNames.he(g.opponentOf(code)!!.team))
                    onResult("נשלחה התראת תחילת משחק")
                } ?: onResult("אין משחק בלוח")
                "end" -> if (last == null) onResult("עוד אין משחק שהסתיים") else { c.notifier.gameEnded(last.id); onResult("נשלחה התראת סוף משחק (המשחק האחרון). לחץ עליה לפתיחה.") }
                "update" -> { c.notifier.updateAvailable("9.9"); onResult("נשלחה התראת עדכון (דוגמה)") }
                else -> { c.notifier.test(); onResult("נשלחה התראה") }
            }
        }
    }

    // ---- Shams reports ----
    val news = repo.newsFlow().state(emptyList())
    private val _newsSettings = MutableStateFlow(il.deni.tracker.news.NewsSettings())
    val newsSettings: StateFlow<il.deni.tracker.news.NewsSettings> = _newsSettings
    private var newsEdited = false
    init { viewModelScope.launch { val s = repo.newsSettings(); if (!newsEdited) _newsSettings.value = s } }
    fun saveNewsSettings(s: il.deni.tracker.news.NewsSettings) {
        newsEdited = true
        _newsSettings.value = s
        viewModelScope.launch { repo.saveNewsSettings(s) }
        il.deni.tracker.news.NewsScheduler.apply(getApplication(), s)
    }
    fun applyNewsSchedule() { viewModelScope.launch { il.deni.tracker.news.NewsScheduler.apply(getApplication(), repo.newsSettings()) } }
    /** state of the "check Shams reports" button on the home screen */
    sealed class NewsCheckUi {
        object Idle : NewsCheckUi(); object Checking : NewsCheckUi()
        class Done(val found: Int, val atMs: Long) : NewsCheckUi()
        class Failed(val atMs: Long) : NewsCheckUi()
    }
    val newsCheck = MutableStateFlow<NewsCheckUi>(NewsCheckUi.Idle)

    /** [manual] = the button; otherwise it is the automatic check every time the app is opened (only if reports are switched on). */
    fun checkNews(manual: Boolean) {
        if (newsCheck.value is NewsCheckUi.Checking) return
        viewModelScope.launch {
            if (!manual && !repo.newsSettings().enabled) return@launch
            newsCheck.value = NewsCheckUi.Checking
            newsCheck.value = try {
                val found = repo.pollNews()
                found.forEach { c.notifier.news(it) }
                NewsCheckUi.Done(found.size, System.currentTimeMillis())
            } catch (e: Exception) {
                NewsCheckUi.Failed(System.currentTimeMillis())
            }
        }
    }

    fun checkNowForNews() = il.deni.tracker.news.NewsScheduler.pollNow(getApplication())
    val playerNames = repo.playerNamesFlow().state(emptyMap())
    fun savePlayerNames(m: Map<String, String>) { viewModelScope.launch { repo.savePlayerNameOverrides(m) } }
    /** after saving names: wait for the save, then rebuild the sentence with them */
    fun rebuildTradeAfterNames(id: String) { viewModelScope.launch { kotlinx.coroutines.delay(150); repo.rebuildTradeText(id) } }
    fun rebuildTrade(id: String) { viewModelScope.launch { repo.rebuildTradeText(id) } }
    fun setCustomMessage(id: String, text: String?) { viewModelScope.launch { repo.setCustomMessage(id, text) } }
    fun retranslate(id: String) { viewModelScope.launch { repo.retranslate(id) } }
    suspend fun renderNewsImage(item: il.deni.tracker.news.NewsItem) = c.newsImage.renderFor(item, _newsSettings.value)
    val newsImage get() = c.newsImage
    val modelReady = MutableStateFlow<Boolean?>(null)
    val modelBusy = MutableStateFlow(false)
    fun checkModel() { viewModelScope.launch { modelReady.value = c.translator.isModelReady() } }
    fun downloadModel() {
        viewModelScope.launch { modelBusy.value = true; modelReady.value = c.translator.downloadModel(); modelBusy.value = false }
    }

    // ---- alarm-clock alerts ----
    private val _alarm = MutableStateFlow(il.deni.tracker.alarm.AlarmSettings())
    val alarm: StateFlow<il.deni.tracker.alarm.AlarmSettings> = _alarm
    private var alarmEdited = false
    init { viewModelScope.launch { val a = repo.alarmSettings(); if (!alarmEdited) _alarm.value = a } }
    fun saveAlarm(a: il.deni.tracker.alarm.AlarmSettings) { alarmEdited = true; _alarm.value = a; viewModelScope.launch { repo.saveAlarmSettings(a); c.alarms.rescheduleGameAlarms(repo.cachedSchedule(), a) } }
    fun testAlarm(kind: il.deni.tracker.alarm.AlarmKind) = il.deni.tracker.alarm.GameAlarm.ring(c.app, kind, "זו בדיקה – ככה השעון המעורר יראה")

    // ---- All-Star vote reminder ----
    private val _allStar = MutableStateFlow(il.deni.tracker.allstar.AllStarSettings())
    val allStar: StateFlow<il.deni.tracker.allstar.AllStarSettings> = _allStar
    private var allStarEdited = false
    init { viewModelScope.launch { val a = repo.allStarSettings(); if (!allStarEdited) _allStar.value = a; c.alarms.rescheduleAllStar(a) } }
    fun saveAllStar(a: il.deni.tracker.allstar.AllStarSettings) { allStarEdited = true; _allStar.value = a; viewModelScope.launch { repo.saveAllStarSettings(a); c.alarms.rescheduleAllStar(a) } }
    fun testAllStar(triple: Boolean) = c.notifier.allStar(il.deni.tracker.allstar.AllStar.message(_allStar.value, triple), triple)

    // ---- game day ----
    private val _gameDay = MutableStateFlow(il.deni.tracker.gameday.GameDaySettings())
    val gameDay: StateFlow<il.deni.tracker.gameday.GameDaySettings> = _gameDay
    private var gameDayEdited = false
    init { viewModelScope.launch { val g = repo.gameDaySettings(); if (!gameDayEdited) _gameDay.value = g } }
    fun saveGameDay(g: il.deni.tracker.gameday.GameDaySettings) {
        gameDayEdited = true
        _gameDay.value = g
        viewModelScope.launch {
            repo.saveGameDaySettings(g)
            c.alarms.rescheduleGameDay(repo.cachedSchedule(), g)
        }
    }
    val gameDayImage get() = c.gameDayImage
    suspend fun renderGameDay(game: GameSummary): java.io.File {
        val me = repo.ensureIdentity()
        val code = me.team.code.takeIf { game.involves(it) } ?: game.home.team.code
        return c.gameDayImage.render(game, code, _gameDay.value, _newsSettings.value.image)
    }

    // ---- app updates ----
    sealed class UpdateUi {
        object Idle : UpdateUi(); object Checking : UpdateUi(); object UpToDate : UpdateUi()
        class Available(val info: il.deni.tracker.update.UpdateInfo) : UpdateUi()
        class Downloading(val progress: Float) : UpdateUi()
        class Ready(val file: java.io.File, val info: il.deni.tracker.update.UpdateInfo) : UpdateUi()
        class Failed(val message: String) : UpdateUi()
    }
    val update = MutableStateFlow<UpdateUi>(UpdateUi.Idle)
    private val _updateSettings = MutableStateFlow(il.deni.tracker.update.UpdateSettings())
    val updateSettings: StateFlow<il.deni.tracker.update.UpdateSettings> = _updateSettings
    private var updateEdited = false
    init { viewModelScope.launch { val u = repo.updateSettings(); if (!updateEdited) _updateSettings.value = u } }
    fun saveUpdateSettings(u: il.deni.tracker.update.UpdateSettings) { updateEdited = true; _updateSettings.value = u; viewModelScope.launch { repo.saveUpdateSettings(u) } }
    val installedVersion: String get() = c.updater.installedVersion()
    fun checkUpdate(manual: Boolean) {
        if (update.value is UpdateUi.Checking || update.value is UpdateUi.Downloading) return
        viewModelScope.launch {
            val s = repo.updateSettings()
            if (!manual && !s.autoCheck) return@launch
            update.value = UpdateUi.Checking
            update.value = when (val r = c.updater.check(s)) {
                is il.deni.tracker.update.CheckResult.Available -> UpdateUi.Available(r.info)
                is il.deni.tracker.update.CheckResult.UpToDate -> UpdateUi.UpToDate
                is il.deni.tracker.update.CheckResult.Failed -> if (manual) UpdateUi.Failed(r.message) else UpdateUi.Idle
            }
        }
    }
    fun downloadUpdate(info: il.deni.tracker.update.UpdateInfo) {
        viewModelScope.launch {
            update.value = UpdateUi.Downloading(0f)
            update.value = try {
                UpdateUi.Ready(c.updater.download(info, repo.updateSettings()) { update.value = UpdateUi.Downloading(it) }, info)
            } catch (e: Exception) { UpdateUi.Failed("ההורדה נכשלה: ${e.message}") }
        }
    }
    val updater get() = c.updater

    /** a tab that is already open was tapped again: scroll it to its top / the current month */
    val reselect = kotlinx.coroutines.flow.MutableSharedFlow<String>(extraBufferCapacity = 4)
    fun tabReselected(route: String) { reselect.tryEmit(route) }

    val refreshing = MutableStateFlow(false)
    /** non-null while the last refresh failed (offline etc.): the UI shows cached data + "last updated". */
    val offlineError = MutableStateFlow<String?>(null)

    fun game(id: String): Flow<Cached<GameDetail>?> = repo.gameFlow(id)

    /** App opened / pull to refresh: identity (trades), schedule, alarms (also resumes tracking of a live game). */
    fun refreshAll() {
        if (refreshing.value) return
        viewModelScope.launch {
            refreshing.value = true
            try {
                repo.ensureIdentity()
                refreshEverything(c)
                offlineError.value = null
            } catch (e: Exception) {
                offlineError.value = e.message ?: e.javaClass.simpleName
            } finally {
                refreshing.value = false
            }
        }
    }

    /** One-shot refresh when a game screen opens (the service keeps live games fresh). */
    fun refreshGame(id: String) {
        viewModelScope.launch {
            try {
                repo.refreshGame(id)
                offlineError.value = null
            } catch (e: Exception) {
                offlineError.value = e.message ?: e.javaClass.simpleName
            }
        }
    }

    suspend fun messageFor(d: GameDetail): String = withContext(Dispatchers.Default) { repo.messageFor(d) }
    fun deniLine(d: GameDetail): PlayerLine? = repo.findDeni(d, identity.value?.value)
}
