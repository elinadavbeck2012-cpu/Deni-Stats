package il.deni.tracker

import il.deni.tracker.domain.*
import org.junit.Assert.*
import org.junit.Test

class MessageFormatterTest {
    private val R = "‏"

    private fun deni(
        min: Int = 37, pts: Int = 26, reb: Int = 7, ast: Int = 7, stl: Int = 2, blk: Int = 1,
        fgm: Int = 9, fga: Int = 21, tpm: Int = 0, tpa: Int = 6, ftm: Int = 8, fta: Int = 9,
        tov: Int = 5, pm: Int? = 24,
    ) = PlayerLine(
        espnId = "4683021", name = "Deni Avdija", teamCode = "POR", minutes = min, pts = pts, reb = reb,
        ast = ast, stl = stl, blk = blk, fgm = fgm, fga = fga, tpm = tpm, tpa = tpa, ftm = ftm, fta = fta,
        tov = tov, plusMinus = pm,
    )

    private fun msg(line: PlayerLine?, ts: Int = 116, os: Int = 94, w: Int? = 12, l: Int? = 8, highs: Highs? = null,
                    team: String = "פורטלנד", opp: String = "גולדן סטייט") =
        MessageFormatter.format(team, opp, ts, os, w, l, line, highs)

    // ---- the exact example from the spec ----------------------------------------------------
    @Test
    fun exactExample_portlandGoldenState() {
        val expected = listOf(
            "פורטלנד - גולדן סטייט",
            "116$R-${R}94",
            "*דני במשחק היום🇮🇱🔥:*",
            "",
            " _37 דקות_",
            " _26 נקודות_",
            " _7 ריבאונדים_",
            " _7 אסיסטים_",
            " _2 חטיפות_",
            " _חסימה_",
            " _9/21 מהשדה - 42.9%_",
            " _0/6 מהשלוש - 0%_",
            " _8/9 מהקו - 88.9%_",
            " _5 איבודים_",
            " _פלוס/מינוס 24+_",
            " _מאזן פורטלנד: 8$R-${R}12_",
        ).joinToString("\n")
        assertEquals(expected, msg(deni()))
    }

    @Test
    fun hebrewNamesFromMappingFile() {
        assertEquals("פורטלנד", TeamNames.he("POR"))
        assertEquals("גולדן סטייט", TeamNames.he("GS")) // ESPN alias
        assertEquals("לייקרס", TeamNames.he("LAL"))
        assertEquals("קליפרס", TeamNames.he("LAC"))
        assertEquals("ספרס", TeamNames.he("SAS")); assertEquals("ספרס", TeamNames.he("SA")) // ESPN alias
        assertEquals("אוקלהומה", TeamNames.he("OKC")); assertEquals("פליקנס", TeamNames.he("NOP"))
        assertEquals("ניקס", TeamNames.he("NYK")); assertEquals("פייסרס", TeamNames.he("IND"))
        assertEquals(30, TeamNames.allCodes().size)
    }

    // ---- loss: his team still first --------------------------------------------------------
    @Test
    fun loss_teamScoreStillFirst() {
        val m = msg(deni(pm = -8), ts = 98, os = 104, w = 12, l = 9)
        val lines = m.split("\n")
        assertEquals("פורטלנד - גולדן סטייט", lines[0])
        assertEquals("98$R-${R}104", lines[1])
        assertEquals(" _פלוס/מינוס 8-_", lines[lines.size - 2])
        assertEquals(" _מאזן פורטלנד: 9$R-${R}12_", lines.last())
    }

    // ---- DNP --------------------------------------------------------------------------------
    @Test
    fun didNotPlay_nullLine() {
        assertEquals("פורטלנד - גולדן סטייט\n116$R-${R}94\n*דני לא שיחק הלילה*", msg(null))
    }

    @Test
    fun didNotPlay_dnpFlagAndAllZero() {
        assertEquals(msg(null), msg(deni().copy(dnp = true)))
        val zero = PlayerLine(name = "Deni Avdija", teamCode = "POR", minutes = 0)
        assertEquals(msg(null), msg(zero))
    }

