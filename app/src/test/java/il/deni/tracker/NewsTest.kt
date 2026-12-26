package il.deni.tracker

import il.deni.tracker.news.*
import il.deni.tracker.data.espn.EspnSource
import org.junit.Assert.*
import org.junit.Test
import okhttp3.MediaType.Companion.toMediaTypeOrNull

class NewsClassifierTest {
    private fun k(h: String, lead: String = h) = NewsClassifier.classify(h, lead)

    @Test fun realTradesAreTrades() {
        assertEquals(NewsKind.TRADE, k("Sources: Clippers agree to trade guard Bones Hyland to Thunder", "The Clippers have agreed to trade guard Bones Hyland to the Oklahoma City Thunder for a 2028 second-round pick."))
        assertEquals(NewsKind.TRADE, k("Sources: Lakers acquire Dennis Schroder from Kings"))
        assertEquals(NewsKind.TRADE, k("Sources: Bucks, Knicks agree on trade", "The Milwaukee Bucks and New York Knicks are finalizing a trade that sends Myles Turner to New York."))
        assertEquals(NewsKind.TRADE, k("Sources: Mavericks trading Klay Thompson to Hawks"))
    }

    @Test fun realNonTradesFromEspnBuzzAreReports() {
        // sentences copied from ESPN's NBA buzz page that mention "trade" but are not trades
        assertEquals(NewsKind.REPORT, k("Pelicans' Murray wants trade", "New Orleans Pelicans guard Dejounte Murray wants a trade from the franchise, and his agent, Klutch Sports CEO Rich Paul, and team officials have started working on a resolution."))
        assertEquals(NewsKind.REPORT, k("Sources: Warriors exploring trades for Porzingis", "The Golden State Warriors have begun the process of looking for trades for center Kristaps Porzingis."))
        assertEquals(NewsKind.REPORT, k("Sources: Hornets waive Dillingham", "The Charlotte Hornets are waiving guard Rob Dillingham. Dillingham was traded from the Chicago Bulls on Saturday for Buddy Hield and cash."))
        assertEquals(NewsKind.REPORT, k("Sources: Cam Thomas signing with Jazz", "Free agent guard Cam Thomas is signing a two-year deal with the Utah Jazz."))
        assertEquals(NewsKind.REPORT, k("Sources: Wizards fire Keefe", "The Washington Wizards have fired coach Brian Keefe."))
        assertEquals(NewsKind.REPORT, k("Sources: Deni Avdija signs", "Deni Avdija has agreed to a four-year, $156 million contract extension with the Portland Trail Blazers."))
    }
}

class NewsGlossaryTest {
    @Test fun protectsTeamsAndDeniThenRestoresHebrew() {
        val p = NewsGlossary.protect("Deni Avdija has agreed to a four-year, \$156 million extension with the Portland Trail Blazers")
        assertTrue(p.deni); assertTrue("POR" in p.teams)
        assertFalse(p.text.contains("Portland")); assertFalse(p.text.contains("Avdija"))
        // pretend the translator kept our tokens and wrote Hebrew around them
        val translated = p.text.replace("XQDENIQX has agreed to a four-year, \$156 million extension with the", "XQDENIQX חתם על הארכה של 156 מיליון דולר ל4 שנים עם")
        val out = NewsGlossary.restore(translated)
        assertTrue(out, out.contains("דני אבדיה"))
        assertTrue(out, out.endsWith("עם הבלייזרס"))
    }

    @Test fun longestTeamNameWinsAndLosAngelesIsNotGuessed() {
        val p = NewsGlossary.protect("The Los Angeles Lakers beat Golden State Warriors and the LA Clippers")
        assertTrue(p.teams.containsAll(setOf("LAL", "GSW", "LAC")))
    }

