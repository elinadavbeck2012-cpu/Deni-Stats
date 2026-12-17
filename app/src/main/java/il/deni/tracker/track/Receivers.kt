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
                app.container.alarms.rescheduleGameAlarms(app.container.repo.cachedSchedule(), app.container.repo.alarmSettings())
                app.container.alarms.rescheduleAllStar(app.container.repo.allStarSettings())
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

/**
 * Alarm-clock alerts that do not depend on the app being open: an exact alarm at tip-off rings by itself;
 * an exact alarm ~2h20m after tip-off starts checking the game every 3 min and rings the moment it is final.
 */
class GameAlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val id = intent.getStringExtra(AlarmScheduler.EXTRA_GAME) ?: return
        val c = (context.applicationContext as DeniApp).container
        val action = intent.action
        val pending = goAsync()
        CoroutineScope(Dispatchers.Default).launch {
            try {
                withTimeout(9_000) {
                    val s = c.repo.alarmSettings()
                    val game = c.repo.gameSummary(id)
                    val label = game?.let { g -> val me = c.repo.cachedIdentity(); val mine = me?.team?.code?.takeIf { g.involves(it) } ?: g.home.team.code
                        il.deni.tracker.domain.TeamNames.he(g.side(mine)!!.team) + " נגד " + il.deni.tracker.domain.TeamNames.he(g.opponentOf(mine)!!.team) }.orEmpty()
                    when (action) {
                        AlarmScheduler.ACTION_RING_START -> if (s.onStart && !c.repo.flag("alarm:start:$id")) {
                            c.repo.setFlag("alarm:start:$id")
                            il.deni.tracker.alarm.GameAlarm.ring(context, il.deni.tracker.alarm.AlarmKind.START, label)
                        }
                        AlarmScheduler.ACTION_RING_END -> if (s.onEnd && !c.repo.flag("alarm:end:$id")) {
                            val started = game?.startUtcMs ?: 0L
                            val status = try { c.repo.refreshGame(id).summary.status } catch (e: Exception) { null }
                            when {
                                status == il.deni.tracker.domain.GameStatus.FINAL -> {
                                    c.repo.setFlag("alarm:end:$id")
                                    il.deni.tracker.alarm.GameAlarm.ring(context, il.deni.tracker.alarm.AlarmKind.END, "$label · ההודעה מוכנה לשליחה")
                                }
                                status == il.deni.tracker.domain.GameStatus.POSTPONED || status == il.deni.tracker.domain.GameStatus.CANCELED -> {}
                                System.currentTimeMillis() - started < 6 * 3600_000L -> c.alarms.scheduleEndCheck(id, 3 * 60_000L)
                            }
                        }
                    }
                }
            } catch (e: Exception) {
                Log.w("Deni", "game alarm failed: $e")
                if (action == AlarmScheduler.ACTION_RING_END) c.alarms.scheduleEndCheck(id, 3 * 60_000L)
            } finally { pending.finish() }
        }
    }
}

/** Daily "vote for Deni" reminder (07:00, Saturday 19:00 by default) with copy / send-to-channel buttons. */
class AllStarReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val c = (context.applicationContext as DeniApp).container
        val pending = goAsync()
        CoroutineScope(Dispatchers.Default).launch {
            try {
                withTimeout(8_000) {
                    val s = c.repo.allStarSettings()
                    val now = System.currentTimeMillis()
                    // this alarm is for the fire time that just passed; work out whether that day was a triple day
                    val fireDay = il.deni.tracker.domain.Time.israel(now).toLocalDate().toString()
                    if (s.enabled) c.notifier.allStar(il.deni.tracker.allstar.AllStar.message(s, fireDay in s.tripleDays), fireDay in s.tripleDays)
                    c.alarms.rescheduleAllStar(s, now + 60_000)
                }
            } catch (e: Exception) {
                Log.w("Deni", "all-star reminder failed: $e")
            } finally { pending.finish() }
        }
    }
}
