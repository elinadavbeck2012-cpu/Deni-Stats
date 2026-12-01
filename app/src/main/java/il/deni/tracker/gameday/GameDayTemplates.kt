package il.deni.tracker.gameday

import il.deni.tracker.gameday.gfx.*
import il.deni.tracker.news.BannerGeometry
import il.deni.tracker.news.BannerPosition
import il.deni.tracker.news.ImageStyle

class Template(
    val id: String,
    val name: String,
    val description: String,
    val defaults: GameDayStyle,
    val draw: (Ctx) -> Unit,
)

/** Everything a template needs, with the common sizes and helpers. */
class Ctx(val g: Gfx, val d: GameDayData, val s: GameDayStyle, val p: Palette, val banner: ImageStyle) {
    val W = g.w.toFloat()
    val H = g.h.toFloat()
    /** content height: the banner strip (bottom) is excluded */
    val ch = H - if (s.showBanner && banner.position == BannerPosition.BOTTOM) H * banner.heightPct.coerceIn(5, 30) / 100f else 0f
    /** grows elements a little on tall canvases (stories) so they do not look lost */
    val v = 1f + (ch / W - 1.075f).coerceAtLeast(0f) * 0.30f
    /** size unit: 1.0 on the 1080x1350 canvas */
    val u = minOf(W, H * 0.8f) / 1080f * v
    val fam = s.font.fam
    /** vertical stretch for the shorter square canvas */
    val tall = ch / 1100f

    fun t(size: Float, color: Long = p.text, bold: Boolean = true, italic: Boolean = false, align: TAlign = TAlign.CENTER,
          spacing: Float = 0f, shadow: Float = 0f, fam: Fam = this.fam) = T(size, color, bold, italic, fam, align, spacing, shadow)

    fun fit(str: String, t: T, maxW: Float): T {
        var size = t.size
        while (size > 10f && g.measure(str, t.copy(size = size)) > maxW) size -= 2f
        return t.copy(size = size)
    }

    fun text(str: String, x: Float, y: Float, t: T, maxW: Float = W * 0.9f) = g.text(str, x, y, fit(str, t, maxW))

    fun name(team: TeamInfo): String? = when (s.nameLang) { NameLang.NONE -> null; NameLang.EN -> team.nameEn; NameLang.HE -> team.nameHe }
    fun record(team: TeamInfo): String? = if (s.showRecords) team.record else null

    fun logo(team: TeamInfo, cx: Float, cy: Float, size0: Float, shadow: Boolean = true) {
        val size = minOf(size0 * v, W * 0.42f)
        if (shadow && team.logo != null) g.circle(cx, cy + size * 0.08f, size * 0.42f, P(0x55000000, glow = size * 0.12f))
        val img = team.logo
        if (img != null) g.image(img, cx - size / 2, cy - size / 2, size, size)
        else {
            // logo not downloaded: a clean team-coloured disc with the code
            g.circle(cx, cy, size * 0.45f, P(team.primary))
            g.circle(cx, cy, size * 0.45f, P(team.secondary, stroke = size * 0.035f))
            val col = if (Col.lum(team.primary) > 0.6) 0xFF111111 else 0xFFFFFFFF
            g.text(team.code, cx, cy, fit(team.code, t(size * 0.3f, col, spacing = 0.04f), size * 0.7f))
        }
    }

    /** name + record under a logo */
    fun caption(team: TeamInfo, cx: Float, y: Float, maxW: Float, nameSize: Float = 38f * u, color: Long = p.text, italic: Boolean = false) {
        var yy = y
        name(team)?.let { text(it, cx, yy, t(nameSize, color, italic = italic, spacing = 0.06f), maxW); yy += nameSize * 1.05f }
        record(team)?.let { text(it, cx, yy, t(nameSize * 0.72f, p.dim, bold = false), maxW) }
    }

