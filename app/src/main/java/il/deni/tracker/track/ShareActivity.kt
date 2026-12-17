package il.deni.tracker.track

import android.app.NotificationManager
import android.content.Context
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.lifecycle.lifecycleScope
import il.deni.tracker.DeniApp
import il.deni.tracker.data.Repository
import kotlinx.coroutines.launch

/**
 * Invisible trampoline behind the "שלח בוואטסאפ" notification button: builds the message
 * (in the style chosen in settings), opens WhatsApp with it, and closes itself.
 */
class ShareActivity : ComponentActivity() {
    companion object {
        const val EXTRA_GAME_ID = "gameId"
        const val EXTRA_NEWS_ID = "newsId"
        const val EXTRA_GAMEDAY_ID = "gamedayId"
        const val EXTRA_COPY_TEXT = "copyText"
        const val EXTRA_SEND_TEXT = "sendText"
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        intent.getStringExtra(EXTRA_COPY_TEXT)?.let { t ->
            (getSystemService(Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager).setPrimaryClip(android.content.ClipData.newPlainText("deni", t))
            Toast.makeText(this, "הועתק ✅", Toast.LENGTH_SHORT).show(); finish(); return
        }
        intent.getStringExtra(EXTRA_SEND_TEXT)?.let { t -> WhatsAppShare.send(this, t); finish(); return }
        val id = intent.getStringExtra(EXTRA_GAME_ID)
        val newsId = intent.getStringExtra(EXTRA_NEWS_ID)
        lifecycleScope.launch {
            val container = (application as DeniApp).container
            val repo = container.repo
            val gameDayId = intent.getStringExtra(EXTRA_GAMEDAY_ID)
            if (gameDayId != null) {
                // game day: the graphic + the message together
                val game = repo.gameSummary(gameDayId)
                val me = repo.cachedIdentity()
                if (game == null || me == null) Toast.makeText(this@ShareActivity, "המשחק לא נמצא", Toast.LENGTH_SHORT).show()
                else {
                    val code = me.team.code.takeIf { game.involves(it) } ?: game.home.team.code
                    val gd = repo.gameDaySettings()
                    val file = container.gameDayImage.render(game, code, gd, repo.newsSettings().image)
                    WhatsAppShare.sendImage(this@ShareActivity, container.newsImage.uriFor(file), il.deni.tracker.gameday.GameDayMessage.format(game, code, gd))
                    (getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager).cancel(gameDayId.hashCode() + 11)
                }
                finish(); return@launch
            }
            if (newsId != null) {
                // a Shams report: image (with the banner template) + text together
                val item = repo.newsItems().firstOrNull { it.id == newsId }
                if (item == null) Toast.makeText(this@ShareActivity, "הדיווח לא נמצא", Toast.LENGTH_SHORT).show()
                else {
                    val settings = repo.newsSettings()
                    val file = container.newsImage.renderFor(item, settings)
                    WhatsAppShare.sendImage(this@ShareActivity, container.newsImage.uriFor(file), il.deni.tracker.news.NewsMessage.format(item, settings))
                    (getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager).cancel(newsId.hashCode())
                }
                finish(); return@launch
            }
            val text = id?.let { gid -> repo.cachedGame(gid)?.let { repo.messageFor(it) } ?: repo.text(Repository.messageKey(gid)) }
            if (text != null) {
                WhatsAppShare.send(this@ShareActivity, text)
                (getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager).cancel(id.hashCode() + 2)
            } else {
                Toast.makeText(this@ShareActivity, "ההודעה עדיין לא מוכנה", Toast.LENGTH_SHORT).show()
            }
            finish()
        }
    }
}
