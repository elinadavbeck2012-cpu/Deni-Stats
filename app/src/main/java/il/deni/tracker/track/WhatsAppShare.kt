package il.deni.tracker.track

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent

/**
 * Opens WhatsApp with the message pre-filled; the user picks the group and taps send.
 * (Android does not let an app choose a chat inside WhatsApp, so this is one tap + choosing the group.)
 */
object WhatsAppShare {
    private val packages = listOf("com.whatsapp", "com.whatsapp.w4b") // WhatsApp, WhatsApp Business

    fun send(ctx: Context, text: String) {
        val base = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text)
        for (pkg in packages) {
            try {
                ctx.startActivity(Intent(base).setPackage(pkg).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                return
            } catch (_: ActivityNotFoundException) {
                // not installed, try the next one
            }
        }
        // WhatsApp not found: let the user pick any app that can take text
        ctx.startActivity(Intent.createChooser(base, "שלח הודעה").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }

    /** Image + text together: the text becomes the caption of the image. */
    fun sendImage(ctx: Context, imageUri: android.net.Uri, caption: String) {
        val base = Intent(Intent.ACTION_SEND).setType("image/jpeg")
            .putExtra(Intent.EXTRA_STREAM, imageUri).putExtra(Intent.EXTRA_TEXT, caption)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        for (pkg in packages) {
            try {
                ctx.startActivity(Intent(base).setPackage(pkg))
                return
            } catch (_: ActivityNotFoundException) { }
        }
        ctx.startActivity(Intent.createChooser(base, "שלח").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }
}
