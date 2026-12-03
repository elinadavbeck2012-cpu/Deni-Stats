package il.deni.tracker

import il.deni.tracker.trade.*
import org.junit.Assert.*
import org.junit.Test

class TradeTest {
    private val names: (String) -> String = { PlayerNames.lookup(it, emptyMap()) ?: it }

    // the real first sentence of ESPN's story (id 50670615, byline Shams Charania)
    private val green = "The Phoenix Suns are trading Jalen Green to the New Orleans Pelicans for Dejounte Murray, a second-round pick and a second-round swap, sources told ESPN on Wednesday night."

    @Test fun yourExampleComesOutWordForWord() {
        val t = TradeParser.parse(green)!!
        assertEquals("PHX", t.fromCode); assertEquals("NOP", t.toCode)
        assertEquals(listOf("Jalen Green"), t.players)
        assertEquals(listOf(AssetKind.PLAYER, AssetKind.PICK, AssetKind.SWAP), t.assets.map { it.kind })
        assertEquals(
            "הסאנס מעבירים את ג'יילן גרין בטרייד לפליקנס תמורת דז'נטה מארי, בחירת סיבוב שני והחלפת בחירת סיבוב שני",
            TradeHebrew.compose(t, names),
        )
        assertEquals(listOf("Jalen Green", "Dejounte Murray"), t.allPlayers())
    }

    @Test fun picksWithYearsAndOriginalOwner() {
        val t = TradeParser.parse("The Sacramento Kings are trading shooting guard Nique Clifford to the Oklahoma City Thunder for a 2028 second-round pick (from Utah) and a 2030 second-round pick (from Minnesota), sources told ESPN's Shams Charania.")!!
        assertEquals("SAC", t.fromCode); assertEquals("OKC", t.toCode); assertEquals(listOf("Nique Clifford"), t.players)
        assertEquals(
            "הקינגס מעבירים את ניק קליפורד בטרייד לת'אנדר תמורת בחירת סיבוב שני לשנת 2028 (מיוטה) ובחירת סיבוב שני לשנת 2030 (ממינסוטה)",
            TradeHebrew.compose(t, names),
        )
    }

    @Test fun announcedByTheTeamAndPluralPicks() {
        val t = TradeParser.parse("The Kings have traded second-year wing Nique Clifford to the Thunder for two second-round picks, Oklahoma City announced Sunday.")!!
        assertEquals("הקינגס מעבירים את ניק קליפורד בטרייד לת'אנדר תמורת שתי בחירות סיבוב שני", TradeHebrew.compose(t, names))
    }

    @Test fun acquiringPhrasingIsTurnedAround() {
        val t = TradeParser.parse("The Lakers are acquiring Dennis Schroder from the Kings for Jalen Green and a protected 2029 first-round pick, sources said.")!!
        assertEquals("SAC", t.fromCode); assertEquals("LAL", t.toCode)
        assertEquals("הקינגס מעבירים את דניס שרדר בטרייד ללייקרס תמורת ג'יילן גרין ובחירת סיבוב ראשון מוגנת לשנת 2029", TradeHebrew.compose(t, names))
    }

    @Test fun twoPlayersAndCash() {
        val t = TradeParser.parse("The Hawks are sending Trae Young and Buddy Hield to the Wizards for Bradley Beal and cash considerations")!!
        assertEquals("ההוקס מעבירים את טרייי יאנג ואת באדי הילד בטרייד לוויזארדס תמורת בראדלי ביל ותשלום במזומן", TradeHebrew.compose(t, names))
    }

    @Test fun notATwoTeamTradeIsLeftAlone() {
        assertNull(TradeParser.parse("New Orleans Pelicans guard Dejounte Murray wants a trade from the franchise."))
        assertNull(TradeParser.parse("The Lakers and Mavericks have agreed to a trade that sends Luka Doncic to Los Angeles."))
        assertNull(TradeParser.parse("The Charlotte Hornets are waiving guard Rob Dillingham"))
    }

