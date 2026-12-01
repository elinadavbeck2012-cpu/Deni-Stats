package il.deni.tracker.gameday

import android.content.Context
import android.graphics.*
import android.net.Uri
import il.deni.tracker.data.parse
import il.deni.tracker.domain.GameSummary
import il.deni.tracker.domain.Time
import il.deni.tracker.news.ImageStyle
import il.deni.tracker.news.drawBanner
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * The "GAME DAY" graphic: Deni's photo from the latest game in the background, an outlined panel
 * with both team logos and "VS" between them, the tip-off time in Israel time, and the same
 * banner strip as the news images ("DENI AVDIJA|EB").
 */
class GameDayImage(private val ctx: Context, private val client: OkHttpClient = OkHttpClient()) {

    data class Info(val myCode: String, val oppCode: String, val timeText: String, val dateText: String)

    fun infoFor(game: GameSummary, myCode: String): Info {
        val mine = game.side(myCode) ?: game.home
        val opp = game.opponentOf(mine.team.code) ?: game.away
        val date = Time.israel(game.startUtcMs).format(DateTimeFormatter.ofPattern("EEE · MMM d", Locale.ENGLISH)).uppercase()
        return Info(mine.team.code, opp.team.code, Time.hour(game.startUtcMs), "$date · ISRAEL TIME")
    }

    // ---- downloading -----------------------------------------------------------------------------

    private suspend fun bytes(url: String): ByteArray? = withContext(Dispatchers.IO) {
        try {
            client.newCall(Request.Builder().url(url).header("User-Agent", "DeniStats/1.0 (personal app)").build()).execute().use { r ->
                if (r.isSuccessful) r.body?.bytes() else null
            }
        } catch (_: Exception) { null }
    }

    private suspend fun firstBitmap(urls: List<String>): Bitmap? {
        for (u in urls) bytes(u)?.let { b -> BitmapFactory.decodeByteArray(b, 0, b.size)?.let { return it } }
        return null
    }

    private suspend fun logo(code: String): Bitmap? {
        val f = File(File(ctx.cacheDir, "logos").apply { mkdirs() }, "$code.png")
        if (f.exists() && f.length() > 0) BitmapFactory.decodeFile(f.path)?.let { return it }
        val bmp = firstBitmap(TeamLogos.candidates(code)) ?: return null
        f.outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
        return bmp
    }

    class Photo(val bitmap: Bitmap, val isHeadshot: Boolean)

    /** Newest ESPN photo of Deni (cached 6 h), else his ESPN headshot. */
    private suspend fun deniPhoto(teamEspnId: String, deniEspnId: String): Photo? {
        val dir = File(ctx.cacheDir, "deni").apply { mkdirs() }
        val cached = File(dir, "photo.jpg")
        if (cached.exists() && System.currentTimeMillis() - cached.lastModified() < 6 * 3600_000L) {
            BitmapFactory.decodeFile(cached.path)?.let { return Photo(it, false) }
        }
        val pick = try {
            val body = bytes("https://site.api.espn.com/apis/site/v2/sports/basketball/nba/news?team=$teamEspnId&limit=50")?.toString(Charsets.UTF_8)
            body?.let { DeniPhoto.pick(parse(it), deniEspnId) }
        } catch (_: Exception) { null }
        pick?.photoUrls?.let { urls ->
            firstBitmap(urls)?.let { b -> cached.outputStream().use { b.compress(Bitmap.CompressFormat.JPEG, 92, it) }; return Photo(b, false) }
        }
        return firstBitmap(listOf(DeniPhoto.headshot(deniEspnId)))?.let { Photo(it, true) }
    }

    // ---- custom background per game (picked from the gallery) -------------------------------------

    private fun customFile(id: String) = File(File(ctx.filesDir, "gameday_custom").apply { mkdirs() }, "$id.jpg")
    fun hasBackground(id: String) = customFile(id).exists()
    fun clearBackground(id: String) { customFile(id).delete() }
    fun setBackground(id: String, uri: Uri): Boolean = try {
        ctx.contentResolver.openInputStream(uri)?.use { input ->
            val bmp = BitmapFactory.decodeStream(input) ?: return false
            customFile(id).outputStream().use { bmp.compress(Bitmap.CompressFormat.JPEG, 95, it) }
            true
        } ?: false
    } catch (_: Exception) { false }

    // ---- drawing -----------------------------------------------------------------------------------

