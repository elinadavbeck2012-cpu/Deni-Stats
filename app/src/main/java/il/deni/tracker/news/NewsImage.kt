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

/** Where ESPN's graphic template puts its logo (fractions of the ORIGINAL image), measured on a real 1638x2048 graphic. */
object CleanGeometry {
    const val LOGO_X0 = 0.84f
    const val LOGO_X1 = 0.995f
    const val LOGO_Y0 = 0.012f
    const val LOGO_Y1 = 0.060f

    /** (top, bottom) pixel rows kept after cropping */
    fun keptRows(height: Int, s: ImageStyle): Pair<Int, Int> {
        val top = (height * s.cropTopPct.coerceIn(0, 45) / 100f).toInt()
        val bottom = height - (height * s.cropBottomPct.coerceIn(0, 60) / 100f).toInt()
        return top to bottom.coerceAtLeast(top + 1)
    }
}


/** Faint diagonal repetition of the banner text over the whole picture. */
internal fun drawWatermark(c: Canvas, w: Int, h: Int, style: ImageStyle) {
    if (!style.watermark) return
    val text = style.bannerText.uppercase()
    val a = (style.watermarkOpacity.coerceIn(2, 40) * 2.55f).toInt()
    val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(a, 255, 255, 255)
        typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        textSize = w * 0.032f; letterSpacing = 0.14f; textAlign = Paint.Align.CENTER
        setShadowLayer(w * 0.0025f, 0f, 0f, Color.argb((a * 0.8f).toInt(), 0, 0, 0))
    }
    val stepX = p.measureText(text) + w * 0.14f
    val stepY = w * 0.14f
    c.save()
    c.rotate(-28f, w / 2f, h / 2f)
    var row = 0
    var y = -h * 0.6f
    while (y < h * 1.6f) {
        var x = -w * 0.6f - if (row % 2 == 0) 0f else stepX / 2
        while (x < w * 1.6f) { c.drawText(text, x, y, p); x += stepX }
        y += stepY; row++
    }
    c.restore()
}

/** The banner strip (+ optional dark gradient behind it) on any canvas; shared by news and game-day images. */
internal fun drawBanner(c: Canvas, w: Int, h: Int, style: ImageStyle) {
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
}

/** Downloads the story photo and stamps the fixed banner template ("DENI AVDIJA|EB") on it. */
class NewsImage(private val ctx: Context, private val client: OkHttpClient = OkHttpClient()) {
    private val tradeImage by lazy { il.deni.tracker.trade.TradeImage(ctx) }
    val trades get() = tradeImage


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

