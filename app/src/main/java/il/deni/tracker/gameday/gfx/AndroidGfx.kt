package il.deni.tracker.gameday.gfx

import android.graphics.*

class AndroidGfx(private val c: Canvas, override val w: Int, override val h: Int) : Gfx {

    private fun paint(p: P): Paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = p.color.toInt()
        style = if (p.stroke > 0f) Paint.Style.STROKE else Paint.Style.FILL
        if (p.stroke > 0f) strokeWidth = p.stroke
        p.grad?.let { g -> shader = LinearGradient(g.x0, g.y0, g.x1, g.y1, IntArray(g.colors.size) { g.colors[it].toInt() }, g.stops, Shader.TileMode.CLAMP) }
        p.rgrad?.let { g -> shader = RadialGradient(g.cx, g.cy, g.r, IntArray(g.colors.size) { g.colors[it].toInt() }, g.stops, Shader.TileMode.CLAMP) }
        if (p.glow > 0f) maskFilter = BlurMaskFilter(p.glow, BlurMaskFilter.Blur.NORMAL)
    }

    override fun rect(x: Float, y: Float, w: Float, h: Float, p: P) { c.drawRect(x, y, x + w, y + h, paint(p)) }
    override fun roundRect(x: Float, y: Float, w: Float, h: Float, r: Float, p: P) { c.drawRoundRect(RectF(x, y, x + w, y + h), r, r, paint(p)) }
    override fun circle(cx: Float, cy: Float, r: Float, p: P) { c.drawCircle(cx, cy, r, paint(p)) }
    override fun poly(pts: FloatArray, p: P) {
        val path = Path()
        path.moveTo(pts[0], pts[1])
        var i = 2
        while (i < pts.size) { path.lineTo(pts[i], pts[i + 1]); i += 2 }
        path.close()
        c.drawPath(path, paint(p))
    }
    override fun line(x0: Float, y0: Float, x1: Float, y1: Float, p: P) { c.drawLine(x0, y0, x1, y1, paint(p.copy(stroke = maxOf(p.stroke, 1f)))) }
    override fun arc(cx: Float, cy: Float, r: Float, startDeg: Float, sweepDeg: Float, p: P) {
        c.drawArc(RectF(cx - r, cy - r, cx + r, cy + r), startDeg, sweepDeg, false, paint(p.copy(stroke = maxOf(p.stroke, 1f))))
    }

    private fun textPaint(t: T): Paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textSize = t.size
        color = t.color.toInt()
        letterSpacing = t.spacing
        textAlign = when (t.align) { TAlign.LEFT -> Paint.Align.LEFT; TAlign.CENTER -> Paint.Align.CENTER; TAlign.RIGHT -> Paint.Align.RIGHT }
        val name = when (t.fam) { Fam.SANS -> "sans-serif"; Fam.CONDENSED -> "sans-serif-condensed"; Fam.SERIF -> "serif" }
        val style = when { t.bold && t.italic -> Typeface.BOLD_ITALIC; t.bold -> Typeface.BOLD; t.italic -> Typeface.ITALIC; else -> Typeface.NORMAL }
        typeface = Typeface.create(name, style)
        t.grad?.let { g -> shader = LinearGradient(g.x0, g.y0, g.x1, g.y1, IntArray(g.colors.size) { g.colors[it].toInt() }, g.stops, Shader.TileMode.CLAMP) }
    }

    override fun measure(s: String, t: T): Float = textPaint(t).measureText(s)

    override fun text(s: String, x: Float, y: Float, t: T) {
        val p = textPaint(t)
        val baseline = y - (p.fontMetrics.ascent + p.fontMetrics.descent) / 2f
        if (t.shadow > 0f) {
            val sp = textPaint(t.copy(color = 0x99000000, grad = null))
            sp.maskFilter = BlurMaskFilter(t.shadow * 1.5f, BlurMaskFilter.Blur.NORMAL)
            c.drawText(s, x + t.shadow * 0.4f, baseline + t.shadow, sp)
        }
        if (t.outline > 0f) {
            val op = textPaint(t.copy(color = t.outlineColor, grad = null)).apply { style = Paint.Style.STROKE; strokeWidth = t.outline; strokeJoin = Paint.Join.ROUND }
            c.drawText(s, x, baseline, op)
        }
        c.drawText(s, x, baseline, p)
    }

    override fun image(img: Img, x: Float, y: Float, w: Float, h: Float, alpha: Float) {
        val bmp = img.handle as Bitmap
        val s = minOf(w / bmp.width, h / bmp.height)
        val dw = bmp.width * s; val dh = bmp.height * s
        val p = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG).apply { this.alpha = (alpha * 255).toInt() }
        c.drawBitmap(bmp, null, RectF(x + (w - dw) / 2, y + (h - dh) / 2, x + (w + dw) / 2, y + (h + dh) / 2), p)
    }

    override fun save() { c.save() }
    override fun restore() { c.restore() }
    override fun clipPoly(pts: FloatArray) {
        val path = Path()
        path.moveTo(pts[0], pts[1])
        var i = 2
        while (i < pts.size) { path.lineTo(pts[i], pts[i + 1]); i += 2 }
        path.close()
        c.clipPath(path)
    }
    override fun rotate(deg: Float, px: Float, py: Float) { c.rotate(deg, px, py) }
}