    @Test fun hebrewPrefixesAttachCorrectly() {
        assertEquals("הבלייזרס", NewsGlossary.withPrefix("", "בלייזרס"))
        assertEquals("לבלייזרס", NewsGlossary.withPrefix("ל", "בלייזרס"))
        assertEquals("בלייזרס".let { "מה$it" }, NewsGlossary.withPrefix("מ", "בלייזרס"))
        assertEquals("והבלייזרס", NewsGlossary.withPrefix("ו", "בלייזרס"))
        assertEquals("הועבר לדני אבדיה", NewsGlossary.restore("הועבר לXQDENIQX"))
    }

    @Test fun nicknamesFileHasAll30Teams() {
        assertEquals(30, NewsGlossary.nicknamesHe.size)
        assertEquals(30, NewsGlossary.english.size)
        assertEquals(NewsGlossary.english.keys, NewsGlossary.nicknamesHe.keys)
    }
}

class NewsMessageTemplateTest {
    private val item = NewsItem("1", il.deni.tracker.domain.Time.parseIso("2026-12-01T20:30Z"), "h", "English lead.", NewsKind.TRADE, "הלייקרס והמאבריקס הסכימו על טרייד", teamCodes = listOf("LAL", "DAL"))

    @Test fun defaultTemplateIsUnchanged() {
        assertEquals("*טרייד בNBA🚨:*\nהלייקרס והמאבריקס הסכימו על טרייד", NewsMessage.format(item, NewsSettings()))
    }

    @Test fun yourOwnStructureWithPlaceholders() {
        val s = NewsSettings(tradeTemplate = "🔥 *{כותרת}* 🔥\n{קבוצות}\n{טקסט}\n⏰ {שעה}")
        val m = NewsMessage.format(item, s).split("\n")
        assertEquals("🔥 *טרייד בNBA🚨:* 🔥", m[0]); assertEquals("לייקרס ודאלאס", m[1])
        assertEquals("הלייקרס והמאבריקס הסכימו על טרייד", m[2]); assertEquals("⏰ 22:30", m[3]) // 20:30 UTC = 22:30 Israel
        // report and trade have separate structures
        assertEquals("*דיווח🚨:*\nx", NewsMessage.format(item.copy(kind = NewsKind.REPORT, hebrew = "x"), s.copy(reportTemplate = DEFAULT_MESSAGE_TEMPLATE)))
        assertEquals("EN: English lead.", NewsMessage.format(item, NewsSettings(tradeTemplate = "EN: {אנגלית}")))
    }

    @Test fun aMessageYouWroteYourselfAlwaysWins() {
        val mine = item.copy(customMessage = "טקסט שכתבתי בעצמי")
        assertEquals("טקסט שכתבתי בעצמי", NewsMessage.format(mine, NewsSettings()))
        assertTrue(NewsMessage.formatAuto(mine, NewsSettings()).startsWith("*טרייד בNBA🚨:*")) // auto text still available for "restore"
        assertEquals(NewsMessage.formatAuto(item, NewsSettings()), NewsMessage.format(item.copy(customMessage = "  "), NewsSettings())) // blank = no override
    }
}

class NewsMessageTest {
    private val s = NewsSettings()
    private fun item(kind: NewsKind, he: String?) = NewsItem("1", 0, "h", "English lead.", kind, he)

    @Test fun reportFormatMatchesTheSpec() {
        assertEquals("*דיווח🚨:*\nדני אבדיה חתם על חוזה של 156 מיליון דולר ל4 שנים עם הבלייזרס",
            NewsMessage.format(item(NewsKind.REPORT, "דני אבדיה חתם על חוזה של 156 מיליון דולר ל4 שנים עם הבלייזרס"), s))
    }
    @Test fun tradeFormat() {
        assertEquals("*טרייד בNBA🚨:*\nהקליפרס שלחו את X לת'אנדר", NewsMessage.format(item(NewsKind.TRADE, "הקליפרס שלחו את X לת'אנדר"), s))
    }
    @Test fun untranslatedFallsBackToEnglishAndEnglishCanBeAppended() {
        assertEquals("*דיווח🚨:*\nEnglish lead.", NewsMessage.format(item(NewsKind.REPORT, null), s))
        assertEquals("*דיווח🚨:*\nשלום\n\nEnglish lead.", NewsMessage.format(item(NewsKind.REPORT, "שלום"), s.copy(includeEnglish = true)))
    }
}

