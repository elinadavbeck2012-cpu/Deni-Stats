package il.deni.tracker.android

import android.app.Application
import android.content.Intent
import androidx.test.core.app.ApplicationProvider
import il.deni.tracker.track.WhatsAppShare
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class WhatsAppShareTest {
    @Test fun opensWhatsAppWithTheExactMessage() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val msg = "פורטלנד - גולדן סטייט\n116‏-‏94\n*דני במשחק היום🇮🇱🔥:*"
        WhatsAppShare.send(app, msg)
        val i = shadowOf(app).nextStartedActivity
        assertEquals(Intent.ACTION_SEND, i.action)
        assertEquals("text/plain", i.type)
        assertEquals("com.whatsapp", i.`package`)
        assertEquals(msg, i.getStringExtra(Intent.EXTRA_TEXT))
        assertTrue(i.flags and Intent.FLAG_ACTIVITY_NEW_TASK != 0)
    }
}
