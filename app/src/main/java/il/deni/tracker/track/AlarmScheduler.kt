package il.deni.tracker.track

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import il.deni.tracker.domain.*

/**
 * Exact alarms at tip-off (AlarmManager.setExactAndAllowWhileIdle) that start the foreground
 * tracking service even when the app is closed. Re-created from the cached schedule on boot.
 */
class AlarmScheduler(private val ctx: Context) {
    companion object {
        const val ACTION_TIPOFF = "il.deni.tracker.TIPOFF"
        const val ACTION_RECHECK = "il.deni.tracker.RECHECK"
        const val ACTION_GAMEDAY = "il.deni.tracker.GAMEDAY"
        const val EXTRA_GAME = "gameId"
        private const val HORIZON_MS = 21L * 24 * 3600_000
        private const val LATE_JOIN_MS = 4L * 3600_000
    }

    private val am get() = ctx.getSystemService(Context.ALARM_SERVICE) as AlarmManager
    private val prefs get() = ctx.getSharedPreferences("alarms", Context.MODE_PRIVATE)

    private fun pi(action: String, receiver: Class<*>, gameId: String, flags: Int): PendingIntent? {
        val i = Intent(ctx, receiver).setAction(action).putExtra(EXTRA_GAME, gameId)
        return PendingIntent.getBroadcast(ctx, (action + gameId).hashCode(), i, flags or PendingIntent.FLAG_IMMUTABLE)
    }

    private fun setExact(atMs: Long, pi: PendingIntent) {
        val canExact = Build.VERSION.SDK_INT < 31 || am.canScheduleExactAlarms()
        if (canExact) am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, atMs, pi)
        else am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, atMs, pi) // user revoked exact alarms: best effort
    }

    /**
     * Replace all tip-off alarms with the ones for [games]. A game that should already be in
     * progress (started within the last 4 h, not final) gets an immediate alarm, which is how
     * tracking resumes after a reboot / app update in the middle of a game.
     */
    fun rescheduleTipOffs(games: List<GameSummary>, nowMs: Long = System.currentTimeMillis()) {
        prefs.getStringSet("tipoffs", emptySet())!!.forEach { cancelTipOff(it) }
        val ids = HashSet<String>()
        for (g in games) {
            val live = g.status == GameStatus.LIVE ||
                (g.status == GameStatus.SCHEDULED && g.startUtcMs <= nowMs && nowMs - g.startUtcMs < 50 * 60_000)
            when {
                live && nowMs - g.startUtcMs < LATE_JOIN_MS -> { setExact(nowMs + 3_000, pi(ACTION_TIPOFF, TipOffReceiver::class.java, g.id, PendingIntent.FLAG_UPDATE_CURRENT)!!); ids += g.id }
                g.status == GameStatus.SCHEDULED && g.startUtcMs > nowMs && g.startUtcMs - nowMs < HORIZON_MS -> {
                    setExact(g.startUtcMs, pi(ACTION_TIPOFF, TipOffReceiver::class.java, g.id, PendingIntent.FLAG_UPDATE_CURRENT)!!); ids += g.id
                }
            }
        }
        prefs.edit().putStringSet("tipoffs", ids).apply()
    }

    /** "Game day" notification: one exact alarm per upcoming game, [leadMinutes] before tip-off (6 h 5 min by default). */
    fun rescheduleGameDay(games: List<GameSummary>, s: il.deni.tracker.gameday.GameDaySettings, nowMs: Long = System.currentTimeMillis()) {
        prefs.getStringSet("gameday", emptySet())!!.forEach { id ->
            // cancel with an identical PendingIntent (same action, request code and flags as when it was set)
            pi(ACTION_GAMEDAY, GameDayReceiver::class.java, id, PendingIntent.FLAG_UPDATE_CURRENT)?.let { am.cancel(it); it.cancel() }
        }
        val ids = HashSet<String>()
        if (s.enabled) for (g in games) {
            val fire = il.deni.tracker.gameday.GameDayTiming.fireTime(g.startUtcMs, s)
            if (g.status == GameStatus.SCHEDULED && fire > nowMs && g.startUtcMs - nowMs < HORIZON_MS) {
                setExact(fire, pi(ACTION_GAMEDAY, GameDayReceiver::class.java, g.id, PendingIntent.FLAG_UPDATE_CURRENT)!!)
                ids += g.id
            }
        }
        prefs.edit().putStringSet("gameday", ids).apply()
    }

    private fun cancelTipOff(gameId: String) {
        pi(ACTION_TIPOFF, TipOffReceiver::class.java, gameId, PendingIntent.FLAG_UPDATE_CURRENT)?.let { am.cancel(it); it.cancel() }
    }

    /** Re-check a finished game later: ESPN sometimes corrects box-score stats after the game. */
    fun scheduleRechecks(gameId: String, finalMs: Long) {
        listOf(30 * 60_000L, 3 * 3600_000L, 12 * 3600_000L).forEachIndexed { n, delay ->
            val i = Intent(ctx, RecheckReceiver::class.java).setAction(ACTION_RECHECK).putExtra(EXTRA_GAME, gameId)
            val p = PendingIntent.getBroadcast(ctx, ("$ACTION_RECHECK$gameId$n").hashCode(), i, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
            am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, finalMs + delay, p)
        }
    }
}
