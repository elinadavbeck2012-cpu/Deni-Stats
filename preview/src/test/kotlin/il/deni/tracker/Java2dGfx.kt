package il.deni.tracker

import il.deni.tracker.gameday.gfx.*
import java.awt.*
import java.awt.font.TextAttribute
import java.awt.font.TextLayout
import java.awt.geom.*
import java.awt.image.BufferedImage

/** JVM Java2D backend for the game-day templates, so they can be rendered to PNG in tests. */
class Java2dGfx(override val w: Int, override val h: Int) : Gfx {
    val image = BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB)
    private val g2: Graphics2D = image.createGraphics().apply {
        setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON)
        setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON)
        setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE)
        setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC)
    }
    private val stack = ArrayList<Pair<AffineTransform, Shape?>>()

    private fun col(c: Long, alphaMul: Float = 1f) =
        Color((c shr 16 and 0xFF).toInt(), (c shr 8 and 0xFF).toInt(), (c and 0xFF).toInt(), (((c shr 24) and 0xFF) * alphaMul).toInt().coerceIn(0, 255))

    private fun fractions(n: Int, stops: FloatArray?) = stops ?: FloatArray(n) { if (n == 1) 0f else it / (n - 1f) }

    private fun paintOf(p: P, alphaMul: Float = 1f): java.awt.Paint {
        p.grad?.let { g ->
            if (g.x0 == g.x1 && g.y0 == g.y1) return col(g.colors[0], alphaMul)
            return LinearGradientPaint(Point2D.Float(g.x0, g.y0), Point2D.Float(g.x1, g.y1), fractions(g.colors.size, g.stops), Array(g.colors.size) { col(g.colors[it], alphaMul) })
        }
        p.rgrad?.let { g -> return RadialGradientPaint(Point2D.Float(g.cx, g.cy), g.r, fractions(g.colors.size, g.stops), Array(g.colors.size) { col(g.colors[it], alphaMul) }) }
        return col(p.color, alphaMul)
    }

    private fun draw(shape: Shape, p: P) {
        if (p.glow > 0f) {
            // approximate a blur with stacked translucent layers
            for (i in 8 downTo 1) {
                val grow = p.glow * i / 8f
                if (p.stroke > 0f) { g2.paint = paintOf(p, 0.07f); g2.stroke = BasicStroke(p.stroke + grow * 2, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND); g2.draw(shape) }
                else { g2.paint = paintOf(p, 0.09f); g2.stroke = BasicStroke(grow * 2, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND); g2.fill(shape); g2.draw(shape) }
            }
            return
        }
        g2.paint = paintOf(p)
        if (p.stroke > 0f) { g2.stroke = BasicStroke(p.stroke, BasicStroke.CAP_BUTT, BasicStroke.JOIN_MITER); g2.draw(shape) } else g2.fill(shape)
    }

    override fun rect(x: Float, y: Float, w: Float, h: Float, p: P) = draw(Rectangle2D.Float(x, y, w, h), p)
    override fun roundRect(x: Float, y: Float, w: Float, h: Float, r: Float, p: P) = draw(RoundRectangle2D.Float(x, y, w, h, r * 2, r * 2), p)
    override fun circle(cx: Float, cy: Float, r: Float, p: P) = draw(Ellipse2D.Float(cx - r, cy - r, r * 2, r * 2), p)
    override fun poly(pts: FloatArray, p: P) {
        val path = Path2D.Float(); path.moveTo(pts[0], pts[1])
        var i = 2; while (i < pts.size) { path.lineTo(pts[i], pts[i + 1]); i += 2 }
        path.closePath(); draw(path, p)
    }
    override fun line(x0: Float, y0: Float, x1: Float, y1: Float, p: P) = draw(Line2D.Float(x0, y0, x1, y1), p.copy(stroke = maxOf(p.stroke, 1f)))
    override fun arc(cx: Float, cy: Float, r: Float, startDeg: Float, sweepDeg: Float, p: P) =
        draw(Arc2D.Float(cx - r, cy - r, r * 2, r * 2, -startDeg, -sweepDeg, Arc2D.OPEN), p.copy(stroke = maxOf(p.stroke, 1f)))

    private fun font(t: T): Font {
        val name = if (t.fam == Fam.SERIF) "Serif" else "SansSerif"
        val style = (if (t.bold) Font.BOLD else 0) or (if (t.italic) Font.ITALIC else 0)
        var f = Font(name, style, 1).deriveFont(t.size)
        val attrs = HashMap<TextAttribute, Any>()
        if (t.spacing != 0f) attrs[TextAttribute.TRACKING] = t.spacing
        if (t.fam == Fam.CONDENSED) attrs[TextAttribute.WIDTH] = 0.82f
        if (attrs.isNotEmpty()) f = f.deriveFont(attrs)
        return f
    }

    private fun layout(s: String, t: T) = TextLayout(if (s.isEmpty()) " " else s, font(t), g2.fontRenderContext)
    override fun measure(s: String, t: T) = layout(s, t).advance

    override fun text(s: String, x: Float, y: Float, t: T) {
        val l = layout(s, t)
        val bx = when (t.align) { TAlign.LEFT -> x; TAlign.CENTER -> x - l.advance / 2; TAlign.RIGHT -> x - l.advance }
        val by = y + (l.ascent - l.descent) / 2
        if (t.shadow > 0f) {
            for (i in 6 downTo 1) {
                g2.paint = Color(0, 0, 0, 22)
                g2.stroke = BasicStroke(t.shadow * i / 3f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND)
                val sh = l.getOutline(AffineTransform.getTranslateInstance((bx + t.shadow * 0.4f).toDouble(), (by + t.shadow).toDouble()))
                g2.draw(sh)
            }
        }
        val shape = l.getOutline(AffineTransform.getTranslateInstance(bx.toDouble(), by.toDouble()))
        if (t.outline > 0f) { g2.paint = col(t.outlineColor); g2.stroke = BasicStroke(t.outline, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND); g2.draw(shape) }
        g2.paint = if (t.grad != null) paintOf(P(grad = t.grad)) else col(t.color)
        g2.fill(shape)
    }

    override fun image(img: Img, x: Float, y: Float, w: Float, h: Float, alpha: Float) {
        val bi = img.handle as BufferedImage
        val s = minOf(w / bi.width, h / bi.height)
        val dw = bi.width * s; val dh = bi.height * s
        val old = g2.composite
        g2.composite = AlphaComposite.getInstance(AlphaComposite.SRC_OVER, alpha)
        g2.drawImage(bi, (x + (w - dw) / 2).toInt(), (y + (h - dh) / 2).toInt(), dw.toInt(), dh.toInt(), null)
        g2.composite = old
    }

    override fun save() { stack += g2.transform to g2.clip }
    override fun restore() { val (t, c) = stack.removeAt(stack.lastIndex); g2.transform = t; g2.clip = c }
    override fun clipPoly(pts: FloatArray) {
        val path = Path2D.Float(); path.moveTo(pts[0], pts[1])
        var i = 2; while (i < pts.size) { path.lineTo(pts[i], pts[i + 1]); i += 2 }
        path.closePath(); g2.clip(path)
    }
    override fun rotate(deg: Float, px: Float, py: Float) { g2.rotate(Math.toRadians(deg.toDouble()), px.toDouble(), py.toDouble()) }
}
