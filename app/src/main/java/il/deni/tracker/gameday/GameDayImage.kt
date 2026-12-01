package il.deni.tracker.gameday

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import il.deni.tracker.domain.*
import il.deni.tracker.gameday.gfx.AndroidGfx
import il.deni.tracker.gameday.gfx.Img
import il.deni.tracker.news.ImageStyle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * The "GAME DAY" graphic. The drawing itself lives in [GameDayTemplates] (8 templates, fully editable);
 * this class fetches the team logos from ESPN, builds the data and saves JPEGs for sharing.
 */
class GameDayImage(private val ctx: Context, private val client: OkHttpClient = OkHttpClient()) {

    // ---- data ---------------------------------------------------------------------------------------------

    private fun stageText(g: GameSummary): String? = when (g.stage) {
        Stage.REGULAR, Stage.PRESEASON -> null
        Stage.CUP -> g.stageNote?.replace("NBA Cup - ", "NBA CUP · ", true)?.uppercase() ?: "NBA CUP"
        Stage.PLAY_IN -> "PLAY-IN"
        Stage.PLAYOFFS -> g.stageNote?.uppercase() ?: "PLAYOFFS"
    }

    private fun team(g: GameSummary, code: String, logo: Bitmap?): TeamInfo {
        val side = if (g.home.team.code == code) g.home else g.away
        return TeamColors.team(code, TeamNames.he(code, side.team.name), side.record, logo?.let { Img(it.width, it.height, it) })
    }

    fun dataFor(g: GameSummary, myCode: String, logoMine: Bitmap?, logoOpp: Bitmap?): GameDayData {
        val mine = g.side(myCode) ?: g.home
        val opp = g.opponentOf(mine.team.code) ?: g.away
        val date = Time.israel(g.startUtcMs).format(DateTimeFormatter.ofPattern("EEE · MMM d", Locale.ENGLISH)).uppercase()
        return GameDayData(
            mine = team(g, mine.team.code, logoMine), opp = team(g, opp.team.code, logoOpp),
            timeText = Time.hour(g.startUtcMs), dateText = date, venue = g.venue, stageText = stageText(g),
            home = g.home.team.code == mine.team.code,
        )
    }

    fun compose(data: GameDayData, style: GameDayStyle, banner: ImageStyle): Bitmap {
        val bmp = Bitmap.createBitmap(style.canvas.w, style.canvas.h, Bitmap.Config.ARGB_8888)
        GameDayTemplates.render(AndroidGfx(Canvas(bmp), bmp.width, bmp.height), data, style, banner)
        return bmp
    }

    // ---- logos -------------------------------------------------------------------------------------------

    /** dark-background logo variants for dark templates, the normal colour logos for light ones */
    private fun darkVariant(style: GameDayStyle) = Col.lum(style.background) < 0.5

    private fun logoFile(code: String, dark: Boolean) =
        File(File(ctx.cacheDir, "logos").apply { mkdirs() }, "$code-${if (dark) "dark" else "color"}.png")

    private fun cachedLogo(code: String, dark: Boolean): Bitmap? =
        logoFile(code, dark).takeIf { it.exists() && it.length() > 0 }?.let { BitmapFactory.decodeFile(it.path) }

    private suspend fun download(url: String): Bitmap? = withContext(Dispatchers.IO) {
        try {
            client.newCall(Request.Builder().url(url).header("User-Agent", "DeniStats/1.0 (personal app)").build()).execute().use { r ->
                if (r.isSuccessful) r.body?.bytes()?.let { BitmapFactory.decodeByteArray(it, 0, it.size) } else null
            }
        } catch (_: Exception) { null }
    }

    private suspend fun logo(code: String, dark: Boolean): Bitmap? {
        cachedLogo(code, dark)?.let { return it }
        val urls = TeamLogos.candidates(code).let { if (dark) it else it.reversed() } // [dark, color] -> color first for light templates
        for (u in urls) download(u)?.let { b -> logoFile(code, dark).outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }; return b }
        return null
    }

    // ---- public ------------------------------------------------------------------------------------------

    /** For the settings preview: no network; real logos only if they are already cached. */
    fun preview(gd: GameDaySettings, banner: ImageStyle, game: GameSummary?, myCode: String?): Bitmap {
        val g = game ?: GameSummary("sample", Time.parseIso("2026-12-03T03:00Z"), GameStatus.SCHEDULED, venue = "Moda Center",
            home = Side(TeamRef("POR"), record = "14-6"), away = Side(TeamRef("GSW"), record = "10-9"))
        val mine = myCode?.takeIf { g.involves(it) } ?: g.home.team.code
        val opp = g.opponentOf(mine)?.team?.code ?: g.away.team.code
        val dark = darkVariant(gd.style)
        return compose(dataFor(g, mine, cachedLogo(mine, dark), cachedLogo(opp, dark)), gd.style, banner)
    }

    /** Downloads the logos (cached), draws the graphic and stores a JPEG for sharing / saving. */
    suspend fun render(game: GameSummary, myCode: String, gd: GameDaySettings, banner: ImageStyle): File = withContext(Dispatchers.IO) {
        val key = "${game.id}-${game.startUtcMs}-${gd.style.hashCode().toUInt().toString(16)}-${banner.hashCode().toUInt().toString(16)}"
        val f = File(File(ctx.cacheDir, "news").apply { mkdirs() }, "gameday-$key.jpg")
        if (f.exists() && f.length() > 0) return@withContext f
        val mine = game.side(myCode) ?: game.home
        val opp = game.opponentOf(mine.team.code) ?: game.away
        val dark = darkVariant(gd.style)
        val bmp = compose(dataFor(game, myCode, logo(mine.team.code, dark), logo(opp.team.code, dark)), gd.style, banner)
        f.outputStream().use { bmp.compress(Bitmap.CompressFormat.JPEG, 94, it) }
        f
    }
}
