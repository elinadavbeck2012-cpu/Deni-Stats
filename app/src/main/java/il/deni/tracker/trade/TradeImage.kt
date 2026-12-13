package il.deni.tracker.trade

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.net.Uri
import il.deni.tracker.domain.TeamNames
import il.deni.tracker.gameday.*
import il.deni.tracker.gameday.gfx.AndroidGfx
import il.deni.tracker.gameday.gfx.Img
import il.deni.tracker.news.ImageStyle
import il.deni.tracker.news.NewsGlossary
import il.deni.tracker.news.NewsItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File

/** Draws the trade graphic: the two key players (ESPN headshots), a white strip between them, team logos. */
class TradeImage(private val ctx: Context, private val client: OkHttpClient = OkHttpClient()) {

    private suspend fun download(url: String): Bitmap? = withContext(Dispatchers.IO) {
        try {
            client.newCall(Request.Builder().url(url).header("User-Agent", "DeniStats/1.0 (personal app)").build()).execute().use { r ->
                if (r.isSuccessful) r.body?.bytes()?.let { BitmapFactory.decodeByteArray(it, 0, it.size) } else null
            }
        } catch (_: Exception) { null }
    }

    private suspend fun cached(file: File, urls: List<String>): Bitmap? {
        if (file.exists() && file.length() > 0) BitmapFactory.decodeFile(file.path)?.let { return it }
        for (u in urls) download(u)?.let { b -> file.outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }; return b }
        return null
    }

    private fun dir(name: String) = File(ctx.cacheDir, name).apply { mkdirs() }
    private fun custom(itemId: String, right: Boolean) = File(File(ctx.filesDir, "trade_custom").apply { mkdirs() }, "$itemId-${if (right) "R" else "L"}.png")

    fun hasCustom(itemId: String, right: Boolean) = custom(itemId, right).exists()
    fun clearCustom(itemId: String, right: Boolean) { custom(itemId, right).delete() }
    /** a photo of the player you pick from the gallery (replaces the ESPN headshot for that side) */
    fun setCustom(itemId: String, right: Boolean, uri: Uri): Boolean = try {
        ctx.contentResolver.openInputStream(uri)?.use { input ->
            val bmp = BitmapFactory.decodeStream(input) ?: return false
            custom(itemId, right).outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
            true
        } ?: false
    } catch (_: Exception) { false }

    private fun img(b: Bitmap?) = b?.let { Img(it.width, it.height, it) }

    /** The player (of the trade) whose ESPN id we know: first by name match, else in the tagged order. */
    private fun athleteFor(item: NewsItem, name: String?): AthleteRef? {
        fun key(s: String) = java.text.Normalizer.normalize(s, java.text.Normalizer.Form.NFD).replace(Regex("\\p{M}+"), "").lowercase().replace(Regex("[^a-z]"), "")
        return name?.let { n -> item.athletes.firstOrNull { key(it.name) == key(n) } }
    }

    /** the key player of each team: the one sent away (right) and the main player coming back (left) */
    fun keyPlayers(t: TradeInfo): Pair<String?, String?> =
        t.players.firstOrNull() to t.assets.firstOrNull { it.kind == AssetKind.PLAYER }?.name

    private suspend fun side(item: NewsItem, code: String, player: String?, right: Boolean, dark: Boolean): TradeSide {
        val (p, s) = TeamColors.of(code)
        val headshot = when {
            hasCustom(item.id, right) -> BitmapFactory.decodeFile(custom(item.id, right).path)
            else -> athleteFor(item, player)?.let { a -> cached(File(dir("headshots"), "${a.id}.png"), listOf("https://a.espncdn.com/i/headshots/nba/players/full/${a.id}.png")) }
        }
        val logoUrls = TeamLogos.candidates(code).let { if (dark) it else it.reversed() }
        val logo = cached(File(dir("logos"), "$code-${if (dark) "dark" else "color"}.png"), logoUrls)
        val nick = NewsGlossary.english[code]?.second?.removePrefix("Trail ")?.uppercase() ?: code
        return TradeSide(code, nick, player, p, s, img(headshot), img(logo))
    }

    suspend fun data(item: NewsItem, style: TradeStyle): TradeData? {
        val t = item.trade ?: return null
        val dark = Col.lum(style.background) < 0.5
        val (right, left) = keyPlayers(t)
        // each player is shown with the team he is going TO (Porter Jr. leaves the Nets -> Pelicans logo under him)
        return TradeData(side(item, t.toCode, right, true, dark), side(item, t.fromCode, left, false, dark))
    }

    fun compose(d: TradeData, style: TradeStyle, banner: ImageStyle): Bitmap {
        val bmp = Bitmap.createBitmap(style.canvas.w, style.canvas.h, Bitmap.Config.ARGB_8888)
        TradeTemplates.render(AndroidGfx(Canvas(bmp), bmp.width, bmp.height), d, style, banner)
        return bmp
    }

    /** For the settings preview: no network, silhouettes instead of photos. */
    fun preview(style: TradeStyle, banner: ImageStyle): Bitmap {
        val (pp, ps) = TeamColors.of("PHX"); val (np, ns) = TeamColors.of("NOP")
        val d = TradeData(TradeSide("NOP", "PELICANS", "Jalen Green", np, ns, null, null), TradeSide("PHX", "SUNS", "Dejounte Murray", pp, ps, null, null))
        return compose(d, style, banner)
    }

    /** JPEG for sharing / saving (cached per trade, style and chosen photos). */
    suspend fun render(item: NewsItem, style: TradeStyle, banner: ImageStyle): File? = withContext(Dispatchers.IO) {
        val d = data(item, style) ?: return@withContext null
        val key = "trade-${item.id}-${style.hashCode().toUInt().toString(16)}-${banner.hashCode().toUInt().toString(16)}-${listOf(true, false).joinToString("") { (if (hasCustom(item.id, it)) custom(item.id, it).lastModified().toString() else "0") }}"
        val f = File(File(ctx.cacheDir, "news").apply { mkdirs() }, "$key.jpg")
        if (f.exists() && f.length() > 0) return@withContext f
        f.outputStream().use { compose(d, style, banner).compress(Bitmap.CompressFormat.JPEG, 94, it) }
        f
    }
}
