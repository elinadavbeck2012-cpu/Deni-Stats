package il.deni.tracker.gameday

import il.deni.tracker.gameday.gfx.*
import il.deni.tracker.news.BannerPosition
import il.deni.tracker.news.ImageStyle
import kotlinx.serialization.Serializable
import kotlin.math.tan

/** Everything you can edit about the trade graphic. Colours are ARGB longs. */
@Serializable
data class TradeStyle(
    val templateId: String = "diag",
    val canvas: CanvasSize = CanvasSize.PORTRAIT,
    /** the white strip between the two players */
    val stripColor: Long = 0xFFFFFFFF,
    /** % of the width */
    val stripWidth: Int = 3,
    /** tilt in degrees: 0 = straight vertical */
    val angle: Int = 10,
    val useTeamColors: Boolean = true,
    val background: Long = 0xFF0B1220,
    val accent: Long = 0xFFD7263D,
    val text: Long = 0xFFFFFFFF,
    val label: String = "TRADE ALERT",
    val showNames: Boolean = true,
    val showLogos: Boolean = true,
    val showArrows: Boolean = true,
    val font: FontChoice = FontChoice.CONDENSED,
)

class TradeSide(
    val code: String,
    val teamEn: String,
    val playerEn: String?,
    val primary: Long,
    val secondary: Long,
    val headshot: Img?,
    val logo: Img?,
)

/** [right] = the team that sends the player (first in the Hebrew sentence, so on the right), [left] = the other team. */
class TradeData(val right: TradeSide, val left: TradeSide)

class TradePreset(val id: String, val name: String, val style: TradeStyle)

object TradeTemplates {
    val presets: List<TradePreset> = listOf(
        TradePreset("diag", "פס אלכסוני", TradeStyle()),
        TradePreset("straight", "פס ישר", TradeStyle(templateId = "straight", angle = 0, stripWidth = 2, useTeamColors = false, background = 0xFF0B1220)),
        TradePreset("bold", "פס עבה", TradeStyle(templateId = "bold", angle = 14, stripWidth = 6)),
        TradePreset("light", "בהיר", TradeStyle(templateId = "light", angle = 8, stripWidth = 2, useTeamColors = false, background = 0xFFF3F5F9, text = 0xFF0B1220, stripColor = 0xFFFFFFFF)),
    )

    fun byId(id: String) = presets.firstOrNull { it.id == id } ?: presets.first()

