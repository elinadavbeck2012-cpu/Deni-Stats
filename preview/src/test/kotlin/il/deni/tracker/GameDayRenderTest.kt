package il.deni.tracker

import il.deni.tracker.gameday.*
import il.deni.tracker.gameday.gfx.Img
import il.deni.tracker.news.ImageStyle
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.awt.Color
import java.awt.RenderingHints
import java.awt.image.BufferedImage
import java.io.File
import javax.imageio.ImageIO

class GameDayRenderTest {
    /** A stand-in "logo" so the layout can be judged (real logos come from ESPN on the phone). */
    private fun fakeLogo(c1: Int, c2: Int, text: String): Img {
        val s = 500
        val bi = BufferedImage(s, s, BufferedImage.TYPE_INT_ARGB)
        val g = bi.createGraphics()
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON)
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON)
        g.color = Color(c1); g.fillOval(20, 20, s - 40, s - 40)
        g.color = Color(c2); g.stroke = java.awt.BasicStroke(26f); g.drawOval(45, 45, s - 90, s - 90)
        g.color = Color.WHITE; g.font = java.awt.Font("SansSerif", java.awt.Font.BOLD, 150)
        val fm = g.fontMetrics; g.drawString(text, (s - fm.stringWidth(text)) / 2, s / 2 + fm.ascent / 2 - 10)
        g.dispose()
        return Img(s, s, bi)
    }

    private fun data(withLogos: Boolean = true, stage: String? = null, records: Boolean = true) = GameDayData(
        mine = TeamColors.team("POR", "פורטלנד", if (records) "14-6" else null, if (withLogos) fakeLogo(0xE03A3E, 0x111111, "POR") else null),
        opp = TeamColors.team("GSW", "גולדן סטייט", if (records) "10-9" else null, if (withLogos) fakeLogo(0x1D428A, 0xFFC72C, "GSW") else null),
        timeText = "05:00", dateText = "WED · DEC 3", venue = "Moda Center", stageText = stage, home = true,
    )

    private fun render(s: GameDayStyle, d: GameDayData = data()): BufferedImage {
        val g = Java2dGfx(s.canvas.w, s.canvas.h)
        GameDayTemplates.render(g, d, s, ImageStyle())
        return g.image
    }

    @Test fun everyTemplateRendersOnEveryCanvasWithoutErrors() {
        assertEquals(8, GameDayTemplates.all.size)
        for (t in GameDayTemplates.all) for (c in CanvasSize.entries) {
            val img = render(t.defaults.copy(canvas = c))
            assertEquals(c.w, img.width); assertEquals(c.h, img.height)
            // not blank: something was drawn near the centre
            val px = img.getRGB(img.width / 2, img.height / 2)
            assertTrue("${t.id} blank", (px ushr 24) > 0)
        }
    }

    @Test fun optionsDoNotBreakAnyTemplate() {
        for (t in GameDayTemplates.all) {
            val s = t.defaults.copy(showDate = false, showVenue = false, showRecords = false, showStage = false, nameLang = NameLang.NONE, showBanner = false)
            render(s, data(withLogos = false, records = false))
            render(t.defaults.copy(nameLang = NameLang.HE, useTeamColors = true), data(stage = "NBA CUP · QUARTERFINALS"))
        }
    }

    /** Writes PNGs for looking at: DENI_OUT_DIR=/some/dir ./gradlew :app:testDebugUnitTest --tests '*GameDayRenderTest*' */
    @Test fun writePreviewPngs() {
        val out = System.getenv("DENI_OUT_DIR"); assumeTrue(out != null)
        for (t in GameDayTemplates.all) ImageIO.write(render(t.defaults), "png", File(out, "gd-${t.id}.png"))
        ImageIO.write(render(GameDayTemplates.byId("classic").defaults.copy(canvas = CanvasSize.STORY)), "png", File(out, "gd-classic-story.png"))
        ImageIO.write(render(GameDayTemplates.byId("broadcast").defaults.copy(canvas = CanvasSize.SQUARE), data(stage = "NBA CUP · QUARTERFINALS")), "png", File(out, "gd-broadcast-square.png"))
        ImageIO.write(render(GameDayTemplates.byId("neon").defaults.copy(useTeamColors = true, nameLang = NameLang.HE)), "png", File(out, "gd-neon-he.png"))
    }
}

class TradeRenderTest {
    private fun headshot(shirt: Int): Img {
        // stand-in for ESPN's transparent 350x254 upper-body cut-out
        val w = 350; val h = 254
        val bi = BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB)
        val g = bi.createGraphics(); g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON)
        g.color = Color(0xC68642); g.fillOval(125, 12, 100, 120)              // head
        g.color = Color(shirt); g.fillRoundRect(55, 125, 240, 129, 90, 90)    // shoulders / jersey
        g.color = Color(0xC68642); g.fillRect(160, 118, 30, 30)               // neck
        g.dispose(); return Img(w, h, bi)
    }

    private fun logo(c1: Int, c2: Int, text: String): Img {
        val s = 300; val bi = BufferedImage(s, s, BufferedImage.TYPE_INT_ARGB); val g = bi.createGraphics()
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON); g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON)
        g.color = Color(c1); g.fillOval(10, 10, s - 20, s - 20); g.color = Color(c2); g.stroke = java.awt.BasicStroke(16f); g.drawOval(28, 28, s - 56, s - 56)
        g.color = Color.WHITE; g.font = java.awt.Font("SansSerif", java.awt.Font.BOLD, 84); val fm = g.fontMetrics; g.drawString(text, (s - fm.stringWidth(text)) / 2, s / 2 + fm.ascent / 2 - 6)
        g.dispose(); return Img(s, s, bi)
    }

    private fun data(photos: Boolean = true): TradeData {
        val (pp, ps) = TeamColors.of("PHX"); val (np, ns) = TeamColors.of("NOP")
        return TradeData(
            right = TradeSide("PHX", "SUNS", "Jalen Green", pp, ps, if (photos) headshot(0xE56020) else null, if (photos) logo(0xE56020.toInt(), 0x1D1160, "PHX") else null),
            left = TradeSide("NOP", "PELICANS", "Dejounte Murray", np, ns, if (photos) headshot(0x0C2340) else null, if (photos) logo(0x0C2340, 0xC8102E, "NOP") else null),
        )
    }

    private fun render(s: TradeStyle, d: TradeData = data()): BufferedImage {
        val g = Java2dGfx(s.canvas.w, s.canvas.h); TradeTemplates.render(g, d, s, ImageStyle()); return g.image
    }

    @Test fun everyPresetAndCanvasRenders() {
        for (p in TradeTemplates.presets) for (c in CanvasSize.entries) assertEquals(c.h, render(p.style.copy(canvas = c)).height)
        render(TradeStyle(showNames = false, showLogos = false, showArrows = false), data(photos = false))
        render(TradeStyle(stripWidth = 14, angle = 30))
    }

    @Test fun writePreviewPngs() {
        val out = System.getenv("DENI_OUT_DIR"); assumeTrue(out != null)
        for (p in TradeTemplates.presets) ImageIO.write(render(p.style), "png", File(out, "trade-${p.id}.png"))
        ImageIO.write(render(TradeStyle(canvas = CanvasSize.STORY)), "png", File(out, "trade-story.png"))
        ImageIO.write(render(TradeStyle(), data(photos = false)), "png", File(out, "trade-nophoto.png"))
    }
}