    private fun text(size: Float, color: Int = Color.WHITE, align: Paint.Align = Paint.Align.CENTER, spacing: Float = 0f) =
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.color = color; textSize = size; textAlign = align; letterSpacing = spacing
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }

    private fun drawLogo(c: Canvas, bmp: Bitmap?, code: String, cx: Float, cy: Float, size: Float) {
        if (bmp != null) {
            val scale = minOf(size / bmp.width, size / bmp.height)
            val w = bmp.width * scale; val h = bmp.height * scale
            c.drawBitmap(bmp, null, RectF(cx - w / 2, cy - h / 2, cx + w / 2, cy + h / 2), Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG))
        } else {
            // logo not available: a circle with the team code
            val ring = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE; style = Paint.Style.STROKE; strokeWidth = 8f }
            c.drawCircle(cx, cy, size * 0.42f, ring)
            val t = text(size * 0.3f)
            c.drawText(code, cx, cy - (t.fontMetrics.ascent + t.fontMetrics.descent) / 2f, t)
        }
    }

    fun compose(photo: Photo?, logoMine: Bitmap?, logoOpp: Bitmap?, info: Info, gd: GameDaySettings, style: ImageStyle): Bitmap {
        val w = GameDayLayout.W; val h = GameDayLayout.H
        val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val c = Canvas(out)
        val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { shader = LinearGradient(0f, 0f, w.toFloat(), h.toFloat(), 0xFF1B2A41.toInt(), 0xFF0A0A12.toInt(), Shader.TileMode.CLAMP) }
        c.drawRect(0f, 0f, w.toFloat(), h.toFloat(), bgPaint)
        val pf = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
        if (photo != null && !photo.isHeadshot) {
            // fill the whole canvas (cover), biased upwards so faces are not cut
            val s = maxOf(w.toFloat() / photo.bitmap.width, h.toFloat() / photo.bitmap.height)
            val dw = photo.bitmap.width * s; val dh = photo.bitmap.height * s
            val left = (w - dw) / 2f; val top = (h - dh) * 0.25f
            c.drawBitmap(photo.bitmap, null, RectF(left, top, left + dw, top + dh), pf)
        } else if (photo != null) {
            val s = w * 1.05f / photo.bitmap.width
            val dw = photo.bitmap.width * s; val dh = photo.bitmap.height * s
            c.drawBitmap(photo.bitmap, null, RectF((w - dw) / 2f, h * 0.52f - dh, (w + dw) / 2f, h * 0.52f), pf)
        }
        val shade = Paint().apply { shader = LinearGradient(0f, 0f, 0f, h * 0.22f, 0x99000000.toInt(), 0x00000000, Shader.TileMode.CLAMP) }
        c.drawRect(0f, 0f, w.toFloat(), h * 0.22f, shade)
        shade.shader = LinearGradient(0f, h * 0.36f, 0f, h.toFloat(), 0x00000000, 0xEE000000.toInt(), Shader.TileMode.CLAMP)
        c.drawRect(0f, h * 0.36f, w.toFloat(), h.toFloat(), shade)

        // panel
        val left = w * GameDayLayout.SIDE; val right = w * (1 - GameDayLayout.SIDE)
        val top = h * GameDayLayout.PANEL_TOP; val bottom = h * GameDayLayout.panelBottom(style.heightPct)
        val panel = RectF(left, top, right, bottom)
        c.drawRoundRect(panel, 40f, 40f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0x66000000 })
        c.drawRoundRect(panel, 40f, 40f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = style.bannerColor.toInt(); this.style = Paint.Style.STROKE; strokeWidth = 8f })

        // label tab on the panel's top edge
        val label = gd.imageLabel.uppercase()
        val lp = text(h * 0.026f, style.textColor.toInt(), Paint.Align.CENTER, 0.08f)
        val lw = lp.measureText(label) + 70f; val lh = h * 0.05f
        val tab = RectF(left + 40f, top - lh / 2f, left + 40f + lw, top + lh / 2f)
        c.drawRoundRect(tab, 14f, 14f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = style.bannerColor.toInt() })
        c.drawText(label, tab.centerX(), tab.centerY() - (lp.fontMetrics.ascent + lp.fontMetrics.descent) / 2f, lp)

        // logos (his team on the right, like the rest of the app) and VS
        val ph = bottom - top
        val logoSize = w * 0.25f
        val logoY = top + ph * 0.36f
        drawLogo(c, logoMine, info.myCode, w * 0.74f, logoY, logoSize)
        drawLogo(c, logoOpp, info.oppCode, w * 0.26f, logoY, logoSize)
        val vs = text(h * 0.07f, Color.WHITE, spacing = 0.05f)
        c.drawText("VS", w / 2f, logoY - (vs.fontMetrics.ascent + vs.fontMetrics.descent) / 2f, vs)

        // time + date
        val tp = text(h * 0.1f, Color.WHITE, spacing = 0.03f)
        c.drawText(info.timeText, w / 2f, top + ph * 0.74f, tp)
        val dp = text(h * 0.022f, 0xCCFFFFFF.toInt(), spacing = 0.06f)
        c.drawText(info.dateText, w / 2f, top + ph * 0.89f, dp)

        drawBanner(c, w, h, style.copy(darkGradient = false))
        return out
    }

    /** For the settings preview: no network, placeholder logos and background. */
    fun preview(gd: GameDaySettings, style: ImageStyle) =
        compose(null, null, null, Info("POR", "GSW", "05:00", "WED · DEC 3 · ISRAEL TIME"), gd, style)

    /** Downloads what is needed, draws the image and caches the JPEG (used for sharing / saving). */
    suspend fun render(game: GameSummary, myCode: String, teamEspnId: String, deniEspnId: String, gd: GameDaySettings, style: ImageStyle): File =
        withContext(Dispatchers.IO) {
            val custom = customFile(game.id).takeIf { it.exists() && it.length() > 0 }
            val key = "${game.id}-${gd.hashCode().toUInt().toString(16)}-${style.hashCode().toUInt().toString(16)}-${custom?.lastModified() ?: 0}-${game.startUtcMs}"
            val f = File(File(ctx.cacheDir, "news").apply { mkdirs() }, "gameday-$key.jpg")
            if (f.exists() && f.length() > 0) return@withContext f
            val info = infoFor(game, myCode)
            val photo = when {
                custom != null -> BitmapFactory.decodeFile(custom.path)?.let { Photo(it, false) }
                gd.useDeniPhoto -> deniPhoto(teamEspnId, deniEspnId)
                else -> null
            }
            val bmp = compose(photo, logo(info.myCode), logo(info.oppCode), info, gd, style)
            f.outputStream().use { bmp.compress(Bitmap.CompressFormat.JPEG, 92, it) }
            f
        }
}