    // ---- zero stats are hidden --------------------------------------------------------------
    @Test
    fun zeroStatsHidden_butMinutesAndPointsAlwaysShown() {
        val m = msg(deni(min = 12, pts = 0, reb = 0, ast = 0, stl = 0, blk = 0, fgm = 0, fga = 0, tpm = 0, tpa = 0,
            ftm = 0, fta = 0, tov = 0, pm = 0))
        val body = m.split("\n").drop(4)
        assertEquals(listOf(" _12 דקות_", " _0 נקודות_", " _מאזן פורטלנד: 8$R-${R}12_"), body)
    }

    // ---- singular forms ---------------------------------------------------------------------
    @Test
    fun singularForms() {
        val m = msg(deni(min = 1, pts = 1, reb = 1, ast = 1, stl = 1, blk = 1, tov = 1, fgm = 0, fga = 0, tpm = 0,
            tpa = 0, ftm = 1, fta = 1, pm = 1))
        val body = m.split("\n").drop(4)
        assertEquals(
            listOf(" _דקה_", " _נקודה_", " _ריבאונד_", " _אסיסט_", " _חטיפה_", " _חסימה_",
                " _1/1 מהקו - 100%_", " _איבוד_", " _פלוס/מינוס 1+_", " _מאזן פורטלנד: 8$R-${R}12_"),
            body)
    }

    // ---- shooting lines ---------------------------------------------------------------------
    @Test
    fun zeroThreePointAttempts_lineHidden_andZeroOfSixShown() {
        val hidden = msg(deni(tpm = 0, tpa = 0))
        assertEquals(false, hidden.contains("מהשלוש"))
        val shown = msg(deni(tpm = 0, tpa = 6))
        assertEquals(true, shown.contains(" _0/6 מהשלוש - 0%_"))
    }

    @Test
    fun percentageRounding() {
        assertEquals("100", MessageFormatter.percent(5, 5))
        assertEquals("50", MessageFormatter.percent(1, 2))
        assertEquals("0", MessageFormatter.percent(0, 6))
        assertEquals("42.9", MessageFormatter.percent(9, 21))
        assertEquals("88.9", MessageFormatter.percent(8, 9))
        assertEquals("33.3", MessageFormatter.percent(1, 3))
        assertEquals("66.7", MessageFormatter.percent(2, 3))
        assertEquals("12.5", MessageFormatter.percent(1, 8))
        assertEquals("6.3", MessageFormatter.percent(1, 16)) // 6.25 -> half up
    }

    @Test
    fun negativePlusMinus_signAfterNumber() {
        assertEquals(true, msg(deni(pm = -17)).contains(" _פלוס/מינוס 17-_"))
        assertEquals(true, msg(deni(pm = 3)).contains(" _פלוס/מינוס 3+_"))
        assertEquals(false, msg(deni(pm = 0)).contains("פלוס/מינוס"))
    }

    // ---- career / season highs --------------------------------------------------------------
    private val careerMax = StatMaxes(pts = 41, reb = 15, ast = 13, stl = 5, blk = 4)
    private val seasonMax = StatMaxes(pts = 30, reb = 10, ast = 9, stl = 3, blk = 2)

    @Test
    fun careerHigh() {
        val m = msg(deni(pts = 45), highs = Highs(careerMax, seasonMax, 20))
        assertEquals(true, m.contains(" _45 נקודות (שיא קריירה)_"))
    }

    @Test
    fun careerHighTie() {
        val m = msg(deni(pts = 41), highs = Highs(careerMax, seasonMax, 20))
        assertEquals(true, m.contains(" _41 נקודות (השוואת שיא קריירה)_"))
    }

    @Test
    fun seasonHigh() {
        val m = msg(deni(pts = 31, reb = 11, ast = 9, stl = 3, blk = 1), highs = Highs(careerMax, seasonMax, 20))
        assertEquals(true, m.contains(" _31 נקודות (שיא עונתי)_"))
        assertEquals(true, m.contains(" _11 ריבאונדים (שיא עונתי)_"))
        // equal to the season high but below career high -> "tied the season high" (only from 3 up)
        assertEquals(true, m.contains(" _9 אסיסטים (השווה שיא עונתי)_"))
        assertEquals(true, m.contains(" _3 חטיפות (השווה שיא עונתי)_"))
        assertEquals(true, m.contains(" _חסימה_"))
    }

