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
