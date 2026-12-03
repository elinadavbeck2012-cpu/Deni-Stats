package il.deni.tracker.gameday

import il.deni.tracker.gameday.gfx.*
import il.deni.tracker.news.BannerGeometry
import il.deni.tracker.news.BannerPosition
import il.deni.tracker.news.ImageStyle

/** Shared by the game-day and trade graphics: text fitting, the faint watermark and the DENI AVDIJA|EB strip. */

internal fun fitText(g: Gfx, s: String, t: T, maxW: Float): T {
    var size = t.size
    while (size > 10f && g.measure(s, t.copy(size = size)) > maxW) size -= 2f
    return t.copy(size = size)
}

/** Faint diagonal repetition of the banner text over the whole picture. */
internal fun drawWatermark(g: Gfx, banner: ImageStyle, dark: Boolean, u: Float) {
    if (!banner.watermark) return
    val text = banner.bannerText.uppercase()
    val a = banner.watermarkOpacity.coerceIn(2, 40) / 100f
    val tt = T(34 * u, Col.alpha(if (dark) 0xFFFFFFFF else 0xFF000000, a), true, false, Fam.SANS, TAlign.CENTER, 0.14f)
    val W = g.w.toFloat(); val H = g.h.toFloat()
    val stepX = g.measure(text, tt) + 150 * u
    val stepY = 150 * u
    g.save()
    g.rotate(-28f, W / 2, H / 2)
    var row = 0
    var y = -H * 0.6f
    while (y < H * 1.6f) {
        var x = -W * 0.6f - if (row % 2 == 0) 0f else stepX / 2
        while (x < W * 1.6f) { g.text(text, x, y, tt); x += stepX }
        y += stepY; row++
    }
    g.restore()
}

/** The banner strip with the name. */
internal fun drawStrip(g: Gfx, b: ImageStyle) {
    val W = g.w.toFloat()
    val box = BannerGeometry.box(g.h, b)
    val top = b.position == BannerPosition.TOP
    g.rect(0f, box.top, W, box.height, P(b.bannerColor))
    if (b.accentStripe) {
        val tt = g.h * 0.006f
        g.rect(0f, if (top) box.top + box.height else box.top - tt, W, tt, P(0xFFFFFFFF))
    }
    val text = b.bannerText.uppercase()
    val base = T(box.height * 0.52f, b.textColor, true, false, Fam.SANS, TAlign.CENTER, 0.06f)
    g.text(text, W / 2, box.top + box.height / 2, fitText(g, text, base, W * 0.9f))
}
