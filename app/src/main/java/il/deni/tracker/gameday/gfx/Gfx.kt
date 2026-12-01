package il.deni.tracker.gameday.gfx

/** A bitmap handle that is only meaningful to the backend that created it. */
class Img(val width: Int, val height: Int, val handle: Any)

enum class Fam { SANS, CONDENSED, SERIF }
enum class TAlign { LEFT, CENTER, RIGHT }

class Grad(val x0: Float, val y0: Float, val x1: Float, val y1: Float, val colors: LongArray, val stops: FloatArray? = null)
class RGrad(val cx: Float, val cy: Float, val r: Float, val colors: LongArray, val stops: FloatArray? = null)

/** Paint: [stroke] = 0 means fill. Colours are ARGB longs. */
data class P(
    val color: Long = 0xFFFFFFFF,
    val stroke: Float = 0f,
    val grad: Grad? = null,
    val rgrad: RGrad? = null,
    /** soft glow radius in px (0 = none) */
    val glow: Float = 0f,
)

data class T(
    val size: Float,
    val color: Long = 0xFFFFFFFF,
    val bold: Boolean = true,
    val italic: Boolean = false,
    val fam: Fam = Fam.SANS,
    val align: TAlign = TAlign.CENTER,
    /** letter spacing in em */
    val spacing: Float = 0f,
    /** drop shadow offset in px (0 = none) */
    val shadow: Float = 0f,
    val outline: Float = 0f,
    val outlineColor: Long = 0xFF000000,
    val grad: Grad? = null,
)

/**
 * The tiny drawing API the game-day templates are written against. There are two backends: Android's
 * Canvas (the app) and Java2D (JVM tests, so every template can be rendered to a PNG and looked at).
 */
interface Gfx {
    val w: Int
    val h: Int
    fun rect(x: Float, y: Float, w: Float, h: Float, p: P)
    fun roundRect(x: Float, y: Float, w: Float, h: Float, r: Float, p: P)
    fun circle(cx: Float, cy: Float, r: Float, p: P)
    fun poly(pts: FloatArray, p: P)
    fun line(x0: Float, y0: Float, x1: Float, y1: Float, p: P)
    /** arc of the circle (cx, cy, r), angles in degrees (0 = 3 o'clock, clockwise) */
    fun arc(cx: Float, cy: Float, r: Float, startDeg: Float, sweepDeg: Float, p: P)
    /** text centred vertically on y (and horizontally per [T.align]) */
    fun text(s: String, x: Float, y: Float, t: T)
    fun measure(s: String, t: T): Float
    /** draws the image fitted inside the box, centred */
    fun image(img: Img, x: Float, y: Float, w: Float, h: Float, alpha: Float = 1f)
    fun save()
    fun restore()
    fun clipPoly(pts: FloatArray)
    fun rotate(deg: Float, px: Float, py: Float)
}
