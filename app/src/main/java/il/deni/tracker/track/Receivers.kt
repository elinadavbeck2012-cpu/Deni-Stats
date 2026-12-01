package il.deni.tracker.track

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import androidx.core.content.ContextCompat
import il.deni.tracker.DeniApp
import il.deni.tracker.data.Repository
import kotlinx.coroutines.*

/** Fires at tip-off (exact alarm) and starts the foreground tracking service. */
class TipOffReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val id = intent.getStringExtra(AlarmScheduler.EXTRA_GAME) ?: return
        try {
            ContextCompat.startForegroundService(context, LiveTrackingService.intent(context, id))
        } catch (e: Exception) {
            Log.e("Deni", "could not start tracking service", e)
        }
    }
}

/** Phone rebooted / app updated / time changed: rebuild alarms from the cached schedule, no network needed. */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val expected = setOf(Intent.ACTION_BOOT_COMPLETED, Intent.ACTION_MY_PACKAGE_REPLACED, Intent.ACTION_TIMEZONE_CHANGED, Intent.ACTION_TIME_CHANGED)
        if (intent.action !in expected) return
        val app = context.applicationContext as DeniApp
        val pending = goAsync()
        CoroutineScope(Dispatchers.Default).launch {
            try {
                withTimeout(8_000) {
                    app.container.alarms.rescheduleTipOffs(app.container.repo.cachedSchedule())
                }
                RefreshWorker.enqueueDaily(context)
                il.deni.tracker.news.NewsScheduler.apply(context, app.container.repo.newsSettings())
                app.container.alarms.rescheduleGameDay(app.container.repo.cachedSchedule(), app.container.repo.gameDaySettings())
                RefreshWorker.runNow(context) // fresh schedule as soon as the network is up
            } catch (e: Exception) {
                Log.e("Deni", "boot reschedule failed", e)
            } finally {
                pending.finish()
            }
        }
    }
}

/**
 * Some time after a game: refetch the box score. If ESPN corrected a stat the message is
 * regenerated and you get a "message updated" notification.
 */
class RecheckReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val id = intent.getStringExtra(AlarmScheduler.EXTRA_GAME) ?: return
        val c = (context.applicationContext as DeniApp).container
        val pending = goAsync()
        CoroutineScope(Dispatchers.Default).launch {
            try {
                withTimeout(9_000) {
                    // compare in the classic style so changing the message design never looks like a stat correction
                    val oldBase = c.repo.text("messagebase:$id")
                    val d = c.repo.refreshGame(id)
                    val freshBase = c.repo.messageFor(d, il.deni.tracker.domain.MessageStyle.CLASSIC)
                    if (oldBase != null && oldBase != freshBase) {
                        c.repo.putText("messagebase:$id", freshBase)
                        c.repo.putText(Repository.messageKey(id), c.repo.messageFor(d))
                        c.notifier.messageUpdated(id)
                    }
                }
            } catch (e: Exception) {
                Log.w("Deni", "recheck failed: $e")
            } finally {
                pending.finish()
            }
        }
    }
}

/** Fires [GameDaySettings.leadMinutes] before tip-off: posts the "game day" notification. */
class GameDayReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val id = intent.getStringExtra(AlarmScheduler.EXTRA_GAME) ?: return
        val c = (context.applicationContext as DeniApp).container
        val pending = goAsync()
        CoroutineScope(Dispatchers.Default).launch {
            try {
                withTimeout(8_000) {
                    val game = c.repo.gameSummary(id) ?: return@withTimeout
                    if (!c.repo.gameDaySettings().enabled || game.status != il.deni.tracker.domain.GameStatus.SCHEDULED) return@withTimeout
                    val me = c.repo.cachedIdentity()
                    c.notifier.gameDay(game, me?.team?.code?.takeIf { game.involves(it) } ?: game.home.team.code)
                }
            } catch (e: Exception) {
                Log.w("Deni", "game day notification failed: $e")
            } finally {
                pending.finish()
            }
        }
    }
}
