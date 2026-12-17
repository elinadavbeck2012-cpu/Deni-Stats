package il.deni.tracker.track

import android.content.Context
import androidx.work.*
import il.deni.tracker.DeniApp
import java.util.concurrent.TimeUnit

/**
 * Daily refresh: detects trades, postponements and time changes, re-arms the tip-off alarms.
 * Also refreshes the slow data (career log, averages, standings).
 */
class RefreshWorker(ctx: Context, params: WorkerParameters) : CoroutineWorker(ctx, params) {
    companion object {
        fun enqueueDaily(ctx: Context) {
            val req = PeriodicWorkRequestBuilder<RefreshWorker>(24, TimeUnit.HOURS)
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                .build()
            WorkManager.getInstance(ctx).enqueueUniquePeriodicWork("daily-refresh", ExistingPeriodicWorkPolicy.KEEP, req)
        }

        fun runNow(ctx: Context) {
            val req = OneTimeWorkRequestBuilder<RefreshWorker>()
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                .build()
            WorkManager.getInstance(ctx).enqueueUniqueWork("refresh-now", ExistingWorkPolicy.REPLACE, req)
        }
    }

    override suspend fun doWork(): Result {
        val c = (applicationContext as DeniApp).container
        return try {
            refreshEverything(c)
            Result.success()
        } catch (e: Exception) {
            Result.retry()
        }
    }
}

/** Shared by the worker and by the app when it is opened. */
suspend fun refreshEverything(c: il.deni.tracker.AppContainer) {
    val repo = c.repo
    runCatching { repo.refreshIdentity() }          // trade? new team becomes "his team"
    val schedule = repo.refreshSchedule()           // postponements / time changes
    c.alarms.rescheduleTipOffs(schedule)
    c.alarms.rescheduleGameDay(schedule, repo.gameDaySettings())
    c.alarms.rescheduleGameAlarms(schedule, repo.alarmSettings())
    c.alarms.rescheduleAllStar(repo.allStarSettings())
    runCatching { repo.refreshCareer() }
    runCatching { repo.refreshAverages() }
    runCatching { repo.refreshStandings() }
    runCatching { checkForUpdateAndNotify(c) }
}

/** Daily: if a newer version is published, notify once per version. */
suspend fun checkForUpdateAndNotify(c: il.deni.tracker.AppContainer) {
    val settings = c.repo.updateSettings()
    if (!settings.autoCheck) return
    val r = c.updater.check(settings)
    if (r is il.deni.tracker.update.CheckResult.Available && c.repo.text("update_notified") != r.info.versionName) {
        c.repo.putText("update_notified", r.info.versionName)
        c.notifier.updateAvailable(r.info.versionName)
    }
}