class EspnNewsParserTest {
    private fun json(n: String) = il.deni.tracker.data.parse(Fx.text(n))

    @Test fun feedKeepsOnlyHeadlineNewsAsCandidates() {
        val feed = EspnNewsParser.parseFeed(json("espn_news_feed.json"))
        assertEquals(50, feed.size)
        val c = feed.filter(EspnNewsParser::isCandidate)
        assertTrue(c.size in 5..20); assertTrue(c.all { it.type == "HeadlineNews" })
    }

    @Test fun realShamsReportIsRecognisedAndCleaned() {
        val item = EspnNewsParser.parseDetail(json("espn_news_50649672.json"))!!
        assertEquals("50649672", item.id)
        assertEquals(NewsKind.REPORT, item.kind)
        assertTrue(item.lead.startsWith("Luka Doncic urged the NBA league office"))
        assertTrue(item.imageUrl!!.contains("espncdn.com/photo"))
        assertTrue(item.link!!.contains("espn.com/nba/story"))
        assertFalse(item.mentionsDeni)
        assertTrue("LAL" in item.teamCodes || "SAS" in item.teamCodes)
    }

    @Test fun anotherRealShamsScoopWithNoByline() {
        val item = EspnNewsParser.parseDetail(json("espn_news_50648045.json"))!! // byline is null, Shams only in the text
        assertTrue(item.headline.startsWith("Sources: Wizards pres."))
    }

    @Test fun apReportsAreNotShams() {
        assertNull(EspnNewsParser.parseDetail(json("espn_news_50650920.json"))) // Associated Press item
    }

    @Test fun attributionIsStrippedFromLead() {
        assertEquals("The Wizards have fired coach Brian Keefe.", EspnNewsParser.cleanLead("h", "The Wizards have fired coach Brian Keefe, sources told ESPN's Shams Charania on Saturday night."))
        assertEquals("Wizards pres. called players soft", EspnNewsParser.cleanLead("Sources: Wizards pres. called players soft", null))
    }

    @Test fun neverUsesVideoThumbnailsAsThePhoto() {
        val onlyMedia = il.deni.tracker.data.parse("""{"headlines":[{"id":"1","type":"HeadlineNews","headline":"Sources: X signs","description":"X signed a deal with the Lakers, sources told ESPN's Shams Charania.","published":"2026-12-01T00:00:00Z","story":"<p>Charania</p>","images":[{"type":"Media","url":"https://example.com/video.jpg"}]}]}""")
        assertNull(EspnNewsParser.parseDetail(onlyMedia)!!.imageUrl) // placeholder background instead of a branded video still
        val real = EspnNewsParser.parseDetail(json("espn_news_50649672.json"))!!
        assertTrue(real.imageUrl!!.contains("/photo/")) // the plain editorial photo
    }

    @Test fun imageUpgradeCandidates() {
        val c = EspnNewsParser.imageCandidates("https://a.espncdn.com/photo/2026/1201/r1753833_600x400_3-2.jpg")
        assertEquals("https://a.espncdn.com/photo/2026/1201/r1753833_1296x729_16-9.jpg", c.first())
        assertEquals("https://a.espncdn.com/photo/2026/1201/r1753833_600x400_3-2.jpg", c.last())
    }
}

class BannerGeometryTest {
    @Test fun bannerIsPlacedAtBottomOrTop() {
        val b = BannerGeometry.box(720, ImageStyle(heightPct = 14))
        assertEquals(100.8f, b.height, 0.01f); assertEquals(720 - 100.8f, b.top, 0.01f)
        val t = BannerGeometry.box(720, ImageStyle(position = BannerPosition.TOP, heightPct = 20))
        assertEquals(0f, t.top); assertEquals(144f, t.height, 0.01f)
        assertEquals(720 * 0.30f, BannerGeometry.box(720, ImageStyle(heightPct = 99)).height, 0.01f) // clamped
    }

