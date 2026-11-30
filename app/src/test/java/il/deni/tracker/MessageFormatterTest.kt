package il.deni.tracker

import il.deni.tracker.domain.*
import org.junit.Assert.assertEquals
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
            " _1 חסימה_",
            " _9/21 מהשדה - 42.9%_",
            " _0/6 מהשלוש - 0%_",
            " _8/9 מהקו - 88.9%_",
            " _5 איבודים_",
            " _פלוס/מינוס 24+_",
            " _מאזן פורטלנד: 12$R-${R}8_",
        ).joinToString("\n")
        assertEquals(expected, msg(deni()))
    }

    @Test
    fun hebrewNamesFromMappingFile() {
        assertEquals("פורטלנד", TeamNames.he("POR"))
        assertEquals("גולדן סטייט", TeamNames.he("GS")) // ESPN alias
        assertEquals("הלייקרס", TeamNames.he("LAL"))
        assertEquals("הקליפרס", TeamNames.he("LAC"))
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
        assertEquals(" _מאזן פורטלנד: 12$R-${R}9_", lines.last())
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
        assertEquals(listOf(" _12 דקות_", " _0 נקודות_", " _מאזן פורטלנד: 12$R-${R}8_"), body)
    }

    // ---- singular forms ---------------------------------------------------------------------
    @Test
    fun singularForms() {
        val m = msg(deni(min = 1, pts = 1, reb = 1, ast = 1, stl = 1, blk = 1, tov = 1, fgm = 0, fga = 0, tpm = 0,
            tpa = 0, ftm = 1, fta = 1, pm = 1))
        val body = m.split("\n").drop(4)
        assertEquals(
            listOf(" _1 דקה_", " _1 נקודה_", " _1 ריבאונד_", " _1 אסיסט_", " _1 חטיפה_", " _1 חסימה_",
                " _1/1 מהקו - 100%_", " _1 איבוד_", " _פלוס/מינוס 1+_", " _מאזן פורטלנד: 12$R-${R}8_"),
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
        // equal to the season high but below career high -> no mark
        assertEquals(true, m.contains(" _9 אסיסטים_"))
        assertEquals(true, m.contains(" _3 חטיפות_"))
        assertEquals(true, m.contains(" _1 חסימה_"))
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
