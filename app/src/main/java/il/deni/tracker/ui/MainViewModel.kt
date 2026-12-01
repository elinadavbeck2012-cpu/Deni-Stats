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
    fun testNotification() = c.notifier.test()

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
    fun checkNowForNews() = il.deni.tracker.news.NewsScheduler.pollNow(getApplication())
    fun retranslate(id: String) { viewModelScope.launch { repo.retranslate(id) } }
    suspend fun renderNewsImage(item: il.deni.tracker.news.NewsItem) = c.newsImage.render(item, _newsSettings.value.image)
    val newsImage get() = c.newsImage
    val modelReady = MutableStateFlow<Boolean?>(null)
    val modelBusy = MutableStateFlow(false)
    fun checkModel() { viewModelScope.launch { modelReady.value = c.translator.isModelReady() } }
    fun downloadModel() {
        viewModelScope.launch { modelBusy.value = true; modelReady.value = c.translator.downloadModel(); modelBusy.value = false }
    }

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
        return c.gameDayImage.render(game, code, me.team.espnId, me.espnId, _gameDay.value, _newsSettings.value.image)
    }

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