    fun pill(label: String, cx: Float, cy: Float, fill: Long, textColor: Long, size: Float = 30f * u) {
        val tt = t(size, textColor, spacing = 0.16f)
        val w = g.measure(label, tt) + size * 2.6f
        g.roundRect(cx - w / 2, cy - size * 1.1f, w, size * 2.2f, size * 1.1f, P(fill))
        g.text(label, cx, cy, tt)
    }

    /** "WED · DEC 3" and the stage / venue line, if switched on */
    fun dateLine(y: Float, color: Long = p.dim, size: Float = 32f * u) {
        if (s.showDate) text(d.dateText, W / 2, y, t(size, color, spacing = 0.14f), W * 0.86f)
    }

    fun infoLine(y: Float, color: Long = p.dim, size: Float = 28f * u) {
        val parts = ArrayList<String>()
        if (s.showStage) d.stageText?.let { parts += it }
        if (s.showVenue) d.venue?.let { parts += it.uppercase() }
        if (parts.isNotEmpty()) text(parts.joinToString("  ·  "), W / 2, y, t(size, color, bold = false, spacing = 0.1f), W * 0.88f)
    }

    fun vGrad(vararg colors: Long) = Grad(0f, 0f, 0f, H, colors)
}

object GameDayTemplates {
    private fun base(id: String, f: GameDayStyle.() -> GameDayStyle) = GameDayStyle(templateId = id).f()

    val all: List<Template> = listOf(
        Template("classic", "קלאסי", "כהה ונקי עם מסגרת בצבע הדגש",
            base("classic") { this }) { c -> classic(c) },
        Template("split", "צבעי הקבוצות", "מסך מפוצל באלכסון בצבעי שתי הקבוצות",
            base("split") { copy(useTeamColors = true, background = 0xFF05070C, nameLang = NameLang.EN) }) { c -> split(c) },
        Template("poster", "פוסטר", "שעה ענקית ברקע, סמלים למעלה",
            base("poster") { copy(background = 0xFF0A0F1C, accent = 0xFFFF3B5C, accent2 = 0xFFFFB703, font = FontChoice.CONDENSED) }) { c -> poster(c) },
        Template("neon", "ניאון", "קווי זוהר על רקע שחור",
            base("neon") { copy(background = 0xFF07070D, accent = 0xFF00E5FF, accent2 = 0xFFFF2D95) }) { c -> neon(c) },
        Template("court", "פרקט", "קווי מגרש על רצפת פרקט",
            base("court") { copy(background = 0xFF1A0F06, accent = 0xFFFF6B1A, accent2 = 0xFFFFFFFF) }) { c -> court(c) },
        Template("clean", "בהיר ונקי", "רקע בהיר, מינימליסטי ומודרני",
            base("clean") { copy(background = 0xFFF3F5F9, text = 0xFF0B1220, accent = 0xFFD7263D, accent2 = 0xFF1B2A41) }) { c -> clean(c) },
        Template("prestige", "יוקרה", "שחור וזהב עם מסגרת כפולה",
            base("prestige") { copy(background = 0xFF0A0805, accent = 0xFFD4AF37, accent2 = 0xFFF5E6A8, font = FontChoice.SERIF, vsText = "VS") }) { c -> prestige(c) },
        Template("broadcast", "שידור", "בסגנון גרפיקת שידור טלוויזיה",
            base("broadcast") { copy(useTeamColors = true, background = 0xFF0B1018, font = FontChoice.CONDENSED) }) { c -> broadcast(c) },
    )

    fun byId(id: String) = all.firstOrNull { it.id == id } ?: all.first()

    /** Draws the whole graphic: the chosen template, then the DENI AVDIJA|EB strip. */
    fun render(g: Gfx, d: GameDayData, s: GameDayStyle, banner: ImageStyle) {
        val c = Ctx(g, d, s, Palettes.of(s, d), banner)
        byId(s.templateId).draw(c)
        watermark(c)
        if (s.showBanner) strip(c)
    }

