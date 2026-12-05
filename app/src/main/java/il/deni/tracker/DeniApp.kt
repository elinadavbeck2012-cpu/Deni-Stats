package il.deni.tracker

import android.app.Application
import il.deni.tracker.data.*
import il.deni.tracker.data.db.AppDb
import il.deni.tracker.data.espn.EspnSource
import il.deni.tracker.data.nba.NbaSource
import il.deni.tracker.track.AlarmScheduler
import il.deni.tracker.track.Notifier
import il.deni.tracker.track.RefreshWorker

/** Manual dependency container (single user app, no DI framework needed). */
class AppContainer(val app: Application) {
    private val http = OkHttpHttp()
    val db = AppDb.create(app)
    val nba = NbaSource(http)
    // ESPN is primary; NBA.com takes over automatically if ESPN fails or changes structure.
    val translator = il.deni.tracker.news.MlKitTranslator()
    val repo = Repository(db.dao(), FallbackDataSource(EspnSource(http), nba), nba, il.deni.tracker.news.EspnNewsSource(http), translator, il.deni.tracker.news.ClaudeWriter())
    val newsImage = il.deni.tracker.news.NewsImage(app)
    val gameDayImage = il.deni.tracker.gameday.GameDayImage(app)
    val updater = il.deni.tracker.update.Updater(app)
    val alarms = AlarmScheduler(app)
    val notifier = Notifier(app)
}

class DeniApp : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
        container.notifier.createChannels()
        RefreshWorker.enqueueDaily(this)
    }
}
