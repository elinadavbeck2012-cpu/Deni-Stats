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
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val id = intent.getStringExtra(EXTRA_GAME_ID)
        val newsId = intent.getStringExtra(EXTRA_NEWS_ID)
        lifecycleScope.launch {
            val container = (application as DeniApp).container
            val repo = container.repo
            if (newsId != null) {
                // a Shams report: image (with the banner template) + text together
                val item = repo.newsItems().firstOrNull { it.id == newsId }
                if (item == null) Toast.makeText(this@ShareActivity, "הדיווח לא נמצא", Toast.LENGTH_SHORT).show()
                else {
                    val settings = repo.newsSettings()
                    val file = container.newsImage.render(item, settings.image)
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