    /** Fake "ESPN graphic" for the settings preview, so the cleanup effect is visible. */
    fun placeholderGraphic(): Bitmap {
        val w = 800; val h = 1000
        val b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val c = Canvas(b)
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        p.shader = LinearGradient(0f, 0f, w.toFloat(), h.toFloat(), 0xFF1B2A41.toInt(), 0xFF0A0A12.toInt(), Shader.TileMode.CLAMP)
        c.drawRect(0f, 0f, w.toFloat(), h.toFloat(), p)
        p.shader = null
        p.color = 0xFF3A4A66.toInt(); c.drawCircle(w / 2f, h * 0.36f, w * 0.27f, p) // a "head"
        p.color = 0xFF3A4A66.toInt(); c.drawRoundRect(RectF(w * 0.12f, h * 0.58f, w * 0.88f, h * 0.9f), 80f, 80f, p)
        val t = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE; typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD); textAlign = Paint.Align.RIGHT; textSize = 38f }
        c.drawText("ESPN", w * 0.97f, h * 0.048f, t)
        val box = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFE01B2F.toInt(); style = Paint.Style.STROKE; strokeWidth = 5f }
        c.drawRoundRect(RectF(w * 0.05f, h * 0.77f, w * 0.95f, h * 0.9f), 24f, 24f, box)
        t.textAlign = Paint.Align.CENTER; t.textSize = 78f
        c.drawText("BREAKING NEWS", w / 2f, h * 0.855f, t)
        t.textSize = 30f; c.drawText("FROM SHAMS CHARANIA", w / 2f, h * 0.935f, t)
        return b
    }

    private fun avgColor(bmp: Bitmap, r: Rect): Int {
        val rr = Rect(r.left.coerceIn(0, bmp.width - 1), r.top.coerceIn(0, bmp.height - 1), r.right.coerceIn(1, bmp.width), r.bottom.coerceIn(1, bmp.height))
        if (rr.width() <= 0 || rr.height() <= 0) return Color.BLACK
        var a = 0L; var rd = 0L; var g = 0L; var b = 0L; var n = 0
        val stepX = maxOf(1, rr.width() / 24); val stepY = maxOf(1, rr.height() / 8)
        var y = rr.top
        while (y < rr.bottom) { var x = rr.left; while (x < rr.right) { val px = bmp.getPixel(x, y); rd += Color.red(px); g += Color.green(px); b += Color.blue(px); n++; x += stepX }; y += stepY }
        return Color.rgb((rd / n).toInt(), (g / n).toInt(), (b / n).toInt())
    }

    /**
     * Removes the ESPN graphic furniture from a photo the user picked: crops the red
     * "BREAKING NEWS" block off the bottom (and optionally the top) and paints over the ESPN logo
     * with the surrounding dark background (soft edges).
     */
    fun clean(src: Bitmap, s: ImageStyle): Bitmap {
        if (!s.cleanEnabled) return src
        val (top, bottom) = CleanGeometry.keptRows(src.height, s)
        val out = Bitmap.createBitmap(src.width, bottom - top, Bitmap.Config.ARGB_8888)
        val c = Canvas(out)
        c.drawBitmap(src, Rect(0, top, src.width, bottom), Rect(0, 0, src.width, bottom - top), null)
        if (s.hideLogo) {
            val l = (src.width * CleanGeometry.LOGO_X0).toInt(); val r = (src.width * CleanGeometry.LOGO_X1).toInt()
            val y0 = (src.height * CleanGeometry.LOGO_Y0).toInt() - top; val y1 = (src.height * CleanGeometry.LOGO_Y1).toInt() - top
            if (y1 > 0 && y0 < out.height) {
                val region = Rect(l, y0.coerceAtLeast(0), r, y1.coerceAtMost(out.height))
                // colour from the band just under the logo and just left of it (both plain background)
                val under = avgColor(out, Rect(l, region.bottom, r, (region.bottom + region.height()).coerceAtMost(out.height)))
                val left = avgColor(out, Rect((l - region.width() / 2).coerceAtLeast(0), region.top, l, region.bottom))
                val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = Color.rgb((Color.red(under) + Color.red(left)) / 2, (Color.green(under) + Color.green(left)) / 2, (Color.blue(under) + Color.blue(left)) / 2)
                    maskFilter = BlurMaskFilter(region.height() * 0.18f, BlurMaskFilter.Blur.NORMAL)
                }
                // inflate by 1.5x the blur radius so the soft edge falls OUTSIDE the logo and its core stays fully opaque
                val grow = region.height() * 0.18f * 1.5f
                c.drawRect(RectF(region).apply { inset(-grow, -grow) }, fill)
            }
        }
        return out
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

        drawWatermark(c, w, h, style)
        drawBanner(c, w, h, style)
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

    fun clearCustomImage(id: String) { customFile(id).delete(); noCleanMarker(id).delete() }

    private fun noCleanMarker(id: String) = File(customFile(id).parentFile, "$id.noclean")
    /** per photo: apply the ESPN-graphic cleanup (default yes) */
    fun cleanCustom(id: String) = !noCleanMarker(id).exists()
    fun setCleanCustom(id: String, on: Boolean) { if (on) noCleanMarker(id).delete() else noCleanMarker(id).createNewFile() }

    /**
     * The picture for a report: a trade we could read gets the two-player graphic (unless you picked a photo
     * yourself); everything else gets the story photo with the banner.
     */
    suspend fun renderFor(item: NewsItem, s: NewsSettings): File {
        if (item.kind == NewsKind.TRADE && item.trade != null && !hasCustomImage(item.id)) {
            tradeImage.render(item, s.tradeImage, s.image)?.let { return it }
        }
        return render(item, s.image)
    }

    fun hasCustomImage(id: String) = customFile(id).let { it.exists() && it.length() > 0 }

    /** Photo + banner as a JPEG in the cache (cached per story, template and chosen photo). */
    suspend fun render(item: NewsItem, style: ImageStyle): File = withContext(Dispatchers.IO) {
        val dir = File(ctx.cacheDir, "news").apply { mkdirs() }
        val custom = customFile(item.id).takeIf { it.exists() && it.length() > 0 }
        val f = File(dir, "${item.id}-${style.hashCode().toUInt().toString(16)}-${custom?.lastModified() ?: 0}-${if (cleanCustom(item.id)) 1 else 0}.jpg")
        if (f.exists() && f.length() > 0) return@withContext f
        val src = custom?.let { BitmapFactory.decodeFile(it.path)?.let { b -> if (cleanCustom(item.id)) clean(b, style) else b } }
            ?: item.imageUrl?.let { download(it) } ?: placeholder()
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
