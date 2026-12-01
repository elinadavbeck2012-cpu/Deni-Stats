package il.deni.tracker.update

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.IOException
import java.util.concurrent.TimeUnit

sealed class CheckResult {
    object UpToDate : CheckResult()
    class Available(val info: UpdateInfo) : CheckResult()
    class Failed(val message: String) : CheckResult()
}

/**
 * Checks a release feed (GitHub "latest release" by default), downloads the APK and hands it to
 * Android's installer. Updates only install over the app if they are signed with the same key
 * (the project signs every build with the committed keystore).
 */
class Updater(
    private val ctx: Context,
    private val client: OkHttpClient = OkHttpClient.Builder().connectTimeout(15, TimeUnit.SECONDS).readTimeout(60, TimeUnit.SECONDS).build(),
) {
    fun installedVersion(): String = ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName ?: "0"

    private fun request(url: String, token: String, accept: String): Request =
        Request.Builder().url(url).header("User-Agent", "DeniStats/1.0 (personal app)").header("Accept", accept)
            .apply { if (token.isNotBlank()) header("Authorization", "Bearer ${token.trim()}") }.build()

    suspend fun check(s: UpdateSettings): CheckResult = withContext(Dispatchers.IO) {
        try {
            client.newCall(request(s.source, s.token, "application/vnd.github+json, application/json")).execute().use { r ->
                when {
                    r.code == 404 -> CheckResult.Failed("לא נמצא עדכון בכתובת (404). אם הריפו פרטי, צריך להכניס טוקן בהגדרות העדכונים.")
                    !r.isSuccessful -> CheckResult.Failed("השרת החזיר שגיאה ${r.code}")
                    else -> {
                        val info = UpdateParser.parse(r.body?.string() ?: "") ?: return@use CheckResult.Failed("לא נמצא קובץ APK בגרסה האחרונה")
                        if (Versions.isNewer(info.versionName, installedVersion())) CheckResult.Available(info) else CheckResult.UpToDate
                    }
                }
            }
        } catch (e: Exception) {
            CheckResult.Failed("אין חיבור או שהכתובת לא זמינה")
        }
    }

    /** Streams the APK to the cache; [onProgress] gets 0..1 (or -1 when the size is unknown). */
    suspend fun download(info: UpdateInfo, s: UpdateSettings, onProgress: (Float) -> Unit): File = withContext(Dispatchers.IO) {
        val dir = File(ctx.cacheDir, "updates").apply { mkdirs(); listFiles()?.forEach { it.delete() } }
        val out = File(dir, "deni-${info.versionName}.apk")
        val useApi = s.token.isNotBlank() && info.apiAssetUrl != null
        val req = if (useApi) request(info.apiAssetUrl!!, s.token, "application/octet-stream") else request(info.apkUrl, s.token, "application/octet-stream")
        client.newCall(req).execute().use { r ->
            if (!r.isSuccessful) throw IOException("HTTP ${r.code}")
            val body = r.body ?: throw IOException("empty")
            val total = body.contentLength().takeIf { it > 0 } ?: info.apkSizeBytes
            body.byteStream().use { input ->
                out.outputStream().use { o ->
                    val buf = ByteArray(64 * 1024); var done = 0L
                    while (true) {
                        val n = input.read(buf); if (n < 0) break
                        o.write(buf, 0, n); done += n
                        onProgress(if (total > 0) done.toFloat() / total else -1f)
                    }
                }
            }
        }
        out
    }

    fun canInstall(): Boolean = Build.VERSION.SDK_INT < 26 || ctx.packageManager.canRequestPackageInstalls()

    /** The system screen where you allow this app to install updates (once). */
    fun permissionIntent(): Intent =
        Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${ctx.packageName}")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

    fun installIntent(apk: File): Intent =
        Intent(Intent.ACTION_VIEW)
            .setDataAndType(FileProvider.getUriForFile(ctx, "${ctx.packageName}.fileprovider", apk), "application/vnd.android.package-archive")
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
}