    @Test fun textShrinksToFit() {
        // 10 px per size unit: width = size * 10
        assertEquals(60f, BannerGeometry.fitTextSize(100f, 600f) { it * 10 }, 0.01f)
        assertEquals(40f, BannerGeometry.fitTextSize(40f, 600f) { it * 10 }, 0.01f)
    }

    @Test fun cleanupCropsBelowTheRedBlockOfTheRealGraphic() {
        // measured on the real 1638x2048 ESPN graphic: red block rows 1575..1910, logo x 1400..1591, y 50..96
        val (top, bottom) = CleanGeometry.keptRows(2048, ImageStyle())
        assertEquals(0, top); assertTrue("must cut above the red block (row 1575)", bottom < 1575); assertTrue("but keep most of the photo", bottom > 1500)
        assertTrue(1400f / 1638 >= CleanGeometry.LOGO_X0 && 1591f / 1638 <= CleanGeometry.LOGO_X1)
        assertTrue(50f / 2048 >= CleanGeometry.LOGO_Y0 && 96f / 2048 <= CleanGeometry.LOGO_Y1)
    }

    @Test fun defaultTemplateText() {
        assertEquals("DENI AVDIJA|EB", ImageStyle().bannerText)
    }
}

class NewsPollingTest {
    private val nowMs = il.deni.tracker.domain.Time.parseIso("2026-12-01T08:00Z")

    private class NewsHttp : il.deni.tracker.data.Http {
        override suspend fun get(url: String): String = when {
            "/news?limit=50" in url -> Fx.text("espn_news_feed.json")
            "/v1/sports/news/" in url -> {
                val id = url.substringAfterLast('/')
                runCatching { Fx.text("espn_news_$id.json") }.getOrElse { throw il.deni.tracker.data.HttpStatusException(404, url) }
            }
            else -> throw il.deni.tracker.data.HttpStatusException(404, url)
        }
    }

    private class FakeTranslator(var works: Boolean = true) : Translator {
        override suspend fun translate(english: String): String? {
            if (!works) return null
            val filler = listOf("שלום", "בית", "ספר", "גדול", "ירוק", "מהיר", "חדש", "טוב")
            var i = 0
            return "עברית: " + english.replace(Regex("\\b[A-Za-z]{2,}\\b")) { if (it.value.startsWith("XQ") || it.value == "ESPN") it.value else filler[i++ % filler.size] }
        }
        override suspend fun isModelReady() = works
        override suspend fun downloadModel() = works
    }

    private fun repo(dao: FakeDao, tr: Translator) = il.deni.tracker.data.Repository(
        dao, il.deni.tracker.data.FallbackDataSource(il.deni.tracker.data.espn.EspnSource(FixtureHttp()) { nowMs }, null), null,
        EspnNewsSource(NewsHttp()), tr,
    ) { nowMs }

    private suspend fun forgetSeen(dao: FakeDao, id: String) {
        val e = dao.get("news_seen")!!
        dao.put(e.copy(json = e.json.replace("\"$id\",", "").replace(",\"$id\"", "")))
    }

    @org.junit.Test fun firstPollOnlyRecordsBaseline_thenNewShamsReportIsDetectedAndTranslated() = kotlinx.coroutines.runBlocking {
        val dao = FakeDao(); val r = repo(dao, FakeTranslator())
        assertTrue("baseline poll must not notify about old news", r.pollNews().isEmpty())
        assertTrue(r.pollNews().isEmpty()) // nothing new on the second poll either
        forgetSeen(dao, "50649672") // pretend this Shams scoop was published after the last poll
        forgetSeen(dao, "50650920") // and an Associated Press item
        val found = r.pollNews()
        assertEquals(listOf("50649672"), found.map { it.id })
        assertTrue(found[0].hebrew!!, found[0].hebrew!!.startsWith("עברית: לוקה דונצ'יץ' ")) // the name is written as it sounds, never machine-translated
        assertEquals(1, r.newsItems().size)
        assertTrue("already seen now", r.pollNews().isEmpty())
    }

