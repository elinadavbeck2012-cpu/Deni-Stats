package il.deni.tracker.track

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import il.deni.tracker.MainActivity
import il.deni.tracker.R
import il.deni.tracker.domain.*

class Notifier(private val ctx: Context) {
    companion object {
        const val CH_EVENTS = "game_events"
        const val CH_LIVE = "live_tracking"
        const val ID_LIVE = 4242
        const val ID_NEWS_CHECK = 4243
        const val CH_NEWS = "news_reports"
        private const val RLM = MessageFormatter.RLM
    }

    private val nm get() = ctx.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

    fun createChannels() {
        if (Build.VERSION.SDK_INT < 26) return
        nm.createNotificationChannel(NotificationChannel(CH_EVENTS, "תחילת וסיום משחק", NotificationManager.IMPORTANCE_HIGH))
        nm.createNotificationChannel(NotificationChannel(CH_NEWS, "דיווחים של שאמז", NotificationManager.IMPORTANCE_HIGH))
        nm.createNotificationChannel(NotificationChannel(CH_LIVE, "מעקב חי אחרי המשחק", NotificationManager.IMPORTANCE_LOW))
    }

    private fun openGame(gameId: String?): PendingIntent {
        val i = Intent(ctx, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            .apply { gameId?.let { putExtra(MainActivity.EXTRA_GAME_ID, it) } }
        return PendingIntent.getActivity(ctx, gameId?.hashCode() ?: 0, i, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
    }

    private fun canNotify() = Build.VERSION.SDK_INT < 33 ||
        ContextCompat.checkSelfPermission(ctx, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

    private fun post(id: Int, n: Notification) { if (canNotify()) runCatching { nm.notify(id, n) } }

    // ---- ongoing notification of the foreground service -------------------------------------------

    fun liveNotification(gameId: String?, title: String, text: String, bigText: String? = null): Notification =
        NotificationCompat.Builder(ctx, CH_LIVE)
            .setSmallIcon(R.drawable.ic_stat_deni)
            .setContentTitle(title).setContentText(text)
            .apply { if (bigText != null) setStyle(NotificationCompat.BigTextStyle().bigText(bigText)) }
            .setOngoing(true).setOnlyAlertOnce(true).setSilent(true)
            .setCategory(NotificationCompat.CATEGORY_PROGRESS)
            .setContentIntent(openGame(gameId))
            .build()

    fun updateLive(gameId: String, d: GameDetail, me: PlayerIdentity?, deni: PlayerLine?) {
        val g = d.summary
        val mine = me?.team?.code?.takeIf { g.involves(it) } ?: g.home.team.code
        val a = g.side(mine)!!; val b = g.opponentOf(mine)!!
        val title = "${TeamNames.he(a.team)} ${a.score ?: 0}$RLM-$RLM${b.score ?: 0} ${TeamNames.he(b.team)}"
        val clock = when {
            g.status == GameStatus.FINAL -> "הסתיים"
            g.onBreak && g.period == 2 -> "מחצית"
            g.onBreak -> "סוף ${Hebrew.periodLabel(g.period)}"
            else -> "${Hebrew.periodLabel(g.period)} · ${g.clock}"
        }
        val status = when {
            g.status != GameStatus.LIVE || deni == null -> ""
            deni.ejected -> " · דני הורחק"
            deni.onCourt == true -> " · דני על המגרש"
            deni.onCourt == false -> " · דני על הספסל"
            else -> ""
        }
        // Deni's line so far: points, rebounds, assists (+ minutes in the expanded view)
        val stats = deni?.takeIf { it.played }?.let { "${it.pts} נק׳ · ${it.reb} ריב׳ · ${it.ast} אס׳" }
        val text = clock + status + (stats?.let { " · $it" } ?: "")
        val big = if (stats != null) "$clock$status\n$stats · ${deni.minutes} דק׳ · ${deni.stl} חט׳ · ${deni.blk} חס׳" else null
        post(ID_LIVE, liveNotification(gameId, title, text, big))
    }

    // ---- events ----------------------------------------------------------------------------------------

    fun gameStarted(gameId: String, teamHe: String, opponentHe: String) =
        post(gameId.hashCode() + 1, event(gameId, "המשחק התחיל: $teamHe נגד $opponentHe"))

    fun gameEnded(gameId: String) =
        post(gameId.hashCode() + 2, event(gameId, "המשחק נגמר, ההודעה מוכנה", withShare = true))

    fun messageUpdated(gameId: String) =
        post(gameId.hashCode() + 3, event(gameId, "הסטטיסטיקה תוקנה, ההודעה עודכנה", withShare = true))

    fun gamePostponed(gameId: String, teamHe: String, opponentHe: String) =
        post(gameId.hashCode() + 4, event(gameId, "המשחק נדחה: $teamHe נגד $opponentHe"))

    /** A newer version of the app is available: tap opens the updates screen. */
    fun updateAvailable(version: String) {
        val open = Intent(ctx, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP).putExtra(MainActivity.EXTRA_ROUTE, "settings/updates")
        val n = NotificationCompat.Builder(ctx, CH_EVENTS)
            .setSmallIcon(R.drawable.ic_stat_deni).setContentTitle("עדכון זמין לאפליקציה 🆕")
            .setContentText("גרסה $version מוכנה. לחץ כדי להוריד ולהתקין.")
            .setPriority(NotificationCompat.PRIORITY_HIGH).setAutoCancel(true)
            .setContentIntent(PendingIntent.getActivity(ctx, 9001, open, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE))
            .build()
        post(9001, n)
    }

    /** "Game day": tap = the game-day graphic in the app; the action sends image + text to the channel. */
    fun gameDay(game: GameSummary, myCode: String) {
        val open = Intent(ctx, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP).putExtra(MainActivity.EXTRA_GAMEDAY_ID, game.id)
        val share = Intent(ctx, ShareActivity::class.java).putExtra(ShareActivity.EXTRA_GAMEDAY_ID, game.id)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_ANIMATION)
        val code = game.id.hashCode() + 11
        val n = NotificationCompat.Builder(ctx, CH_EVENTS)
            .setSmallIcon(R.drawable.ic_stat_deni).setContentTitle("יום משחק 🏀🇮🇱")
            .setContentText(il.deni.tracker.gameday.GameDayMessage.notificationText(game, myCode))
            .setPriority(NotificationCompat.PRIORITY_HIGH).setAutoCancel(true)
            .setContentIntent(PendingIntent.getActivity(ctx, code, open, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE))
            .addAction(0, "שלח לערוץ", PendingIntent.getActivity(ctx, code + 1, share, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE))
            .build()
        post(code, n)
    }

    /** A new Shams report: text in the notification, tap = open it in the app (copy / send to channel). */
    fun news(item: il.deni.tracker.news.NewsItem) {
        val title = if (item.kind == il.deni.tracker.news.NewsKind.TRADE) "טרייד בNBA 🚨" else "דיווח 🚨"
        val body = il.deni.tracker.news.NewsMessage.preview(item).let { if (item.hebrew == null) "$it\n(תרגום לא זמין)" else it }
        val open = Intent(ctx, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP).putExtra(MainActivity.EXTRA_NEWS_ID, item.id)
        val share = Intent(ctx, ShareActivity::class.java).putExtra(ShareActivity.EXTRA_NEWS_ID, item.id)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_ANIMATION)
        val code = item.id.hashCode()
        val n = NotificationCompat.Builder(ctx, CH_NEWS)
            .setSmallIcon(R.drawable.ic_stat_deni).setContentTitle(title).setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setPriority(NotificationCompat.PRIORITY_HIGH).setAutoCancel(true)
            .setContentIntent(PendingIntent.getActivity(ctx, code, open, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE))
            .addAction(0, "שלח לערוץ", PendingIntent.getActivity(ctx, code + 1, share, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE))
            .build()
        post(code, n)
    }

    /** Daily All-Star vote reminder: tap = open the vote page; buttons: copy / send to the channel. */
    fun allStar(text: String, triple: Boolean) {
        val title = if (triple) "🔥 היום הכפול 3 – מצביעים לדני לאולסטאר" else "⭐ מצביעים לדני לאולסטאר"
        val url = text.lines().lastOrNull { it.startsWith("http") }
        val view = Intent(Intent.ACTION_VIEW, android.net.Uri.parse(url ?: "https://vote.nba.com/"))
        fun act(extra: String, rc: Int) = PendingIntent.getActivity(ctx, rc, Intent(ctx, ShareActivity::class.java).putExtra(extra, text)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_ANIMATION), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val n = NotificationCompat.Builder(ctx, CH_NEWS)
            .setSmallIcon(R.drawable.ic_stat_deni).setContentTitle(title).setContentText(text.lines().first())
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setPriority(NotificationCompat.PRIORITY_HIGH).setAutoCancel(true)
            .setContentIntent(PendingIntent.getActivity(ctx, 5301, view, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE))
            .addAction(0, "העתק", act(ShareActivity.EXTRA_COPY_TEXT, 5302))
            .addAction(0, "שלח לערוץ", act(ShareActivity.EXTRA_SEND_TEXT, 5303))
            .build()
        post(5300, n)
    }

    /** End of a quarter: the summary so far; buttons: copy / send to the channel. */
    fun quarter(gameId: String, q: Int, text: String) {
        fun act(extra: String, rc: Int) = PendingIntent.getActivity(ctx, rc, Intent(ctx, ShareActivity::class.java).putExtra(extra, text)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_ANIMATION), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val base = gameId.hashCode() + 100 * q
        val n = NotificationCompat.Builder(ctx, CH_EVENTS)
            .setSmallIcon(R.drawable.ic_stat_deni).setContentTitle(MessageFormatter.quarterTitle(q) + " 🏀")
            .setContentText(text.lines().drop(1).take(2).joinToString(" · "))
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setPriority(NotificationCompat.PRIORITY_HIGH).setAutoCancel(true)
            .setContentIntent(act(ShareActivity.EXTRA_SEND_TEXT, base + 4)) // tap = straight to WhatsApp, ready to send
            .addAction(0, "העתק", act(ShareActivity.EXTRA_COPY_TEXT, base + 1))
            .addAction(0, "שלח לערוץ", act(ShareActivity.EXTRA_SEND_TEXT, base + 2))
            .build()
        post(base + 3, n)
    }

    /** Settings -> "send test notification": proves notifications work on this phone. */
    fun test() = post(777, event(null, "זו התראת בדיקה. אם אתה רואה אותה, ההתראות עובדות ✅"))

    private fun shareAction(gameId: String): PendingIntent {
        val i = Intent(ctx, ShareActivity::class.java).putExtra(ShareActivity.EXTRA_GAME_ID, gameId)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_ANIMATION)
        return PendingIntent.getActivity(ctx, gameId.hashCode() + 7, i, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
    }

    private fun event(gameId: String?, text: String, withShare: Boolean = false): Notification =
        NotificationCompat.Builder(ctx, CH_EVENTS)
            .setSmallIcon(R.drawable.ic_stat_deni)
            .setContentTitle("דני אבדיה").setContentText(text)
            .setPriority(NotificationCompat.PRIORITY_HIGH).setAutoCancel(true)
            .setContentIntent(openGame(gameId))
            .apply { if (withShare && gameId != null) addAction(0, "שלח לערוץ", shareAction(gameId)) }
            .build()
}
