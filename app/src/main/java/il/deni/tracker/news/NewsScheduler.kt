package il.deni.tracker.news

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import androidx.work.*
import il.deni.tracker.DeniApp
import il.deni.tracker.track.Notifier
import java.util.concurrent.TimeUnit

/**
 * Checks ESPN for new Shams reports in the background:
 *  - an exact alarm chain every N minutes (3/5/10/15) that runs a short expedited job,
 *  - plus a 15-minute WorkManager safety net in case the chain is ever broken.
 * Android's Doze mode can stretch the interval to ~10-15 min while the phone sleeps untouched.
 */
object NewsScheduler {
    private const val PREFS = "news_prefs"
    private const val UNIQUE_POLL = "news-poll"
    private const val UNIQUE_SAFETY = "news-safety"

    fun apply(ctx: Context, s: NewsSettings) {
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean("enabled", s.enabled).putInt("interval", s.intervalMin).apply()
        if (!s.enabled) { cancel(ctx); return }
        scheduleNext(ctx, s.intervalMin)
        WorkManager.getInstance(ctx).enqueueUniquePeriodicWork(
            UNIQUE_SAFETY, ExistingPeriodicWorkPolicy.UPDATE,
            PeriodicWorkRequestBuilder<NewsPollWorker>(15, TimeUnit.MINUTES)
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()).build(),
        )
    }

    fun cancel(ctx: Context) {
        (ctx.getSystemService(Context.ALARM_SERVICE) as AlarmManager).cancel(pending(ctx))
        WorkManager.getInstance(ctx).cancelUniqueWork(UNIQUE_SAFETY)
    }

    private fun pending(ctx: Context) = PendingIntent.getBroadcast(
        ctx, 4711, Intent(ctx, NewsAlarmReceiver::class.java).setAction("il.deni.tracker.NEWS_POLL"),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )

    fun scheduleNext(ctx: Context, intervalMin: Int) {
        val am = ctx.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val at = System.currentTimeMillis() + intervalMin.coerceIn(1, 60) * 60_000L
        if (Build.VERSION.SDK_INT < 31 || am.canScheduleExactAlarms()) am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pending(ctx))
        else am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pending(ctx))
    }

    fun pollNow(ctx: Context) {
        val req = OneTimeWorkRequestBuilder<NewsPollWorker>()
            .setExpedited(OutOfQuotaPolicy.RUN_AS_NON_EXPEDITED_WORK_REQUEST)
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()).build()
        WorkManager.getInstance(ctx).enqueueUniqueWork(UNIQUE_POLL, ExistingWorkPolicy.KEEP, req)
    }

    fun armedFromPrefs(ctx: Context): Pair<Boolean, Int> =
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).let { it.getBoolean("enabled", true) to it.getInt("interval", 5) }
}

class NewsAlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val (enabled, interval) = NewsScheduler.armedFromPrefs(context)
        if (!enabled) return
        NewsScheduler.scheduleNext(context, interval) // keep the chain going first
        NewsScheduler.pollNow(context)
    }
}

class NewsPollWorker(ctx: Context, params: WorkerParameters) : CoroutineWorker(ctx, params) {
    override suspend fun getForegroundInfo(): ForegroundInfo {
        val c = (applicationContext as DeniApp).container
        val n = c.notifier.liveNotification(null, "בודק דיווחים חדשים", "רגע…")
        return if (Build.VERSION.SDK_INT >= 29) ForegroundInfo(Notifier.ID_NEWS_CHECK, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        else ForegroundInfo(Notifier.ID_NEWS_CHECK, n)
    }

    override suspend fun doWork(): Result {
        val c = (applicationContext as DeniApp).container
        if (!c.repo.newsSettings().enabled) return Result.success()
        return try {
            c.repo.pollNews().forEach { c.notifier.news(it) }
            Result.success()
        } catch (e: Exception) {
            Result.retry()
        }
    }
}