    @org.junit.Test fun untranslatedReportIsStillDeliveredInEnglish() = kotlinx.coroutines.runBlocking {
        val dao = FakeDao(); val r = repo(dao, FakeTranslator(works = false))
        r.pollNews(); forgetSeen(dao, "50649672")
        val item = r.pollNews().single()
        assertNull(item.hebrew)
        assertTrue(NewsMessage.format(item, NewsSettings()).startsWith("*דיווח🚨:*\nLuka Doncic urged"))
        // model arrives later -> retranslate
        val r2 = repo(dao, FakeTranslator(works = true))
        assertNotNull(r2.retranslate("50649672")!!.hebrew)
    }

    @org.junit.Test fun onlyDeniAndTeamFilterSkipsOtherTeamsReports() = kotlinx.coroutines.runBlocking {
        val dao = FakeDao(); val r = repo(dao, FakeTranslator())
        r.ensureIdentity() // Portland
        r.saveNewsSettings(NewsSettings(onlyDeniAndTeam = true))
        r.pollNews(); forgetSeen(dao, "50649672")
        assertTrue("Lakers/Spurs report is not about Deni or Portland", r.pollNews().isEmpty())
    }
}

class GameDayTest {
    private fun game(start: String, home: Boolean = true, stage: il.deni.tracker.domain.Stage = il.deni.tracker.domain.Stage.REGULAR) =
        il.deni.tracker.domain.GameSummary(
            "g1", il.deni.tracker.domain.Time.parseIso(start), il.deni.tracker.domain.GameStatus.SCHEDULED,
            home = il.deni.tracker.domain.Side(il.deni.tracker.domain.TeamRef(if (home) "POR" else "GSW")),
            away = il.deni.tracker.domain.Side(il.deni.tracker.domain.TeamRef(if (home) "GSW" else "POR")), stage = stage,
        )

    @Test fun logoUrlsUseEspnsAbbreviations() {
        assertEquals("https://a.espncdn.com/i/teamlogos/nba/500-dark/por.png", il.deni.tracker.gameday.TeamLogos.candidates("POR")[0])
        assertEquals("https://a.espncdn.com/i/teamlogos/nba/500/gs.png", il.deni.tracker.gameday.TeamLogos.candidates("GSW")[1])
        assertTrue(il.deni.tracker.gameday.TeamLogos.candidates("UTA")[0].endsWith("/utah.png"))
        assertTrue(il.deni.tracker.gameday.TeamLogos.candidates("NOP")[0].endsWith("/no.png"))
    }

    @Test fun messageForAHomeGameInIsraelTime() {
        val m = il.deni.tracker.gameday.GameDayMessage.format(game("2026-12-03T03:00Z"), "POR", il.deni.tracker.gameday.GameDaySettings())
        val l = m.split("\n")
        assertEquals("*גיים דיי🏀🇮🇱:*", l[0]); assertEquals("פורטלנד - גולדן סטייט", l[1])
        assertEquals("🕒 05:00 (שעון ישראל)", l[3]) // 03:00 UTC = 05:00 in Israel (winter, UTC+2)
        assertEquals("🏠 משחק בית", l[4]); assertEquals(5, l.size)
    }

    @Test fun awayGameAndCupStage() {
        val m = il.deni.tracker.gameday.GameDayMessage.format(game("2026-12-06T03:00Z", home = false, stage = il.deni.tracker.domain.Stage.CUP), "POR", il.deni.tracker.gameday.GameDaySettings())
        assertTrue(m.contains("✈️ משחק חוץ")); assertTrue(m.contains("🏆 גביע ה-NBA"))
        assertEquals("פורטלנד נגד גולדן סטייט · 05:00 (שעון ישראל)", il.deni.tracker.gameday.GameDayMessage.notificationText(game("2026-12-06T03:00Z", home = false), "POR"))
    }