    fun render(g: Gfx, d: TradeData, s: TradeStyle, banner: ImageStyle) {
        val W = g.w.toFloat(); val H = g.h.toFloat()
        val ch = H - if (banner.position == BannerPosition.BOTTOM) H * banner.heightPct.coerceIn(5, 30) / 100f else 0f
        val v = 1f + (ch / W - 1.075f).coerceAtLeast(0f) * 0.30f
        val u = minOf(W, H * 0.8f) / 1080f * v
        val dark = Col.lum(s.background) < 0.5
        val fam = s.font.fam
        fun t(size: Float, color: Long = s.text, italic: Boolean = false, spacing: Float = 0f, shadow: Float = 0f) =
            T(size, color, true, italic, fam, TAlign.CENTER, spacing, shadow)

        // ---- the two halves, split along a tilted line
        val tilt = tan(Math.toRadians(s.angle.toDouble())).toFloat()
        val midTop = W / 2 + tilt * ch / 2        // x of the dividing line at y = 0
        val midBot = W / 2 - tilt * ch / 2        // ... at y = ch
        fun colorOf(side: TradeSide) = if (s.useTeamColors) side.primary else s.accent
        val rightC = colorOf(d.right); val leftC = if (s.useTeamColors) d.left.primary else Col.mix(s.accent, s.background, 0.55f)

        g.rect(0f, 0f, W, H, P(s.background))
        val rightGrad = Grad(W, 0f, W * 0.35f, ch, longArrayOf(Col.darken(rightC, if (dark) 0.15f else 0f), Col.darken(rightC, if (dark) 0.62f else 0.25f)))
        val leftGrad = Grad(0f, 0f, W * 0.65f, ch, longArrayOf(Col.darken(leftC, if (dark) 0.15f else 0f), Col.darken(leftC, if (dark) 0.62f else 0.25f)))
        val lightMode = !dark
        g.poly(floatArrayOf(midTop, 0f, W, 0f, W, ch, midBot, ch), P(grad = if (lightMode) Grad(W, 0f, W * 0.4f, ch, longArrayOf(Col.mix(rightC, 0xFFFFFFFF, 0.55f), Col.mix(rightC, 0xFFFFFFFF, 0.78f))) else rightGrad))
        g.poly(floatArrayOf(0f, 0f, midTop, 0f, midBot, ch, 0f, ch), P(grad = if (lightMode) Grad(0f, 0f, W * 0.6f, ch, longArrayOf(Col.mix(leftC, 0xFFFFFFFF, 0.55f), Col.mix(leftC, 0xFFFFFFFF, 0.78f))) else leftGrad))
        // soft light behind each player
        g.circle(W * 0.76f, ch * 0.48f, W * 0.45f, P(rgrad = RGrad(W * 0.76f, ch * 0.48f, W * 0.45f, longArrayOf(Col.alpha(0xFFFFFFFF, if (dark) 0.16f else 0.35f), 0x00FFFFFF))))
        g.circle(W * 0.24f, ch * 0.48f, W * 0.45f, P(rgrad = RGrad(W * 0.24f, ch * 0.48f, W * 0.45f, longArrayOf(Col.alpha(0xFFFFFFFF, if (dark) 0.16f else 0.35f), 0x00FFFFFF))))

        // free horizontal space of each half at height y (the strip is tilted, so it depends on y)
        val sw = W * s.stripWidth.coerceIn(1, 14) / 100f
        fun stripX(y: Float) = midTop + (midBot - midTop) * (y / ch)
        fun rightSpan(y: Float) = (stripX(y) + sw / 2 + 12 * u) to W - 12 * u
        fun leftSpan(y: Float) = 12 * u to (stripX(y) - sw / 2 - 12 * u)

        // ---- players (cut-out headshots, anchored to the bottom of the content area)
        val baseY = ch * 0.80f
        // both players get the same size: the narrower of the two free spans decides
        val probeY = baseY - W * 0.17f
        val spanR = rightSpan(probeY).let { it.second - it.first }
        val spanL = leftSpan(probeY).let { it.second - it.first }
        val pw = minOf(minOf(spanR, spanL) * 1.22f, W * 0.64f)
        fun player(side: TradeSide, right: Boolean) {
            val (x0, x1) = if (right) rightSpan(probeY) else leftSpan(probeY)
            val img = side.headshot
            val w = pw
            val cx = (x0 + x1) / 2
            if (img != null) {
                val h = w * img.height / img.width
                g.image(img, cx - w / 2, baseY - h, w, h)
            } else {
                // no photo: a neutral silhouette
                g.circle(cx, baseY - w * 0.52f, w * 0.17f, P(Col.alpha(0xFF000000, 0.35f)))
                g.roundRect(cx - w * 0.38f, baseY - w * 0.32f, w * 0.76f, w * 0.32f, w * 0.12f, P(Col.alpha(0xFF000000, 0.35f)))
            }
        }
        player(d.right, true); player(d.left, false)
        // fade the lower edge of the cut-outs into the background so they do not end abruptly
        g.rect(0f, baseY - 8 * u, W, ch - baseY + 8 * u, P(grad = Grad(0f, baseY - 8 * u, 0f, ch, longArrayOf(0x00000000, Col.alpha(if (dark) 0xFF000000 else 0xFF1B2A41, if (dark) 0.92f else 0.80f)))))

        // ---- the strip between them
        val strip = floatArrayOf(midTop - sw / 2, 0f, midTop + sw / 2, 0f, midBot + sw / 2, ch, midBot - sw / 2, ch)
        g.poly(strip, P(s.stripColor, glow = 14 * u))
        g.poly(strip, P(s.stripColor))

        // ---- label + arrows
        val label = s.label.uppercase()
        val lt = t(30 * u, if (Col.lum(s.accent) > 0.6) 0xFF0B1220 else 0xFFFFFFFF, spacing = 0.18f)
        val lw = g.measure(label, lt) + 80 * u
        g.roundRect(W / 2 - lw / 2, ch * 0.045f, lw, 62 * u, 31 * u, P(s.accent))
        g.text(label, W / 2, ch * 0.045f + 31 * u, lt)
        if (s.showArrows) {
            val cy = ch * 0.40f; val r = 52 * u
            val cx = W / 2 + tilt * (ch * 0.5f - cy)
            g.circle(cx, cy, r, P(0xFFFFFFFF, glow = 12 * u)); g.circle(cx, cy, r, P(0xFFFFFFFF))
            val dk = 0xFF0B1220
            // left-pointing arrow (upper) and right-pointing arrow (lower)
            g.poly(floatArrayOf(cx - r * 0.60f, cy - r * 0.22f, cx - r * 0.18f, cy - r * 0.52f, cx - r * 0.18f, cy - r * 0.32f, cx + r * 0.55f, cy - r * 0.32f, cx + r * 0.55f, cy - r * 0.12f, cx - r * 0.18f, cy - r * 0.12f, cx - r * 0.18f, cy + 0f), P(dk))
            g.poly(floatArrayOf(cx + r * 0.60f, cy + r * 0.22f, cx + r * 0.18f, cy + r * 0.52f, cx + r * 0.18f, cy + r * 0.32f, cx - r * 0.55f, cy + r * 0.32f, cx - r * 0.55f, cy + r * 0.12f, cx + r * 0.18f, cy + r * 0.12f, cx + r * 0.18f, cy + 0f), P(dk))
        }

        // ---- names + logos (centred in the free space of each half)
        fun caption(side: TradeSide, right: Boolean) {
            var y = ch * 0.845f
            val (x0, x1) = if (right) rightSpan(y) else leftSpan(y)
            val cx = (x0 + x1) / 2; val span = x1 - x0
            val shadow = if (dark) 6 * u else 0f
            if (s.showNames) side.playerEn?.let {
                val name = it.uppercase()
                g.text(name, cx, y, fitText(g, name, t(52 * u, s.text, italic = true, spacing = 0.02f, shadow = shadow), span))
                y += 54 * u
            }
            if (s.showLogos) {
                val ls = 70 * u
                val tn = side.teamEn.uppercase()
                val tt = fitText(g, tn, t(30 * u, Col.alpha(s.text, 0.9f), spacing = 0.08f), span - ls - 24 * u)
                val total = ls + 16 * u + g.measure(tn, tt)
                val lx = cx - total / 2
                val logo = side.logo
                if (logo != null) g.image(logo, lx, y - ls * 0.45f, ls, ls)
                else { g.circle(lx + ls / 2, y + ls * 0.05f, ls * 0.42f, P(side.primary)); g.circle(lx + ls / 2, y + ls * 0.05f, ls * 0.42f, P(side.secondary, stroke = 3 * u)) }
                g.text(tn, lx + ls + 16 * u + g.measure(tn, tt) / 2, y + ls * 0.05f, tt)
            }
        }
        caption(d.right, true); caption(d.left, false)

        drawWatermark(g, banner, dark, u)
        drawStrip(g, banner)
    }
}
