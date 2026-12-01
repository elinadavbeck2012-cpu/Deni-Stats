package il.deni.tracker.news

import android.content.ContentValues
import android.content.Context
import android.graphics.*
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File

/** Where the banner goes. Pure so it can be unit tested without Android. */
object BannerGeometry {
    data class Box(val top: Float, val height: Float)

    fun box(imageHeight: Int, style: ImageStyle): Box {
        val h = imageHeight * style.heightPct.coerceIn(5, 30) / 100f
        return Box(if (style.position == BannerPosition.TOP) 0f else imageHeight - h, h)
    }

    /** Largest text size (<= [maxSize]) whose width fits [maxWidth], given a width-per-size-unit measure. */
    fun fitTextSize(maxSize: Float, maxWidth: Float, widthAtSize: (Float) -> Float): Float {
        var size = maxSize
        while (size > 8f && widthAtSize(size) > maxWidth) size -= 2f
        return size
    }
}

/** Downloads the story photo and stamps the fixed banner template ("DENI AVDIJA|EB") on it. */
class NewsImage(private val ctx: Context, private val client: OkHttpClient = OkHttpClient()) {

    private suspend fun download(url: String): Bitmap? = withContext(Dispatchers.IO) {
        for (candidate in EspnNewsParser.imageCandidates(url)) {
            try {
                client.newCall(Request.Builder().url(candidate).header("User-Agent", "DeniStats/1.0 (personal app)").build()).execute().use { r ->
                    if (r.isSuccessful) r.body?.bytes()?.let { b -> BitmapFactory.decodeByteArray(b, 0, b.size)?.let { return@withContext it } }
                }
            } catch (_: Exception) { /* try the next size */ }
        }
        null
    }

    /** Used when the photo can't be downloaded and for the settings preview. */
    fun placeholder(): Bitmap {
        val b = Bitmap.createBitmap(1280, 720, Bitmap.Config.ARGB_8888)
        val c = Canvas(b)
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        p.shader = LinearGradient(0f, 0f, 1280f, 720f, 0xFF1B2A41.toInt(), 0xFF3C1A2B.toInt(), Shader.TileMode.CLAMP)
        c.drawRect(0f, 0f, 1280f, 720f, p)
        return b
    }

    fun compose(src: Bitmap, style: ImageStyle): Bitmap {
        val scale = if (src.width < 1080) 1080f / src.width else 1f
        val w = (src.width * scale).toInt(); val h = (src.height * scale).toInt()
        val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val c = Canvas(out)
        c.drawBitmap(src, null, Rect(0, 0, w, h), Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG))

        val box = BannerGeometry.box(h, style)
        val top = style.position == BannerPosition.TOP
        if (style.darkGradient) {
            val g = Paint()
            val gTop = if (top) 0f else h - box.height * 3.2f
            val gBottom = if (top) box.height * 3.2f else h.toFloat()
            g.shader = if (top) LinearGradient(0f, gTop, 0f, gBottom, 0xCC000000.toInt(), 0x00000000, Shader.TileMode.CLAMP)
            else LinearGradient(0f, gTop, 0f, gBottom, 0x00000000, 0xCC000000.toInt(), Shader.TileMode.CLAMP)
            c.drawRect(0f, gTop.coerceAtLeast(0f), w.toFloat(), gBottom.coerceAtMost(h.toFloat()), g)
        }
        val bar = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = style.bannerColor.toInt() }
        c.drawRect(0f, box.top, w.toFloat(), box.top + box.height, bar)
        if (style.accentStripe) {
            val stripe = Paint().apply { color = 0xFFFFFFFF.toInt() }
            val t = h * 0.006f
            val y = if (top) box.top + box.height else box.top - t
            c.drawRect(0f, y, w.toFloat(), y + t, stripe)
        }
        val text = style.bannerText.uppercase()
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = style.textColor.toInt(); typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            letterSpacing = 0.06f; textAlign = Paint.Align.CENTER
        }
        paint.textSize = BannerGeometry.fitTextSize(box.height * 0.52f, w * 0.9f) { s -> paint.textSize = s; paint.measureText(text) }
        val fm = paint.fontMetrics
        c.drawText(text, w / 2f, box.top + box.height / 2f - (fm.ascent + fm.descent) / 2f, paint)
        return out
    }

    /** A photo the user picked for this report (e.g. the exact picture from the tweet). */
    fun customFile(id: String) = File(File(ctx.filesDir, "news_custom").apply { mkdirs() }, "$id.jpg")

    fun setCustomImage(id: String, uri: Uri): Boolean = try {
        ctx.contentResolver.openInputStream(uri)?.use { input ->
            val bmp = BitmapFactory.decodeStream(input) ?: return false
            customFile(id).outputStream().use { bmp.compress(Bitmap.CompressFormat.JPEG, 95, it) }
            true
        } ?: false
    } catch (_: Exception) { false }

    fun clearCustomImage(id: String) { customFile(id).delete() }

    /** Photo + banner as a JPEG in the cache (cached per story, template and chosen photo). */
    suspend fun render(item: NewsItem, style: ImageStyle): File = withContext(Dispatchers.IO) {
        val dir = File(ctx.cacheDir, "news").apply { mkdirs() }
        val custom = customFile(item.id).takeIf { it.exists() && it.length() > 0 }
        val f = File(dir, "${item.id}-${style.hashCode().toUInt().toString(16)}-${custom?.lastModified() ?: 0}.jpg")
        if (f.exists() && f.length() > 0) return@withContext f
        val src = custom?.let { BitmapFactory.decodeFile(it.path) } ?: item.imageUrl?.let { download(it) } ?: placeholder()
        val out = compose(src, style)
        f.outputStream().use { out.compress(Bitmap.CompressFormat.JPEG, 92, it) }
        f
    }

    fun uriFor(file: File): Uri = FileProvider.getUriForFile(ctx, "${ctx.packageName}.fileprovider", file)

    /** Pictures/DeniStats in the gallery (Android 10+, no permission needed). */
    fun saveToGallery(file: File): Boolean {
        if (Build.VERSION.SDK_INT < 29) return false
        val values = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, "deni_${file.nameWithoutExtension}.jpg")
            put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
            put(MediaStore.Images.Media.RELATIVE_PATH, "Pictures/DeniStats")
            put(MediaStore.Images.Media.IS_PENDING, 1)
        }
        val resolver = ctx.contentResolver
        val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values) ?: return false
        resolver.openOutputStream(uri)?.use { o -> file.inputStream().use { it.copyTo(o) } } ?: return false
        values.clear(); values.put(MediaStore.Images.Media.IS_PENDING, 0)
        resolver.update(uri, values, null, null)
        return true
    }
}