    @Test fun defaultsMatchTheRequest() {
        val s = il.deni.tracker.gameday.GameDaySettings()
        assertEquals(6 * 60 + 5, s.leadMinutes) // 6 hours and 5 minutes before the game
        assertEquals("GAME DAY", s.style.label)
        assertEquals(il.deni.tracker.gameday.CanvasSize.PORTRAIT, s.style.canvas)
    }
}

class GameDaySettingsCompatTest {
    @Test fun oldSavedSettingsStillLoadAndNewOnesRoundTrip() {
        // settings saved by the previous version (photo background) must not break after the update
        val old = "{\"enabled\":true,\"leadMinutes\":365,\"messageHeader\":\"x\",\"imageLabel\":\"GAME DAY\",\"useDeniPhoto\":true}"
        val g = il.deni.tracker.data.appJson.decodeFromString<il.deni.tracker.gameday.GameDaySettings>(old)
        assertEquals("x", g.messageHeader); assertEquals("classic", g.style.templateId)
        val edited = g.copy(style = g.style.copy(templateId = "neon", useTeamColors = true))
        val json = il.deni.tracker.data.appJson.encodeToString(il.deni.tracker.gameday.GameDaySettings.serializer(), edited)
        val round = il.deni.tracker.data.appJson.decodeFromString<il.deni.tracker.gameday.GameDaySettings>(json)
        assertEquals("neon", round.style.templateId); assertTrue(round.style.useTeamColors)
    }
}

class GameDayTimingTest {
    private fun t(iso: String) = il.deni.tracker.domain.Time.parseIso(iso)
    private fun israel(ms: Long) = il.deni.tracker.domain.Time.israel(ms).toLocalDateTime().toString()
    private val clock20 = il.deni.tracker.gameday.GameDaySettings(timing = il.deni.tracker.gameday.GameDayTimingMode.CLOCK, clockHour = 20, clockMinute = 0)

    @Test fun hoursBeforeIsUnchanged() {
        val start = t("2026-12-04T03:00Z")
        assertEquals(start - 365 * 60_000L, il.deni.tracker.gameday.GameDayTiming.fireTime(start, il.deni.tracker.gameday.GameDaySettings()))
        assertEquals(start - 90 * 60_000L, il.deni.tracker.gameday.GameDayTiming.fireTime(start, il.deni.tracker.gameday.GameDaySettings(leadMinutes = 90)))
    }

    @Test fun fixedClockTimeIsTheEveningBeforeForANightGame() {
        // 03:00 UTC = 05:00 Israel on the 4th -> 20:00 Israel on the 3rd
        assertEquals("2026-12-03T20:00", israel(il.deni.tracker.gameday.GameDayTiming.fireTime(t("2026-12-04T03:00Z"), clock20)))
    }

    @Test fun fixedClockTimeSameDayWhenTheGameIsLater() {
        // 20:30 Israel -> 20:00 the same day (30 min before)
        assertEquals("2026-12-03T20:00", israel(il.deni.tracker.gameday.GameDayTiming.fireTime(t("2026-12-03T18:30Z"), clock20)))
        // 20:10 Israel is less than 15 min after 20:00 -> the previous day, so it never fires right at tip-off
        assertEquals("2026-12-02T20:00", israel(il.deni.tracker.gameday.GameDayTiming.fireTime(t("2026-12-03T18:10Z"), clock20)))
        // 22:00 game, 20:00 -> same day, two hours before
        assertEquals("2026-12-03T20:00", israel(il.deni.tracker.gameday.GameDayTiming.fireTime(t("2026-12-03T20:00Z"), clock20)))
    }

    @Test fun labels() {
        assertEquals("6 שעות ו-5 דק׳ לפני המשחק", il.deni.tracker.gameday.GameDayTiming.label(il.deni.tracker.gameday.GameDaySettings()))
        assertEquals("בשעה 20:00 (שעון ישראל)", il.deni.tracker.gameday.GameDayTiming.label(clock20))
    }
}

