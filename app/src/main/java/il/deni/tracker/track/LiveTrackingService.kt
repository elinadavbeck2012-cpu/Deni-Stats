package il.deni.tracker.track

import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.IBinder
import android.os.PowerManager
import androidx.core.app.ServiceCompat
import il.deni.tracker.DeniApp
import il.deni.tracker.domain.*
import kotlinx.coroutines.*

/** Foreground service: polls the live game every ~17 s, shows the score ongoing, stops after the final. */
class LiveTrackingService : Service() {
    companion object {
        fun intent(ctx: Context, gameId: String) =
            Intent(ctx, LiveTrackingService::class.java).putExtra(AlarmScheduler.EXTRA_GAME, gameId)
        private const val KEY_ACTIVE = "tracking:active"
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var job: Job? = null
    private var currentGame: String? = null
    private var wakeLock: PowerManager.WakeLock? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val c = (application as DeniApp).container
        // startForeground first: Android gives us 5 s
        ServiceCompat.startForeground(
            this, Notifier.ID_LIVE,
            c.notifier.liveNotification(intent?.getStringExtra(AlarmScheduler.EXTRA_GAME), "מעקב אחרי דני אבדיה", "טוען נתוני משחק…"),
            if (android.os.Build.VERSION.SDK_INT >= 29) ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC else 0,
        )
        val requested = intent?.getStringExtra(AlarmScheduler.EXTRA_GAME)
        scope.launch {
            val gameId = requested ?: c.repo.text(KEY_ACTIVE)
            if (gameId == null) { stop(); return@launch }
            if (gameId == currentGame && job?.isActive == true) return@launch
            job?.cancel()
            currentGame = gameId
            job = launch { track(c, gameId) }
        }
        return START_STICKY // if the system kills us mid-game it restarts us and we resume via KEY_ACTIVE
    }

    private suspend fun track(c: il.deni.tracker.AppContainer, gameId: String) {
        val repo = c.repo
        val pm = getSystemService(Context.POWER_SERVICE) as PowerManager
        wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "deni:live").apply { acquire(6 * 3600_000L) }
        repo.putText(KEY_ACTIVE, gameId)
        val tipOff = repo.gameSummary(gameId)?.startUtcMs ?: System.currentTimeMillis()
        val host = ServiceHost(c, gameId)
        val result = try {
            GameTracker(host, System::currentTimeMillis, { delay(it) }).run(gameId, tipOff)
        } finally {
            wakeLock?.let { if (it.isHeld) it.release() }
        }
        repo.clearFlag(KEY_ACTIVE)
        if (result == TrackerResult.NOT_STARTED || result == TrackerResult.POSTPONED) {
            // delay / postponement: refresh the schedule so alarms follow the new time
            runCatching { repo.refreshSchedule().let { c.alarms.rescheduleTipOffs(it) } }
        }
        stop()
    }

    private fun stop() {
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onDestroy() {
        scope.cancel()
        wakeLock?.let { if (it.isHeld) it.release() }
        super.onDestroy()
    }
}

private class ServiceHost(private val c: il.deni.tracker.AppContainer, private val gameId: String) : TrackerHost {
    private val repo = c.repo

    override suspend fun fetch(gameId: String) = repo.refreshGame(gameId)
    override suspend fun startNotified(gameId: String) = repo.flag("notified:start:$gameId")

    private suspend fun names(d: GameDetail): Pair<String, String> {
        val me = repo.cachedIdentity()
        val mine = me?.team?.code?.takeIf { d.summary.involves(it) } ?: d.summary.home.team.code
        return TeamNames.he(d.summary.side(mine)!!.team) to TeamNames.he(d.summary.opponentOf(mine)!!.team)
    }

    override suspend fun onStart(d: GameDetail, silent: Boolean) {
        repo.setFlag("notified:start:$gameId")
        if (!silent) names(d).let { (a, b) -> c.notifier.gameStarted(gameId, a, b) }
        if (!silent && repo.alarmSettings().onStart && !repo.flag("alarm:start:$gameId")) { repo.setFlag("alarm:start:$gameId"); names(d).let { (a, b) -> il.deni.tracker.alarm.GameAlarm.ring(c.app, il.deni.tracker.alarm.AlarmKind.START, "$a נגד $b") } }
    }

    override suspend fun onProgress(d: GameDetail) {
        if (d.summary.status == GameStatus.FINAL && repo.alarmSettings().onEnd && !repo.flag("alarm:end:$gameId")) {
            repo.setFlag("alarm:end:$gameId")
            names(d).let { (a, b) -> il.deni.tracker.alarm.GameAlarm.ring(c.app, il.deni.tracker.alarm.AlarmKind.END, "$a נגד $b · ההודעה מוכנה לשליחה") }
        }
        quarterSummary(d)
        val me = repo.cachedIdentity()
        c.notifier.updateLive(gameId, d, me, repo.findDeni(d, me))
    }

    /** Quarter summaries (if switched on for this game): Q1, half-time (Q2) and Q3. The end of Q4 is the normal game summary. */
    private suspend fun quarterSummary(d: GameDetail) {
        if (d.summary.status != GameStatus.LIVE || !repo.quartersOn(gameId)) return
        val q = if (d.summary.onBreak) d.summary.period else d.summary.period - 1
        if (q !in 1..3 || repo.flag("qsum:$gameId:$q")) return
        val text = repo.quarterMessage(d, q) ?: return
        repo.setFlag("qsum:$gameId:$q")
        repo.putText("qmsg:$gameId:$q", text)
        c.notifier.quarter(gameId, q, text)
    }

    override suspend fun onFinalStable(d: GameDetail) {
        runCatching { repo.refreshSchedule() }   // so the W-L record includes this game
        runCatching { repo.refreshCareer() }
        val d2 = runCatching { repo.refreshGame(gameId) }.getOrDefault(d)
        repo.putText(il.deni.tracker.data.Repository.messageKey(gameId), repo.messageFor(d2))
        repo.putText("messagebase:$gameId", repo.messageFor(d2, il.deni.tracker.domain.MessageStyle.CLASSIC))
        if (!repo.flag("notified:end:$gameId")) {
            repo.setFlag("notified:end:$gameId")
            c.notifier.gameEnded(gameId)
        }
        c.alarms.scheduleRechecks(gameId, System.currentTimeMillis())
    }

    override suspend fun onPostponed(d: GameDetail) {
        names(d).let { (a, b) -> c.notifier.gamePostponed(gameId, a, b) }
    }
}