    @Test
    fun seasonHighNotMarkedInFirstFiveGames_butCareerHighStill() {
        val early = Highs(careerMax, seasonMax, 5)
        val m = msg(deni(pts = 31), highs = early)
        assertEquals(true, m.contains(" _31 נקודות_"))
        val m2 = msg(deni(pts = 45), highs = early)
        assertEquals(true, m2.contains(" _45 נקודות (שיא קריירה)_"))
        val sixth = msg(deni(pts = 31), highs = Highs(careerMax, seasonMax, 6))
        assertEquals(true, sixth.contains(" _31 נקודות (שיא עונתי)_"))
    }

    @Test
    fun careerHighBeatsSeasonHigh_onlyOneSuffix() {
        val m = msg(deni(pts = 45), highs = Highs(careerMax, seasonMax, 20))
        assertEquals(false, m.contains("שיא עונתי"))
    }

    @Test
    fun highsApplyToRebAstStlBlk() {
        val m = msg(deni(pts = 10, reb = 16, ast = 13, stl = 6, blk = 4), highs = Highs(careerMax, seasonMax, 20))
        assertEquals(true, m.contains(" _16 ריבאונדים (שיא קריירה)_"))
        assertEquals(true, m.contains(" _13 אסיסטים (השוואת שיא קריירה)_"))
        assertEquals(true, m.contains(" _6 חטיפות (שיא קריירה)_"))
        assertEquals(true, m.contains(" _4 חסימות (השוואת שיא קריירה)_"))
    }

    @Test
    fun noHighsContext_noMarks() {
        assertEquals(false, msg(deni(pts = 99)).contains("שיא"))
    }

    @Test
    fun recordLineOmittedIfUnknown() {
        assertEquals(false, msg(deni(), w = null, l = null).contains("מאזן"))
    }
}

class MessageStyleTest {
    private val R = "‏"
    private val line = PlayerLine(espnId = "1", name = "Deni Avdija", teamCode = "POR", minutes = 37, pts = 26, reb = 7, ast = 7, stl = 2, blk = 1,
        fgm = 9, fga = 21, tpm = 0, tpa = 6, ftm = 8, fta = 9, tov = 5, plusMinus = -4)
    private fun msg(style: MessageStyle, l: PlayerLine? = line, highs: Highs? = null) =
        MessageFormatter.format("פורטלנד", "גולדן סטייט", 116, 94, 12, 8, l, highs, style)

    @Test fun classicIsTheDefaultAndUnchanged() {
        assertEquals(MessageFormatter.format("פורטלנד", "גולדן סטייט", 116, 94, 12, 8, line), msg(MessageStyle.CLASSIC))
        assertEquals("classic", MessageStyles.all.first().id)
        assertEquals(MessageStyle.CLASSIC, MessageStyles.all.first().style)
    }

    @Test fun everyPresetKeepsNumbersRulesAndRlm() {
        assertTrue(MessageStyles.all.size >= 12)
        assertEquals(MessageStyles.all.size, MessageStyles.all.map { it.id }.toSet().size)
        for (p in MessageStyles.all) {
            val m = msg(p.style)
            assertTrue("${p.id} score", m.contains("116$R-${R}94"))
            assertTrue("${p.id} team line", m.startsWith("פורטלנד - גולדן סטייט\n"))
            assertTrue("${p.id} 26", m.contains("26 נקודות"))
            assertTrue("${p.id} 9/21", m.contains("9/21 מהשדה - 42.9%"))
            assertTrue("${p.id} record flipped", m.contains("מאזן פורטלנד: 8$R-${R}12"))
            assertTrue("${p.id} pm", m.contains("פלוס/מינוס 4-"))
            assertTrue("${p.id} singular", m.contains("חסימה") && !m.contains("1 חסימה"))
            val dnp = msg(p.style, null)
            assertTrue("${p.id} dnp", dnp.startsWith("פורטלנד - גולדן סטייט\n116$R-${R}94\n") && !dnp.contains("נקודות"))
        }
    }