class HebrewCheckerTest {
    private val en = "The Kings fired coach Doug Christie after a 2-19 start."
    @org.junit.Test fun goodSentencePasses() {
        assertTrue(HebrewChecker.check("סקרמנטו קינגס פיטרו את המאמן דאג קריסטי לאחר פתיחה של 2-19", en).ok)
    }
    @org.junit.Test fun leftoverEnglishFails() {
        assertFalse(HebrewChecker.check("הקינגס fired the coach Doug Christie after start 2-19", en).ok)
    }
    @org.junit.Test fun lostNumberFails() {
        val r = HebrewChecker.check("סקרמנטו קינגס פיטרו את המאמן דאג קריסטי לאחר פתיחה גרועה", en)
        assertFalse(r.ok); assertTrue(r.problems.any { "2-19" in it || "2" in it })
    }
    @org.junit.Test fun repeatedWordAndDanglingEndFail() {
        assertFalse(HebrewChecker.check("הקינגס פיטרו פיטרו את המאמן דאג קריסטי 2-19", en).ok)
        assertFalse(HebrewChecker.check("הקינגס פיטרו את המאמן דאג קריסטי לאחר 2-19 של", en).ok)
    }
    @org.junit.Test fun garbledTranslationFallsBackToEnglishInsteadOfNonsense() = kotlinx.coroutines.runBlocking {
        // handled in repository: a translation that fails the check is not published (see NewsTest)
        assertFalse(HebrewChecker.check("עברית: Luka Doncic urged the team to add a star", "Luka Doncic urged the team to add a star").ok)
    }
}

class ClaudeWriterTest {
    private fun client(code: Int, body: String, seen: MutableList<okhttp3.Request>) = okhttp3.OkHttpClient.Builder().addInterceptor { c ->
        seen += c.request()
        okhttp3.Response.Builder().request(c.request()).protocol(okhttp3.Protocol.HTTP_1_1).code(code).message("x")
            .body(okhttp3.ResponseBody.create("application/json".toMediaTypeOrNull(), body)).build()
    }.build()
    private fun mt() = "x"
    private val ok = """{"stop_reason":"end_turn","content":[{"type":"text","text":"\"הקינגס פיטרו את דאג קריסטי לאחר 2-19\""}]}"""

    @Test fun sendsKeyModelAndNamesAndParsesText() = kotlinx.coroutines.runBlocking {
        val seen = ArrayList<okhttp3.Request>()
        val out = ClaudeWriter(client(200, ok, seen)).write("sk-test", "Kings fired Doug Christie", mapOf("Doug Christie" to "דאג קריסטי"))
        assertEquals("הקינגס פיטרו את דאג קריסטי לאחר 2-19", out)
        assertEquals("sk-test", seen[0].header("x-api-key"))
        val b = okio.Buffer().also { seen[0].body!!.writeTo(it) }.readUtf8()
        assertTrue(b.contains("claude-opus-5-5")); assertTrue(b.contains("דאג קריסטי"))
    }
    @Test fun failureOrRefusalGivesNull() = kotlinx.coroutines.runBlocking {
        assertNull(ClaudeWriter(client(401, "{}", ArrayList())).write("bad", "x", emptyMap()))
        assertNull(ClaudeWriter(client(200, """{"stop_reason":"refusal","content":[]}""", ArrayList())).write("k", "x", emptyMap()))
    }
}

class SmartWriterGateTest {
    private class W(val out: String?) : HebrewWriter { var called = 0; override suspend fun write(apiKey: String, english: String, namesHe: Map<String, String>): String? { called++; return out } }
    private class T : Translator { override suspend fun translate(english: String) = "garbled english words only here"; override suspend fun isModelReady() = true; override suspend fun downloadModel() = true }
    private fun item() = NewsItem(id = "1", publishedMs = 1L, headline = "h", lead = "The Lakers are discussing a plan with 3 teams.", kind = NewsKind.REPORT, storyLead = "The Lakers are discussing a plan with 3 teams.")
    private fun repo(dao: il.deni.tracker.FakeDao, w: HebrewWriter?) = il.deni.tracker.data.Repository(
        dao, il.deni.tracker.data.FallbackDataSource(il.deni.tracker.data.espn.EspnSource(il.deni.tracker.FixtureHttp()) { 0L }, null), null, null, T(), w) { 0L }

