package il.deni.tracker.news

import com.google.android.gms.tasks.Task
import com.google.mlkit.common.model.DownloadConditions
import com.google.mlkit.common.model.RemoteModelManager
import com.google.mlkit.nl.translate.TranslateLanguage
import com.google.mlkit.nl.translate.TranslateRemoteModel
import com.google.mlkit.nl.translate.Translation
import com.google.mlkit.nl.translate.TranslatorOptions
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.cancellation.CancellationException
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

interface Translator {
    /** English -> Hebrew; null when translation is not possible right now (model missing, offline...). */
    suspend fun translate(english: String): String?
    suspend fun isModelReady(): Boolean
    /** One-time download (~30 MB) of the offline model. */
    suspend fun downloadModel(): Boolean
    /** Hebrew spelling of an English name (best effort, null = unknown) */
    suspend fun transliterate(name: String): String? = null
}

private suspend fun <T> Task<T>.await(): T = suspendCancellableCoroutine { c ->
    addOnSuccessListener { c.resume(it) }
    addOnFailureListener { c.resumeWithException(it) }
    addOnCanceledListener { c.cancel() }
}

/** Free, on-device Google ML Kit translation. Team names and Deni are protected with [NewsGlossary]. */
class MlKitTranslator : Translator {
    private val client by lazy {
        Translation.getClient(
            TranslatorOptions.Builder()
                .setSourceLanguage(TranslateLanguage.ENGLISH)
                .setTargetLanguage(TranslateLanguage.HEBREW)
                .build()
        )
    }

    override suspend fun isModelReady(): Boolean = try {
        RemoteModelManager.getInstance().isModelDownloaded(TranslateRemoteModel.Builder(TranslateLanguage.HEBREW).build()).await()
    } catch (e: CancellationException) { throw e } catch (e: Exception) { false }

    override suspend fun downloadModel(): Boolean = try {
        client.downloadModelIfNeeded(DownloadConditions.Builder().build()).await()
        true
    } catch (e: CancellationException) { throw e } catch (e: Exception) { false }

    override suspend fun transliterate(name: String): String? = try {
        if (!downloadModel()) null else client.translate(name).await().trim().takeIf { r -> r.any { it in '\u0590'..'\u05FF' } && r.length <= name.length * 2 }
    } catch (e: CancellationException) { throw e } catch (e: Exception) { null }

    override suspend fun translate(english: String): String? = try {
        if (!downloadModel()) null else {
            val p = NewsGlossary.protect(english)
            NewsGlossary.restore(client.translate(p.text).await()).trim().ifBlank { null }
        }
    } catch (e: CancellationException) { throw e } catch (e: Exception) { null }
}