    @Test fun compactGroupsStatsIntoFewLines() {
        val lines = msg(MessageStyles.byId("compact")!!.style).split("\n")
        assertEquals(" _37 דקות · 26 נקודות · 7 ריבאונדים · 7 אסיסטים · 2 חטיפות · חסימה_", lines[4])
        assertEquals(" _9/21 מהשדה - 42.9% · 0/6 מהשלוש - 0% · 8/9 מהקו - 88.9%_", lines[5])
        assertEquals(8, lines.size)
    }

    @Test fun monoUsesCodeFence() {
        val m = msg(MessageStyles.byId("mono")!!.style)
        assertTrue(m.contains("\n```\n37 דקות\n26 נקודות"))
        assertTrue(m.endsWith("\n```"))
    }

    @Test fun emojiAndMarksToggle() {
        val e = msg(MessageStyles.byId("emoji")!!.style)
        assertTrue(e.contains(" _🏀 26 נקודות_")); assertTrue(e.contains(" _📉 פלוס/מינוס 4-_"))
        val highs = Highs(StatMaxes(43, 20, 14, 4, 4), StatMaxes(25, 9, 9, 3, 2), 19)
        assertTrue(msg(MessageStyle.CLASSIC, highs = highs).contains("26 נקודות (שיא עונתי)"))
        assertFalse(msg(MessageStyle.CLASSIC.copy(showMarks = false), highs = highs).contains("שיא"))
        assertFalse(msg(MessageStyle.CLASSIC.copy(showRecord = false)).contains("מאזן"))
    }

    @Test fun customHeaderAndFrames() {
        val m = msg(MessageStyle.CLASSIC.copy(headerText = "דני!", frameTop = "====", frameBottom = "----"))
        val l = m.split("\n")
        assertEquals("====", l[2]); assertEquals("*דני!*", l[3]); assertEquals("----", l.last())
    }
}

class DoubleDoubleTest {
    private fun deni(pts: Int = 26, reb: Int = 7, ast: Int = 7, stl: Int = 2, blk: Int = 1) = PlayerLine(
        espnId = "4683021", name = "Deni Avdija", teamCode = "POR", minutes = 37, pts = pts, reb = reb, ast = ast, stl = stl, blk = blk,
        fgm = 9, fga = 21, tpm = 0, tpa = 6, ftm = 8, fta = 9, tov = 5, plusMinus = 24,
    )
    private fun msg(l: PlayerLine) = MessageFormatter.format("פורטלנד", "גולדן סטייט", 116, 94, 12, 8, l)

    @Test fun doubleDoubleAndTripleDoubleLineUnderHeader() {
        val dd = deni(pts = 26, reb = 11, ast = 7)
        val l = msg(dd).split("\n")
        assertEquals("*דני במשחק היום🇮🇱🔥:*", l[2]); assertEquals("*דאבל דאבל*", l[3]); assertEquals("", l[4]); assertEquals(" _37 דקות_", l[5])
        assertEquals("*טריפל דאבל*", msg(deni(pts = 26, reb = 11, ast = 10)).split("\n")[3])
        // 10 exactly counts; 9 does not
        assertEquals("*דאבל דאבל*", msg(deni(pts = 10, reb = 9, ast = 10)).split("\n")[3])
        assertEquals("", msg(deni(pts = 26, reb = 9, ast = 9)).split("\n")[3])
        // double-double through steals/blocks too
        assertEquals("*דאבל דאבל*", msg(deni(pts = 20, reb = 3, ast = 2, stl = 10)).split("\n")[3])
        assertEquals("*קוואדרופל דאבל*", msg(deni(pts = 12, reb = 12, ast = 12, stl = 12, blk = 1)).split("\n")[3])
    }

    @Test fun doubleLineCanBeSwitchedOffAndIsHiddenWhenNotApplicable() {
        val off = MessageFormatter.format("פורטלנד", "גולדן סטייט", 116, 94, 12, 8, deni(pts = 26, reb = 11, ast = 7), null, MessageStyle.CLASSIC.copy(showDoubles = false))
        assertFalse(off.contains("דאבל"))
        assertFalse(msg(deni()).contains("דאבל")) // the spec example (26/7/7) is unchanged
    }
}