    @Test fun goodWriterSentenceIsUsed_onlyWithKey() = kotlinx.coroutines.runBlocking {
        val dao = il.deni.tracker.FakeDao(); val w = W("הלייקרס דנים בתוכנית משותפת עם 3 קבוצות")
        val r = repo(dao, w)
        assertNull(r.translateReport(item())); assertEquals(0, w.called) // no key: on-device translation is gated -> English stays
        r.saveNewsSettings(NewsSettings(claudeKey = "k"))
        assertEquals("הלייקרס דנים בתוכנית משותפת עם 3 קבוצות", r.translateReport(item()))
    }
    @Test fun nonsenseFromWriterIsRejected() = kotlinx.coroutines.runBlocking {
        val dao = il.deni.tracker.FakeDao(); val r = repo(dao, W("הלייקרס דנים בתוכנית"))
        r.saveNewsSettings(NewsSettings(claudeKey = "k"))
        assertNull(r.translateReport(item())) // lost the number 3 + too short -> falls back, then the garbled device translation is rejected too
    }
}

class MangledTokenTest {
    @Test fun lowerCasedAndTruncatedTeamTokensAreStillRestored() {
        val out = NewsGlossary.restore("טוביאס האריס צפוי ל-XQTeamsqx ביום ראשון נגד XQTeamLacx", setOf("SAS", "LAC"))
        assertFalse(out, out.contains("XQ", ignoreCase = true))
        assertTrue(out, out.contains("הקליפרס"))
        assertTrue(out, out.contains("הספרס"))
    }
    @Test fun leftoverSystemMarksFailTheCheck() {
        assertFalse(HebrewChecker.check("טוביאס האריס צפוי להפוך את XQTeamsqx הבכורה שלו ביום ראשון", "Tobias Harris debut").ok)
    }
}

class AllStarScheduleTest {
    private fun ms(s: String) = java.time.LocalDateTime.parse(s).atZone(il.deni.tracker.domain.Time.ISRAEL).toInstant().toEpochMilli()
    private val s = il.deni.tracker.allstar.AllStarSettings()
    @Test fun weekdayAt7_saturdayAt19() {
        // Monday 2026-12-21 06:00 -> same day 07:00
        assertEquals(ms("2026-12-21T07:00"), il.deni.tracker.allstar.AllStar.next(s, ms("2026-12-21T06:00"))!!.atMs)
        // Friday 2026-12-25 08:00 -> Saturday 19:00
        val sat = il.deni.tracker.allstar.AllStar.next(s, ms("2026-12-25T08:00"))!!
        assertEquals(ms("2026-12-26T19:00"), sat.atMs)
        // Saturday 19:00 passed -> Sunday 07:00
        assertEquals(ms("2026-12-27T07:00"), il.deni.tracker.allstar.AllStar.next(s, ms("2026-12-26T19:30"))!!.atMs)
    }
    @Test fun tripleDaysAreFlaggedAndVotingEnds() {
        assertTrue(il.deni.tracker.allstar.AllStar.next(s, ms("2026-12-20T12:00"))!!.let { it.triple.not() })
        assertTrue(il.deni.tracker.allstar.AllStar.next(s, ms("2026-12-22T06:00"))!!.triple)
        assertNull(il.deni.tracker.allstar.AllStar.next(s, ms("2027-01-19T08:00")))
        assertNull(il.deni.tracker.allstar.AllStar.next(s.copy(enabled = false), ms("2026-12-21T06:00")))
    }
    @Test fun messageHasTextAndLink() {
        assertEquals("שולחים את דני לאולסטאר - גם היום לא לשכוח להצביע🔥\nhttps://vote.nba.com/?pid=1630166", il.deni.tracker.allstar.AllStar.message(s, false))
        assertTrue(il.deni.tracker.allstar.AllStar.message(s, true).contains("הכפול 3"))
    }
}
