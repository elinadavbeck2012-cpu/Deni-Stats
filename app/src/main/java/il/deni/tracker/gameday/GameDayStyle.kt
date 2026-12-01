package il.deni.tracker.gameday

import il.deni.tracker.gameday.gfx.Fam
import il.deni.tracker.gameday.gfx.Img
import il.deni.tracker.news.NewsGlossary
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

enum class CanvasSize(val w: Int, val h: Int, val label: String) {
    PORTRAIT(1080, 1350, "פורטרט 4:5"), SQUARE(1080, 1080, "ריבוע 1:1"), STORY(1080, 1920, "סטורי 9:16")
}

enum class NameLang(val label: String) { NONE("ללא"), EN("אנגלית"), HE("עברית") }

enum class FontChoice(val label: String, val fam: Fam) {
    SANS("רגיל", Fam.SANS), CONDENSED("צר", Fam.CONDENSED), SERIF("סריף", Fam.SERIF)
}

/** Everything you can edit about the game-day graphic. Colours are ARGB longs. */
@Serializable
data class GameDayStyle(
    val templateId: String = "classic",
    val canvas: CanvasSize = CanvasSize.PORTRAIT,
    /** take the two teams' own colours instead of the palette below */
    val useTeamColors: Boolean = false,
    val accent: Long = 0xFFD7263D,
    val accent2: Long = 0xFFFFC857,
    val background: Long = 0xFF0B1220,
    val text: Long = 0xFFFFFFFF,
    val label: String = "GAME DAY",
    val vsText: String = "VS",
    val showDate: Boolean = true,
    val showVenue: Boolean = true,
    val showRecords: Boolean = true,
    val showStage: Boolean = true,
    val nameLang: NameLang = NameLang.EN,
    val font: FontChoice = FontChoice.SANS,
    /** the DENI AVDIJA|EB strip (colours/size come from the image template in settings) */
    val showBanner: Boolean = true,
)

class TeamInfo(
    val code: String,
    val nameEn: String,
    val cityEn: String,
    val nameHe: String,
    val record: String?,
    val primary: Long,
    val secondary: Long,
    val logo: Img?,
)

class GameDayData(
    val mine: TeamInfo,
    val opp: TeamInfo,
    val timeText: String,
    /** e.g. "WED · DEC 3" */
    val dateText: String,
    val venue: String?,
    val stageText: String?,
    val home: Boolean,
)

object TeamColors {
    private val map: Map<String, Pair<Long, Long>> by lazy {
        val text = TeamColors::class.java.classLoader!!.getResourceAsStream("team_colors.json")!!.bufferedReader(Charsets.UTF_8).use { it.readText() }
        val obj: JsonObject = Json.parseToJsonElement(text).jsonObject
        obj.filterKeys { !it.startsWith("_") }.mapValues { (_, v) ->
            val a = v.jsonArray
            (0xFF000000 or a[0].jsonPrimitive.content.toLong(16)) to (0xFF000000 or a[1].jsonPrimitive.content.toLong(16))
        }
    }

    fun of(code: String): Pair<Long, Long> = map[code] ?: (0xFF3A4A66 to 0xFFFFFFFF)

    fun team(code: String, nameHe: String, record: String?, logo: Img?): TeamInfo {
        val (city, nick) = NewsGlossary.english[code] ?: (code to code)
        val (p, s) = of(code)
        return TeamInfo(code, nick.uppercase(), city.uppercase(), nameHe, record, p, s, logo)
    }
}

// ---- colour helpers (ARGB longs) ------------------------------------------------------------------------

object Col {
    fun a(c: Long) = ((c shr 24) and 0xFF).toInt()
    fun r(c: Long) = ((c shr 16) and 0xFF).toInt()
    fun g(c: Long) = ((c shr 8) and 0xFF).toInt()
    fun b(c: Long) = (c and 0xFF).toInt()
    fun argb(a: Int, r: Int, g: Int, b: Int): Long =
        (a.coerceIn(0, 255).toLong() shl 24) or (r.coerceIn(0, 255).toLong() shl 16) or (g.coerceIn(0, 255).toLong() shl 8) or b.coerceIn(0, 255).toLong()

    fun alpha(c: Long, f: Float) = argb((255 * f).toInt(), r(c), g(c), b(c))
    fun mix(x: Long, y: Long, t: Float) = argb(255, (r(x) + (r(y) - r(x)) * t).toInt(), (g(x) + (g(y) - g(x)) * t).toInt(), (b(x) + (b(y) - b(x)) * t).toInt())
    fun lighten(c: Long, t: Float) = mix(c, 0xFFFFFFFF, t)
    fun darken(c: Long, t: Float) = mix(c, 0xFF000000, t)
    fun lum(c: Long) = (0.2126 * r(c) + 0.7152 * g(c) + 0.0722 * b(c)) / 255.0

    /** make [c] readable on a background of luminance [bgLum] */
    fun visibleOn(c: Long, bg: Long): Long {
        var x = c
        var n = 0
        while (Math.abs(lum(x) - lum(bg)) < 0.28 && n++ < 6) x = if (lum(bg) < 0.5) lighten(x, 0.25f) else darken(x, 0.25f)
        return x
    }
}

class Palette(
    val bg: Long,
    val bgDeep: Long,
    val accent: Long,
    val accent2: Long,
    val text: Long,
    val dim: Long,
    val onAccent: Long,
    val mine: Long,
    val opp: Long,
    val dark: Boolean,
)

object Palettes {
    fun of(s: GameDayStyle, d: GameDayData): Palette {
        val bg = s.background
        val dark = Col.lum(bg) < 0.5
        val mine = if (s.useTeamColors) d.mine.primary else s.accent
        val opp = if (s.useTeamColors) d.opp.primary else s.accent2
        val accent = if (s.useTeamColors) Col.visibleOn(d.mine.primary, bg).let { if (Col.lum(d.mine.primary) < 0.12) d.mine.secondary else d.mine.primary } else s.accent
        val accent2 = if (s.useTeamColors) d.mine.secondary else s.accent2
        return Palette(
            bg = bg, bgDeep = if (dark) Col.darken(bg, 0.6f) else Col.mix(bg, 0xFFB8C2D0, 0.55f),
            accent = Col.visibleOn(accent, bg), accent2 = accent2, text = s.text,
            dim = Col.alpha(s.text, 0.72f), onAccent = if (Col.lum(accent) > 0.6) 0xFF0B1220 else 0xFFFFFFFF,
            mine = mine, opp = opp, dark = dark,
        )
    }
}
