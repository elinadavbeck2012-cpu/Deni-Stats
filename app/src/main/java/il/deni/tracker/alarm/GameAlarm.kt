package il.deni.tracker.alarm

import android.Manifest
import android.app.*
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.media.Ringtone
import android.media.RingtoneManager
import android.os.Build
import android.os.Bundle
import android.os.VibrationEffect
import android.os.Vibrator
import android.view.WindowManager
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import il.deni.tracker.R
import kotlinx.serialization.Serializable

/** Alarm-clock style alerts; the two are independent. */
@Serializable
data class AlarmSettings(
    val onStart: Boolean = false,
    val onEnd: Boolean = false,
)

enum class AlarmKind(val title: String) {
    START("🏀 המשחק של דני התחיל!"), END("🏁 המשחק של דני נגמר!")
}

/** Rings like an alarm clock: loud, over the lock screen, until you press stop (auto-stops after a minute). */
object GameAlarm {
    const val CH = "game_alarm"
    const val ID = 5151
    const val EXTRA_KIND = "kind"
    const val EXTRA_TEXT = "text"

    fun createChannel(ctx: Context) {
        if (Build.VERSION.SDK_INT < 26) return
        val nm = ctx.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val ch = NotificationChannel(CH, "שעון מעורר – תחילת/סיום משחק", NotificationManager.IMPORTANCE_HIGH).apply {
            setSound(RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM), AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM).setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build())
            enableVibration(true); vibrationPattern = longArrayOf(0, 600, 400, 600, 400, 600)
            lockscreenVisibility = Notification.VISIBILITY_PUBLIC
        }
        nm.createNotificationChannel(ch)
    }

    fun ring(ctx: Context, kind: AlarmKind, text: String) {
        createChannel(ctx)
        val i = Intent(ctx, AlarmRingActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_USER_ACTION)
            .putExtra(EXTRA_KIND, kind.name).putExtra(EXTRA_TEXT, text)
        val pi = PendingIntent.getActivity(ctx, kind.ordinal, i, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val n = NotificationCompat.Builder(ctx, CH)
            .setSmallIcon(R.drawable.ic_stat_deni).setContentTitle(kind.title).setContentText(text)
            .setCategory(NotificationCompat.CATEGORY_ALARM).setPriority(NotificationCompat.PRIORITY_MAX)
            .setFullScreenIntent(pi, true).setContentIntent(pi).setAutoCancel(true).setOngoing(false)
            .setSound(RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM), AudioManagerStream.ALARM)
            .build()
        if (Build.VERSION.SDK_INT >= 33 && ContextCompat.checkSelfPermission(ctx, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            // no notification permission: still try to open the ring screen directly
            runCatching { ctx.startActivity(i) }; return
        }
        runCatching { (ctx.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager).notify(ID + kind.ordinal, n) }
    }

    fun stop(ctx: Context) {
        val nm = ctx.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        AlarmKind.values().forEach { nm.cancel(ID + it.ordinal) }
    }
}

private object AudioManagerStream { const val ALARM = android.media.AudioManager.STREAM_ALARM }

class AlarmRingActivity : Activity() {
    private var ringtone: Ringtone? = null
    private val handler = android.os.Handler(android.os.Looper.getMainLooper())

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        if (Build.VERSION.SDK_INT >= 27) { setShowWhenLocked(true); setTurnScreenOn(true) }
        else @Suppress("DEPRECATION") window.addFlags(WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        val kind = runCatching { AlarmKind.valueOf(intent.getStringExtra(GameAlarm.EXTRA_KIND).orEmpty()) }.getOrDefault(AlarmKind.START)
        val text = intent.getStringExtra(GameAlarm.EXTRA_TEXT).orEmpty()
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; gravity = android.view.Gravity.CENTER
            setBackgroundColor(0xFF0B1B3A.toInt()); setPadding(48, 48, 48, 48); layoutDirection = android.view.View.LAYOUT_DIRECTION_RTL
        }
        root.addView(TextView(this).apply { this.text = kind.title; textSize = 32f; setTextColor(0xFFFFFFFF.toInt()); gravity = android.view.Gravity.CENTER })
        root.addView(TextView(this).apply { this.text = text; textSize = 20f; setTextColor(0xFFCBD5E1.toInt()); gravity = android.view.Gravity.CENTER; setPadding(0, 24, 0, 48) })
        root.addView(Button(this).apply { this.text = "עצור ⏹"; textSize = 22f; setOnClickListener { stopAndClose() } })
        setContentView(root)
        GameAlarm.stop(this) // the notification did its job; the ring screen plays the sound now
        startSound()
        handler.postDelayed({ stopAndClose() }, 60_000)
    }

    private fun startSound() {
        val uri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM) ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE)
        ringtone = RingtoneManager.getRingtone(this, uri)?.apply {
            if (Build.VERSION.SDK_INT >= 28) isLooping = true
            audioAttributes = AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM).setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build()
            play()
        }
        runCatching {
            val v = getSystemService(Context.VIBRATOR_SERVICE) as Vibrator
            if (Build.VERSION.SDK_INT >= 26) v.vibrate(VibrationEffect.createWaveform(longArrayOf(0, 700, 500), 0)) else @Suppress("DEPRECATION") v.vibrate(longArrayOf(0, 700, 500), 0)
        }
    }

    private fun stopAndClose() {
        handler.removeCallbacksAndMessages(null)
        runCatching { ringtone?.stop() }
        runCatching { (getSystemService(Context.VIBRATOR_SERVICE) as Vibrator).cancel() }
        finish()
    }

    override fun onDestroy() { runCatching { ringtone?.stop() }; super.onDestroy() }
}