    /** Faint diagonal repetition of the banner text over the whole picture. */
    private fun watermark(c: Ctx) = with(c) {
        if (!banner.watermark) return@with
        val text = banner.bannerText.uppercase()
        val a = banner.watermarkOpacity.coerceIn(2, 40) / 100f
        val tt = T(34 * u, Col.alpha(if (p.dark) 0xFFFFFFFF else 0xFF000000, a), true, false, Fam.SANS, TAlign.CENTER, 0.14f)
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

    // ---- the DENI AVDIJA|EB strip ---------------------------------------------------------------------------

    private fun strip(c: Ctx) {
        val g = c.g; val b = c.banner
        val box = BannerGeometry.box(g.h, b)
        val top = b.position == BannerPosition.TOP
        g.rect(0f, box.top, c.W, box.height, P(b.bannerColor))
        if (b.accentStripe) {
            val tt = g.h * 0.006f
            g.rect(0f, if (top) box.top + box.height else box.top - tt, c.W, tt, P(0xFFFFFFFF))
        }
        val text = b.bannerText.uppercase()
        val base = T(box.height * 0.52f, b.textColor, true, false, Fam.SANS, TAlign.CENTER, 0.06f)
        g.text(text, c.W / 2, box.top + box.height / 2, c.fit(text, base, c.W * 0.9f))
    }

    // ================================ 1. classic =====================================================================

    private fun classic(c: Ctx) = with(c) {
        g.rect(0f, 0f, W, H, P(grad = vGrad(Col.mix(p.bg, p.accent, 0.10f), p.bg, p.bgDeep)))
        g.circle(W / 2, ch * 0.40f, W * 0.75f, P(rgrad = RGrad(W / 2, ch * 0.40f, W * 0.75f, longArrayOf(Col.alpha(p.accent, 0.32f), Col.alpha(p.accent, 0f)))))
        g.roundRect(28 * u, 28 * u, W - 56 * u, H - 56 * u, 34 * u, P(Col.alpha(p.accent, 0.55f), stroke = 3 * u))

        pill(s.label.uppercase(), W / 2, ch * 0.085f, p.accent, p.onAccent)
        dateLine(ch * 0.145f)

        val ly = ch * 0.385f; val size = W * 0.29f
        logo(d.opp, W * 0.25f, ly, size); logo(d.mine, W * 0.75f, ly, size)
        g.line(W / 2, ly - 150 * tall, W / 2, ly - 70 * tall, P(Col.alpha(p.text, 0.35f), stroke = 3 * u))
        g.line(W / 2, ly + 70 * tall, W / 2, ly + 150 * tall, P(Col.alpha(p.text, 0.35f), stroke = 3 * u))
        text(s.vsText, W / 2, ly, t(88 * u, p.text, italic = true, spacing = 0.04f, shadow = 6 * u))
        caption(d.opp, W * 0.25f, ly + size * 0.62f, W * 0.4f)
        caption(d.mine, W * 0.75f, ly + size * 0.62f, W * 0.4f)

        val py = ch * 0.655f; val ph = ch * 0.19f; val px = W * 0.14f; val pw = W * 0.72f
        g.roundRect(px, py, pw, ph, 36 * u, P(0x59000000))
        g.roundRect(px, py, pw, ph, 36 * u, P(p.accent, stroke = 5 * u))
        pill("TIP-OFF", W / 2, py, p.accent, p.onAccent, 24 * u)
        text(d.timeText, W / 2, py + ph * 0.44f, t(ch * 0.105f, p.text, spacing = 0.02f, shadow = 8 * u), pw * 0.8f)
        text("ISRAEL TIME", W / 2, py + ph * 0.83f, t(24 * u, p.dim, spacing = 0.3f))
        infoLine(ch * 0.915f)
    }

    // ================================ 2. split =======================================================================

    private fun split(c: Ctx) = with(c) {
        g.rect(0f, 0f, W, H, P(0xFF000000))
        val oppC = Col.darken(p.opp, 0.1f); val mineC = Col.darken(p.mine, 0.1f)
        g.poly(floatArrayOf(0f, 0f, W * 0.57f, 0f, W * 0.43f, H, 0f, H), P(grad = Grad(0f, 0f, W * 0.6f, 0f, longArrayOf(Col.darken(oppC, 0.45f), oppC))))
        g.poly(floatArrayOf(W * 0.57f, 0f, W, 0f, W, H, W * 0.43f, H), P(grad = Grad(W * 0.4f, 0f, W, 0f, longArrayOf(mineC, Col.darken(mineC, 0.45f)))))
        // light sweep + shade for depth
        g.rect(0f, 0f, W, H, P(grad = Grad(0f, ch * 0.30f, 0f, H, longArrayOf(0x00000000, 0xF2000000))))
        g.rect(0f, 0f, W, ch * 0.18f, P(grad = Grad(0f, 0f, 0f, ch * 0.18f, longArrayOf(0x88000000, 0x00000000))))
        val lx = W * 0.57f - W * 0.14f * (ch * 0.64f / H)
        g.line(W * 0.57f, 0f, lx, ch * 0.64f, P(0xFFFFFFFF, stroke = 7 * u, glow = 14 * u))
        g.line(W * 0.57f, 0f, lx, ch * 0.64f, P(0xFFFFFFFF, stroke = 3 * u))

        pill(s.label.uppercase(), W / 2, ch * 0.075f, 0x99000000, 0xFFFFFFFF)
        val ly = ch * 0.36f; val size = W * 0.38f
        logo(d.opp, W * 0.235f, ly, size); logo(d.mine, W * 0.765f, ly, size)
        g.circle(W / 2, ly, 74 * u, P(0xF2000000)); g.circle(W / 2, ly, 74 * u, P(0xFFFFFFFF, stroke = 5 * u))
        text(s.vsText, W / 2, ly, t(58 * u, 0xFFFFFFFF, italic = true), 120 * u)
        caption(d.opp, W * 0.235f, ly + size * 0.60f, W * 0.4f, 44 * u, 0xFFFFFFFF, italic = true)
        caption(d.mine, W * 0.765f, ly + size * 0.60f, W * 0.4f, 44 * u, 0xFFFFFFFF, italic = true)

        text(d.timeText, W / 2, ch * 0.745f, t(ch * 0.14f, 0xFFFFFFFF, italic = true, shadow = 10 * u), W * 0.8f)
        text("ISRAEL TIME" + if (s.showDate) "  ·  ${d.dateText}" else "", W / 2, ch * 0.845f, t(30 * u, 0xDDFFFFFF, spacing = 0.18f), W * 0.88f)
        infoLine(ch * 0.9f, 0xAAFFFFFF)
    }

    // ================================ 3. poster ======================================================================

    private fun poster(c: Ctx) = with(c) {
        g.rect(0f, 0f, W, H, P(grad = vGrad(Col.mix(p.bg, p.accent, 0.12f), p.bg, p.bgDeep)))
        // giant outlined time behind everything
        val big = fit(d.timeText, t(W * 0.36f, 0x00FFFFFF, italic = true, spacing = -0.02f), W * 0.98f)
        g.text(d.timeText, W / 2 + 12 * u, ch * 0.50f + 12 * u, big.copy(color = Col.alpha(p.accent, 0.16f)))
        g.text(d.timeText, W / 2, ch * 0.50f, big.copy(color = 0xFFFFFFFF, grad = Grad(0f, ch * 0.36f, 0f, ch * 0.64f, longArrayOf(p.accent2, p.accent)), shadow = 14 * u))

        pill(s.label.uppercase(), W / 2, ch * 0.075f, p.accent, p.onAccent)
        val ly = ch * 0.235f; val size = W * 0.24f
        logo(d.opp, W * 0.24f, ly, size); logo(d.mine, W * 0.76f, ly, size)
        text(s.vsText, W / 2, ly, t(80 * u, p.text, italic = true, spacing = 0.04f, shadow = 6 * u))

        text("ISRAEL TIME", W / 2, ch * 0.70f, t(30 * u, p.dim, spacing = 0.4f))
        dateLine(ch * 0.755f, p.text, 40 * u)
        val names = listOfNotNull(name(d.opp), name(d.mine))
        if (names.size == 2) text("${names[0]}   ${s.vsText}   ${names[1]}", W / 2, ch * 0.84f, t(64 * u, p.text, italic = true, spacing = 0.02f), W * 0.92f)
        infoLine(ch * 0.915f)
    }

    // ================================ 4. neon ========================================================================

    private fun neon(c: Ctx) = with(c) {
        g.rect(0f, 0f, W, H, P(p.bg))
        var x = 0f
        while (x < W) { g.line(x, 0f, x, H, P(0x10FFFFFF, stroke = 1.5f)); x += 90 * u }
        var y = 0f
        while (y < H) { g.line(0f, y, W, y, P(0x10FFFFFF, stroke = 1.5f)); y += 90 * u }
        g.rect(0f, 0f, W, H, P(rgrad = RGrad(W / 2, ch * 0.42f, W * 0.85f, longArrayOf(Col.alpha(p.accent, 0.20f), 0xE6000000))))
        g.roundRect(40 * u, 40 * u, W - 80 * u, H - 80 * u, 44 * u, P(p.accent, stroke = 9 * u, glow = 26 * u))
        g.roundRect(40 * u, 40 * u, W - 80 * u, H - 80 * u, 44 * u, P(0xF0FFFFFF, stroke = 2.5f * u))

        text(s.label.uppercase(), W / 2, ch * 0.09f, t(38 * u, p.accent, spacing = 0.4f, shadow = 14 * u))
        dateLine(ch * 0.138f, p.dim)

        val ly = ch * 0.385f; val ring = W * 0.175f
        for ((team, cx, col) in listOf(Triple(d.opp, W * 0.25f, p.accent2), Triple(d.mine, W * 0.75f, p.accent))) {
            g.circle(cx, ly, ring, P(0x66000000))
            g.circle(cx, ly, ring, P(col, stroke = 8 * u, glow = 24 * u))
            g.circle(cx, ly, ring, P(0xF0FFFFFF, stroke = 2.5f * u))
            logo(team, cx, ly, ring * 1.45f, shadow = false)
        }
        text(s.vsText, W / 2, ly, t(84 * u, 0xFFFFFFFF, italic = true, shadow = 18 * u))
        caption(d.opp, W * 0.25f, ly + ring + 52 * u, W * 0.4f)
        caption(d.mine, W * 0.75f, ly + ring + 52 * u, W * 0.4f)

        text(d.timeText, W / 2, ch * 0.715f, t(ch * 0.115f, 0xFFFFFFFF, spacing = 0.04f, shadow = 26 * u), W * 0.75f)
        g.line(W * 0.28f, ch * 0.79f, W * 0.72f, ch * 0.79f, P(p.accent, stroke = 5 * u, glow = 14 * u))
        text("ISRAEL TIME", W / 2, ch * 0.835f, t(26 * u, p.accent, spacing = 0.4f))
        infoLine(ch * 0.895f)
    }

    // ================================ 5. court =======================================================================

    private fun court(c: Ctx) = with(c) {
        g.rect(0f, 0f, W, H, P(grad = vGrad(0xFFD9A066, 0xFFB5733A, 0xFF8C5428)))
        var x = 0f; var i = 0
        while (x < W) { g.rect(x, 0f, 90 * u, H, P(if (i % 2 == 0) 0x14000000 else 0x0AFFFFFF)); g.line(x, 0f, x, H, P(0x26000000, stroke = 2f)); x += 90 * u; i++ }
        g.rect(0f, 0f, W, H, P(0xA6000000))
        g.rect(0f, 0f, W, H, P(rgrad = RGrad(W / 2, ch * 0.5f, W * 0.8f, longArrayOf(Col.alpha(p.accent, 0.20f), 0x66000000))))
        val line = P(0x59FFFFFF, stroke = 5 * u)
        val m = 64 * u
        g.roundRect(m, m, W - 2 * m, H - 2 * m, 8 * u, line)
        g.line(m, ch * 0.5f, W - m, ch * 0.5f, line)
        g.circle(W / 2, ch * 0.5f, W * 0.17f, line)
        val laneW = W * 0.30f; val laneH = ch * 0.17f
        g.rect(W / 2 - laneW / 2, m, laneW, laneH, line)
        g.arc(W / 2, m + laneH * 0.55f, W * 0.34f, 22f, 136f, line)

        pill(s.label.uppercase(), W / 2, ch * 0.115f, p.accent, p.onAccent)
        val ly = ch * 0.47f; val size = W * 0.25f
        logo(d.opp, W * 0.17f, ly, size); logo(d.mine, W * 0.83f, ly, size)
        g.circle(W / 2, ly, W * 0.13f, P(0xE6000000)); g.circle(W / 2, ly, W * 0.13f, P(p.accent, stroke = 6 * u))
        text(s.vsText, W / 2, ly, t(70 * u, 0xFFFFFFFF, italic = true), W * 0.18f)
        caption(d.opp, W * 0.17f, ly + size * 0.64f, W * 0.3f, 32 * u)
        caption(d.mine, W * 0.83f, ly + size * 0.64f, W * 0.3f, 32 * u)

        val py = ch * 0.76f; val ph = ch * 0.135f
        g.roundRect(W * 0.2f, py, W * 0.6f, ph, ph / 2, P(0xE6000000)); g.roundRect(W * 0.2f, py, W * 0.6f, ph, ph / 2, P(p.accent, stroke = 5 * u))
        text(d.timeText, W / 2, py + ph * 0.46f, t(ph * 0.62f, 0xFFFFFFFF, spacing = 0.03f), W * 0.5f)
        text("ISRAEL TIME" + if (s.showDate) "  ·  ${d.dateText}" else "", W / 2, py + ph * 0.84f, t(20 * u, 0xCCFFFFFF, spacing = 0.2f), W * 0.56f)
    }

    // ================================ 6. clean (light) ===============================================================

    private fun clean(c: Ctx) = with(c) {
        g.rect(0f, 0f, W, H, P(grad = vGrad(0xFFFFFFFF.let { Col.mix(it, p.bg, 0.4f) }, p.bg, p.bgDeep)))
        g.poly(floatArrayOf(0f, ch * 0.18f, W, ch * 0.05f, W, ch * 0.62f, 0f, ch * 0.75f), P(Col.alpha(p.accent, 0.07f)))
        g.rect(0f, 0f, W, 16 * u, P(p.accent))

        text(s.label.uppercase(), W / 2, ch * 0.085f, t(34 * u, p.accent, spacing = 0.34f))
        g.line(W * 0.12f, ch * 0.085f, W * 0.30f, ch * 0.085f, P(Col.alpha(p.text, 0.25f), stroke = 3 * u))
        g.line(W * 0.70f, ch * 0.085f, W * 0.88f, ch * 0.085f, P(Col.alpha(p.text, 0.25f), stroke = 3 * u))
        dateLine(ch * 0.135f, Col.alpha(p.text, 0.6f))

        val ly = ch * 0.38f; val size = W * 0.30f
        logo(d.opp, W * 0.25f, ly, size); logo(d.mine, W * 0.75f, ly, size)
        g.circle(W / 2, ly, 62 * u, P(p.accent)); text(s.vsText, W / 2, ly, t(46 * u, 0xFFFFFFFF, italic = true), 100 * u)
        caption(d.opp, W * 0.25f, ly + size * 0.62f, W * 0.4f)
        caption(d.mine, W * 0.75f, ly + size * 0.62f, W * 0.4f)

        text(d.timeText, W / 2, ch * 0.72f, t(ch * 0.135f, p.text, spacing = 0.01f), W * 0.8f)
        g.roundRect(W * 0.38f, ch * 0.795f, W * 0.24f, 10 * u, 5 * u, P(p.accent))
        text("ISRAEL TIME", W / 2, ch * 0.84f, t(26 * u, Col.alpha(p.text, 0.55f), spacing = 0.34f))
        infoLine(ch * 0.905f, Col.alpha(p.text, 0.55f))
    }

    // ================================ 7. prestige ====================================================================

    private fun prestige(c: Ctx) = with(c) {
        val gold = p.accent; val goldHi = p.accent2
        g.rect(0f, 0f, W, H, P(grad = vGrad(0xFF000000, Col.mix(p.bg, gold, 0.10f), 0xFF000000)))
        g.circle(W / 2, ch * 0.42f, W * 0.7f, P(rgrad = RGrad(W / 2, ch * 0.42f, W * 0.7f, longArrayOf(Col.alpha(gold, 0.20f), Col.alpha(gold, 0f)))))
        g.roundRect(34 * u, 34 * u, W - 68 * u, H - 68 * u, 6 * u, P(gold, stroke = 3.5f * u))
        g.roundRect(54 * u, 54 * u, W - 108 * u, H - 108 * u, 4 * u, P(Col.alpha(gold, 0.55f), stroke = 1.5f * u))
        for ((cx, cy) in listOf(34 * u to 34 * u, W - 34 * u to 34 * u, 34 * u to H - 34 * u, W - 34 * u to H - 34 * u)) {
            val r = 14 * u
            g.poly(floatArrayOf(cx, cy - r, cx + r, cy, cx, cy + r, cx - r, cy), P(gold))
        }

        text(s.label.uppercase(), W / 2, ch * 0.105f, t(36 * u, gold, spacing = 0.5f, fam = Fam.SERIF))
        g.line(W * 0.30f, ch * 0.145f, W * 0.70f, ch * 0.145f, P(Col.alpha(gold, 0.7f), stroke = 2 * u))
        g.poly(floatArrayOf(W / 2, ch * 0.145f - 10 * u, W / 2 + 10 * u, ch * 0.145f, W / 2, ch * 0.145f + 10 * u, W / 2 - 10 * u, ch * 0.145f), P(gold))
        dateLine(ch * 0.19f, 0xCCFFFFFF, 30 * u)

        val ly = ch * 0.4f; val size = W * 0.28f
        for ((team, cx) in listOf(d.opp to W * 0.25f, d.mine to W * 0.75f)) {
            g.circle(cx, ly, size * 0.62f, P(0x66000000)); g.circle(cx, ly, size * 0.62f, P(gold, stroke = 3 * u))
            logo(team, cx, ly, size, shadow = false)
        }
        text(s.vsText, W / 2, ly, t(76 * u, gold, italic = true, fam = Fam.SERIF))
        caption(d.opp, W * 0.25f, ly + size * 0.82f, W * 0.4f, 34 * u, 0xFFFFFFFF)
        caption(d.mine, W * 0.75f, ly + size * 0.82f, W * 0.4f, 34 * u, 0xFFFFFFFF)

        val tt = t(ch * 0.115f, gold, fam = Fam.SERIF, spacing = 0.02f)
        g.text(d.timeText, W / 2, ch * 0.745f, fit(d.timeText, tt.copy(grad = Grad(0f, ch * 0.68f, 0f, ch * 0.80f, longArrayOf(goldHi, gold))), W * 0.7f))
        text("ISRAEL TIME", W / 2, ch * 0.83f, t(24 * u, Col.alpha(gold, 0.85f), spacing = 0.45f, fam = Fam.SERIF))
        infoLine(ch * 0.89f, Col.alpha(0xFFFFFFFF, 0.6f))
    }

    // ================================ 8. broadcast ===================================================================

    private fun broadcast(c: Ctx) = with(c) {
        g.rect(0f, 0f, W, H, P(grad = vGrad(Col.mix(p.bg, p.mine, 0.12f), p.bg, 0xFF000000)))
        var x = -H
        while (x < W) { g.poly(floatArrayOf(x, H, x + 60 * u, H, x + 60 * u + H * 0.7f, H * 0.3f, x + H * 0.7f, H * 0.3f), P(0x0BFFFFFF)); x += 150 * u }

        g.roundRect(0f, ch * 0.055f, W * 0.44f, ch * 0.065f, 0f, P(p.accent))
        text(s.label.uppercase(), W * 0.04f, ch * 0.0875f, t(34 * u, p.onAccent, italic = true, align = TAlign.LEFT, spacing = 0.12f), W * 0.38f)
        if (s.showDate) text(d.dateText, W - 40 * u, ch * 0.0875f, t(32 * u, p.dim, align = TAlign.RIGHT, spacing = 0.12f), W * 0.5f)

        val top = ch * 0.19f; val bot = ch * 0.60f
        g.poly(floatArrayOf(0f, top, W * 0.535f, top, W * 0.455f, bot, 0f, bot), P(grad = Grad(0f, 0f, W * 0.5f, 0f, longArrayOf(Col.darken(p.opp, 0.35f), p.opp))))
        g.poly(floatArrayOf(W * 0.545f, top, W, top, W, bot, W * 0.465f, bot), P(grad = Grad(W * 0.5f, 0f, W, 0f, longArrayOf(p.mine, Col.darken(p.mine, 0.35f)))))
        g.poly(floatArrayOf(0f, bot, W * 0.455f, bot, W * 0.452f, bot + 10 * u, 0f, bot + 10 * u), P(0xFFFFFFFF))
        g.poly(floatArrayOf(W * 0.465f, bot, W, bot, W, bot + 10 * u, W * 0.462f, bot + 10 * u), P(0xFFFFFFFF))

        val ly = (top + bot) / 2 - 18 * u; val size = W * 0.31f
        logo(d.opp, W * 0.235f, ly, size); logo(d.mine, W * 0.765f, ly, size)
        name(d.opp)?.let { text(it, W * 0.235f, bot - 42 * u, t(44 * u, 0xFFFFFFFF, italic = true, spacing = 0.04f, shadow = 4 * u), W * 0.42f) }
        name(d.mine)?.let { text(it, W * 0.765f, bot - 42 * u, t(44 * u, 0xFFFFFFFF, italic = true, spacing = 0.04f, shadow = 4 * u), W * 0.42f) }

        // time box between the two blocks
        val bw = W * 0.34f; val bh = ch * 0.17f; val by = bot + ch * 0.06f
        g.poly(floatArrayOf(W / 2 - bw / 2 + 22 * u, by, W / 2 + bw / 2 + 22 * u, by, W / 2 + bw / 2 - 22 * u, by + bh, W / 2 - bw / 2 - 22 * u, by + bh), P(0xFFFFFFFF))
        text(d.timeText, W / 2, by + bh * 0.43f, t(bh * 0.6f, 0xFF0B1018, italic = true), bw * 0.8f)
        text("ISRAEL TIME", W / 2, by + bh * 0.82f, t(bh * 0.14f, 0xFF4B5563, spacing = 0.3f), bw * 0.8f)
        g.circle(W / 2, (top + bot) / 2 - 18 * u, 56 * u, P(0xFF0B1018)); g.circle(W / 2, (top + bot) / 2 - 18 * u, 56 * u, P(0xFFFFFFFF, stroke = 5 * u))
        text(s.vsText, W / 2, (top + bot) / 2 - 18 * u, t(40 * u, 0xFFFFFFFF, italic = true), 90 * u)
        record(d.opp)?.let { text(it, W * 0.235f, by + bh * 0.4f, t(34 * u, p.dim, bold = false), W * 0.3f) }
        record(d.mine)?.let { text(it, W * 0.765f, by + bh * 0.4f, t(34 * u, p.dim, bold = false), W * 0.3f) }
        infoLine(ch * 0.92f)
    }
}