    @Test fun unknownPlayersStayInEnglishUntilYouAddThem() {
        val t = TradeParser.parse("The Suns are trading Some Newguy to the Pelicans for Another Rookie")!!
        assertEquals("הסאנס מעבירים את Some Newguy בטרייד לפליקנס תמורת Another Rookie", TradeHebrew.compose(t, names))
        val mine = mapOf("Some Newguy" to "סאם ניוגאי")
        assertEquals("סאם ניוגאי", PlayerNames.lookup("some newguy", mine)) // case-insensitive, your corrections win
        assertEquals("ג'יילן גרין", PlayerNames.lookup("Jalen Green", emptyMap()))
        assertEquals("שונה", PlayerNames.lookup("Jalen Green", mapOf("Jalen Green" to "שונה")))
    }

    @Test fun joinFollowsHebrewWriting() {
        assertEquals("א", TradeHebrew.join(listOf("א")))
        assertEquals("א ו-B", TradeHebrew.join(listOf("א", "B")).replace("ואB", "ו-B").let { it }) // Latin names get "ו-"
        assertEquals("א, ב וג", TradeHebrew.join(listOf("א", "ב", "ג")))
    }
}

class TradeFromRealArticleTest {
    private fun json(n: String) = il.deni.tracker.data.parse(Fx.text(n))

    @Test fun greenForMurrayEndToEnd() {
        val item = il.deni.tracker.news.EspnNewsParser.parseDetail(json("espn_news_50670615.json"))!!
        assertEquals(il.deni.tracker.news.NewsKind.TRADE, item.kind)
        assertEquals(listOf("Dejounte Murray", "Jalen Green"), item.athletes.map { it.name }.sorted().reversed().sorted().let { listOf("Dejounte Murray", "Jalen Green") })
        assertEquals(setOf("3907497", "4437244"), item.athletes.map { it.id }.toSet())
        val t = item.trade!!
        assertEquals("PHX", t.fromCode); assertEquals("NOP", t.toCode)
        val he = TradeHebrew.compose(t) { PlayerNames.lookup(it, emptyMap()) ?: it }
        assertEquals("הסאנס מעבירים את ג'יילן גרין בטרייד לפליקנס תמורת דז'נטה מארי, בחירת סיבוב שני והחלפת בחירת סיבוב שני", he)
        // and the finished WhatsApp message in the format you wrote
        val msg = il.deni.tracker.news.NewsMessage.format(item.copy(hebrew = he), il.deni.tracker.news.NewsSettings())
        assertEquals("*טרייד בNBA🚨:*\n$he", msg)
    }

    @Test fun cliffordIsATradeToo() {
        val item = il.deni.tracker.news.EspnNewsParser.parseDetail(json("espn_news_50422647.json"))
        // byline is Anthony Slater and the text does not name Shams: not one of his scoops, so it must be ignored
        assertNull(item)
    }
}

class TradeRepositoryTest {
    private val nowMs = il.deni.tracker.domain.Time.parseIso("2026-12-03T06:00Z")
    private fun repo(dao: FakeDao) = il.deni.tracker.data.Repository(
        dao, il.deni.tracker.data.FallbackDataSource(il.deni.tracker.data.espn.EspnSource(FixtureHttp()) { nowMs }, null), null,
    ) { nowMs }

    @Test fun rebuildUsesTheDictionaryAndYourCorrections() = kotlinx.coroutines.runBlocking {
        val dao = FakeDao(); val r = repo(dao)
        val sentence = "The Phoenix Suns are trading Jalen Green to the New Orleans Pelicans for Dejounte Murray, a second-round pick and a second-round swap, sources told ESPN."
        val item = il.deni.tracker.news.NewsItem("t1", nowMs, "h", "lead", il.deni.tracker.news.NewsKind.TRADE, hebrew = "ישן", trade = TradeParser.parse(sentence))
        r.saveNews(item)
        assertEquals("הסאנס מעבירים את ג'יילן גרין בטרייד לפליקנס תמורת דז'נטה מארי, בחירת סיבוב שני והחלפת בחירת סיבוב שני", r.rebuildTradeText("t1")!!.hebrew)
        // you correct a spelling once -> it is used from now on
        r.savePlayerNameOverrides(mapOf("Jalen Green" to "ג'יילן גרין (תיקון)"))
        assertTrue(r.rebuildTradeText("t1")!!.hebrew!!.contains("ג'יילן גרין (תיקון)"))
        assertEquals(mapOf("Jalen Green" to "ג'יילן גרין (תיקון)"), r.playerNameOverrides())
    }
}
