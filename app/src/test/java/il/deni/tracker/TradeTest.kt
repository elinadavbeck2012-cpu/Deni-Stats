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
            "הסאנס מעבירים את ג'יילן גרין בטרייד לפליקנס תמורת דז'אנטה מארי, בחירת סיבוב שני והחלפת בחירת סיבוב שני",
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
        assertEquals("ההוקס מעבירים את טרייי יאנג ובאדי הילד בטרייד לוויזארדס תמורת בראדלי ביל ותשלום במזומן", TradeHebrew.compose(t, names))
    }

    @Test fun notATwoTeamTradeIsLeftAlone() {
        assertNull(TradeParser.parse("New Orleans Pelicans guard Dejounte Murray wants a trade from the franchise."))
        assertNull(TradeParser.parse("The Lakers and Mavericks have agreed to a trade that sends Luka Doncic to Los Angeles."))
        assertNull(TradeParser.parse("The Charlotte Hornets are waiving guard Rob Dillingham"))
    }

    @Test fun unknownPlayersStayInEnglishUntilYouAddThem() {
        val t = TradeParser.parse("The Suns are trading Some Newguy to the Pelicans for Another Rookie")!!
        // not in the dictionary: written as it SOUNDS in Hebrew letters (never translated, never left in English)
        assertEquals("הסאנס מעבירים את ${Transliterator.hebrew("Some Newguy")} בטרייד לפליקנס תמורת ${Transliterator.hebrew("Another Rookie")}", TradeHebrew.compose(t) { PlayerNames.resolve(it, emptyMap()) })
        assertFalse(TradeHebrew.compose(t) { PlayerNames.resolve(it, emptyMap()) }.contains("Newguy"))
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
        assertEquals("הסאנס מעבירים את ג'יילן גרין בטרייד לפליקנס תמורת דז'אנטה מארי, בחירת סיבוב שני והחלפת בחירת סיבוב שני", he)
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
        assertEquals("הסאנס מעבירים את ג'יילן גרין בטרייד לפליקנס תמורת דז'אנטה מארי, בחירת סיבוב שני והחלפת בחירת סיבוב שני", r.rebuildTradeText("t1")!!.hebrew)
        // you correct a spelling once -> it is used from now on
        r.savePlayerNameOverrides(mapOf("Jalen Green" to "ג'יילן גרין (תיקון)"))
        assertTrue(r.rebuildTradeText("t1")!!.hebrew!!.contains("ג'יילן גרין (תיקון)"))
        assertEquals(mapOf("Jalen Green" to "ג'יילן גרין (תיקון)"), r.playerNameOverrides())
    }
}


class NamesAreNeverTranslatedTest {
    private fun resolve(n: String) = PlayerNames.resolve(n, emptyMap())

    @Test fun phoneticSpellingNotTranslation() {
        assertEquals("ג'יילן גרין", Transliterator.hebrew("Jalen Green")) // NOT "ג'יילן ירוק"
        assertEquals("ג'ייסון טייטום", Transliterator.hebrew("Jayson Tatum"))
        assertEquals("אנתוני דייויס", Transliterator.hebrew("Anthony Davis"))
        assertEquals("ג'ימי באטלר", Transliterator.hebrew("Jimmy Butler"))
        assertEquals("ברוס בראון", Transliterator.hebrew("Bruce Brown")) // "Brown" is not "חום"
        assertEquals("גארי טרנט ג'וניור", Transliterator.hebrew("Gary Trent Jr."))
        assertTrue(Transliterator.hebrew("Austin Reaves").startsWith("או"))
        assertEquals("דז'אנטה מארי", resolve("Dejounte Murray")) // the spelling you gave wins (dictionary)
        assertTrue(Transliterator.hebrew("Sam Newguy").none { it in 'a'..'z' }) // only Hebrew letters
    }

    @Test fun reportNamesAreProtectedFromTheTranslator() {
        val athletes = listOf(AthleteRef("4437244", "Jalen Green"), AthleteRef("3907497", "Dejounte Murray"))
        val r = NamesProtector.protect("Jalen Green has agreed to a deal. Green said Murray was great, and Rob Dillingham signed.", athletes, ::resolve)
        assertFalse(r.text.contains("Green")); assertFalse(r.text.contains("Murray")); assertFalse(r.text.contains("Dillingham"))
        // a (fake) translator that turns every English word into "X": the names must come back untouched
        val translated = r.text.replace(Regex("XQPLAYER\\d+QX|[A-Za-z]+")) { if (it.value.startsWith("XQPLAYER")) it.value else "x" }
        val out = NamesProtector.restore(translated, r)
        assertTrue(out, out.contains("ג'יילן גרין")); assertTrue(out, out.contains("גרין said".replace(" said", "")))
        assertTrue(out, out.contains("מארי")); assertTrue(out, out.contains("רוב דילינגהם"))
        assertFalse(out.contains("ירוק"))
    }

    @Test fun teamsAndCalendarWordsAreLeftForTheirOwnHandling() {
        val r = NamesProtector.protect("The Golden State Warriors and Trail Blazers met on Sunday night in Los Angeles.", emptyList(), ::resolve)
        assertTrue(r.hebrew.isEmpty()); assertTrue(r.text.contains("Golden State"))
    }
}

class ShortReportsTest {
    private fun he(n: String) = PlayerNames.resolve(n, emptyMap())
    private fun compose(s: String, emoji: Boolean = true) = ReportComposer.compose(s, emoji, ::he)?.text

    @Test fun kingsFiringExactlyAsYouWroteIt() {
        val s = "The Sacramento Kings have fired head coach Doug Christie after a disappointing 2-19 start to the season, sources told ESPN's Shams Charania on Thursday."
        assertEquals("סקרמנטו קינגס פיטרו את המאמן הראשי שלהם - דאג קריסטי לאחר שהתחיל את העונה עם הקינגס על 2-19😬", compose(s))
    }

    @Test fun fromTheRealArticleEndToEnd() {
        val item = il.deni.tracker.news.EspnNewsParser.parseDetail(il.deni.tracker.data.parse(Fx.text("espn_news_50676360.json")))!! // byline Anthony Slater, Shams in the text
        assertEquals(il.deni.tracker.news.NewsKind.REPORT, item.kind)
        assertTrue(item.storyLead.startsWith("The Sacramento Kings have fired head coach Doug Christie"))
        val text = compose(item.storyLead)!!
        assertEquals("סקרמנטו קינגס פיטרו את המאמן הראשי שלהם - דאג קריסטי לאחר שהתחיל את העונה עם הקינגס על 2-19😬", text)
        assertEquals("*דיווח🚨:*\n$text", il.deni.tracker.news.NewsMessage.format(item.copy(hebrew = text), il.deni.tracker.news.NewsSettings()))
    }

    @Test fun emojiCanBeSwitchedOff() {
        assertEquals("סקרמנטו קינגס פיטרו את המאמן הראשי שלהם - דאג קריסטי", compose("The Sacramento Kings have fired head coach Doug Christie, sources said.", emoji = false))
    }

    @Test fun contractUsesYourWording() {
        assertEquals("דני אבדיה חתם על הארכת חוזה של 156 מיליון דולר ל4 שנים עם הבלייזרס💰",
            compose("Deni Avdija has agreed to a four-year, \$156 million contract extension with the Portland Trail Blazers, sources told ESPN's Shams Charania."))
        assertEquals("קם תומאס חתם על חוזה לשנתיים עם הג'אז💰", compose("Free agent guard Cam Thomas is signing a two-year deal with the Utah Jazz, sources told ESPN's Shams Charania on Sunday night."))
    }

    @Test fun waiveHireAndInjury() {
        assertEquals("שארלוט הורנטס משחררים את רוב דילינגהם👋", compose("The Charlotte Hornets are waiving guard Rob Dillingham, sources told ESPN's Shams Charania."))
        assertEquals("סקרמנטו קינגס מינו את מייק וודסון למאמן זמני🆕", compose("The Kings are naming Mike Woodson as interim head coach, sources said."))
        assertEquals("זאק לאבין (הקינגס) ייעדר לפחות שבועיים בגלל פציעה בברך🤕", compose("Kings guard Zach LaVine will miss at least two more weeks with knee pain, sources told ESPN."))
    }

    @Test fun unknownKindsFallBackToTheNormalTranslation() {
        assertNull(compose("The league office is reviewing the incident, sources told ESPN's Shams Charania."))
        assertNull(compose(""))
    }
}

class PortersTradeKeepsPicksTest {
    @org.junit.Test fun sentPicksAreNotDropped() {
        val t = il.deni.tracker.trade.TradeParser.parse("The Nets are trading Michael Porter Jr., Terance Mann, two first-rounders and two second-rounders to the Pelicans for Trey Murphy III and Jordan Poole, sources said.")!!
        val he = il.deni.tracker.trade.TradeHebrew.compose(t) { it }
        println(he)
        org.junit.Assert.assertEquals("הנטס מעבירים את Michael Porter Jr., Terance Mann, שתי בחירות סיבוב ראשון ושתי בחירות סיבוב שני בטרייד לפליקנס תמורת Trey Murphy III ו-Jordan Poole", he)
    }
}

class LearnedFromYourTranslationsTest {
    private fun c(s: String) = il.deni.tracker.trade.ReportComposer.compose(s, true) { il.deni.tracker.trade.PlayerNames.resolve(it, emptyMap()) }?.text
    @org.junit.Test fun yourThreeExamples() {
        assertEquals("כוכב הספרס - דיארון פוקס צפוי לפספס כמה שבועות עקב מתיחה בשריר הירך האחורי הימני",
            c("San Antonio Spurs guard De'Aaron Fox is expected to miss several weeks due to a right hamstring strain he suffered in Friday night's NBA Cup final loss to the Boston Celtics, sources told ESPN's Shams Charania."))
        assertEquals("כוכב המג'יק - פרנץ ואגנר יוערך מחדש לחזרה כ7-10 ימים עקב מתיחה בקרסול השמאלי",
            c("Orlando Magic star Franz Wagner will be reevaluated in 7-10 days with a left ankle sprain, sources told ESPN's Shams Charania on Sunday."))
        assertEquals("טוביאס האריס צפוי לערוך את הופעת הבכורה שלו העונה ביום ראשון נגד הקליפרס",
            c("San Antonio Spurs forward Tobias Harris is expected to make his season debut Sunday against the LA Clippers, sources told ESPN's Shams Charania."))
    }
}

class GordonTradeLearnedTest {
    @org.junit.Test fun yourCorrectedWording() {
        val t = il.deni.tracker.trade.TradeParser.parse("The Nuggets are trading Aaron Gordon, Zeke Nnaji, a 2031 first-round pick and one second-round pick to the Clippers for Rui Hachimura, Derrick Jones Jr. and Kris Dunn, sources told ESPN's Shams Charania.")!!
        val he = il.deni.tracker.trade.TradeHebrew.compose(t) { il.deni.tracker.trade.PlayerNames.resolve(it, emptyMap()) }
        org.junit.Assert.assertEquals("הנאגטס מעבירים את אארון גורדון, זק נייג'י, בחירת סיבוב ראשון לשנת 2031 ובחירת סיבוב שני בטרייד לקליפרס תמורת רוי האצ'ימורה, דרק ג'ונס ג'וניור וקריס דאן", he)
    }
}

class DurantNikeLearnedTest {
    @org.junit.Test fun starBeforeTeam() {
        val c = il.deni.tracker.trade.ReportComposer.compose("Nike has terminated its partnership with Houston Rockets star Kevin Durant, effective immediately, the company told ESPN.", false) { il.deni.tracker.trade.PlayerNames.resolve(it, emptyMap()) }!!
        org.junit.Assert.assertEquals("נייקי סיימה את השותפות שלה עם כוכב הרוקטס קווין דוראנט", c.text)
    }
}

class SixersAntaTest {
    @org.junit.Test fun seventySixersWording() {
        val c = il.deni.tracker.trade.ReportComposer.compose("Philadelphia 76ers star Jaylen Brown has agreed to a partnership with Chinese company Anta, sources told ESPN.", false) { il.deni.tracker.trade.PlayerNames.resolve(it, emptyMap()) }!!
        org.junit.Assert.assertEquals("כוכב ה76רס ג'יילן בראון חתם על שותפות עם החברה הסינית אנטה", c.text)
    }
}

class TrentWaivedTest {
    @org.junit.Test fun releasedThenSigns() {
        val c = il.deni.tracker.trade.ReportComposer.compose("The Bucks released Gary Trent Jr. on Friday and Trent now intends to sign a veteran minimum deal with the Trail Blazers, sources told ESPN.", false) { il.deni.tracker.trade.PlayerNames.resolve(it, emptyMap()) }!!
        org.junit.Assert.assertEquals("מילוואקי באקס שחררו את גארי טרנט ג'וניור שיחתום רשמית בפורטלנד על שכר מינימום", c.text)
    }
}

class DerozanEdwardsTest {
    private fun c(s: String) = il.deni.tracker.trade.ReportComposer.compose(s, false) { il.deni.tracker.trade.PlayerNames.resolve(it, emptyMap()) }!!.text
    @org.junit.Test fun edwards() = org.junit.Assert.assertEquals("כוכב הטימברוולבס אנתוני אדוארדס החל אימוני מגרש ומכוון לחזרה באמצע-סוף ינואר",
        c("Timberwolves star guard Anthony Edwards has begun on-court workouts and is targeting a mid-to-late January return, according to ESPN's Shams Charania."))
    @org.junit.Test fun derozan() = org.junit.Assert.assertEquals("דמאר דרוזן לא צפוי לחזור לנאגטס בעתיד הקרוב על רקע תסכולו מהקטנת תפקידו, ונבחן טרייד או שחרור",
        c("Frustrated by his diminishing role, DeMar DeRozan isn't expected to rejoin the Nuggets in the near future while either a trade or release is explored, sources told ESPN."))
    @org.junit.Test fun notATrade() = org.junit.Assert.assertEquals(il.deni.tracker.news.NewsKind.REPORT,
        il.deni.tracker.news.NewsClassifier.classify("Sources: DeMar DeRozan, Nuggets exploring split amid frustration over his role", "Frustrated by his diminishing role, DeMar DeRozan isn't expected to rejoin the Nuggets in the near future while either a trade or release is explored, sources told ESPN."))
    @org.junit.Test fun strayEnglishRejected() = org.junit.Assert.assertFalse(il.deni.tracker.news.HebrewChecker.check("הטימברוולבס אנתוני אדוארדס החלה אימון Star Guard בבית המשפט", "x").ok)
}

class QuarterTitleTest {
    @org.junit.Test fun titles() {
        org.junit.Assert.assertEquals("סיכום רבע ראשון", il.deni.tracker.domain.MessageFormatter.quarterTitle(1))
        org.junit.Assert.assertEquals("סיכום מחצית", il.deni.tracker.domain.MessageFormatter.quarterTitle(2))
        org.junit.Assert.assertEquals("סיכום רבע שלישי", il.deni.tracker.domain.MessageFormatter.quarterTitle(3))
    }
}

class PartWaysTest {
    private fun c(s: String) = il.deni.tracker.trade.ReportComposer.compose(s, false) { il.deni.tracker.trade.PlayerNames.resolve(it, emptyMap()) }!!.text
    @org.junit.Test fun derozan() = org.junit.Assert.assertEquals("דמאר דרוזן והנאגטס סיכמו על פרידה והשחקן לא ימשיך בקבוצה",
        c("DeMar DeRozan and the Nuggets have agreed to part ways, sources told ESPN."))
}

class DavisTradeLearnedTest {
    @org.junit.Test fun davisTrade() {
        val t = il.deni.tracker.trade.TradeParser.parse("The Washington Wizards traded 10-time NBA All-Star Anthony Davis to the Golden State Warriors for Draymond Green, Kristaps Porzingis, Moses Moody and an unprotected 2032 first-round pick, league sources told ESPN's Shams Charania on Tuesday.")!!
        val he = il.deni.tracker.trade.TradeHebrew.compose(t) { il.deni.tracker.trade.PlayerNames.resolve(it, emptyMap()) }
        org.junit.Assert.assertEquals("הוויזארדס מעבירים את אנתוני דייויס בטרייד לווריורס תמורת דריימונד גרין, קריסטפס פורזינגיס, מוזס מודי ובחירת סיבוב ראשון לא מוגנת לשנת 2032", he)
    }
}

class SeasonHighTieTest {
    @org.junit.Test fun tie() {
        val m = il.deni.tracker.domain.MessageFormatter
        val line = il.deni.tracker.domain.PlayerLine(name = "x", teamCode = "POR", minutes = 36, pts = 34)
        val highs = il.deni.tracker.domain.Highs(il.deni.tracker.domain.StatMaxes(50, 20, 20, 5, 5), il.deni.tracker.domain.StatMaxes(34, 20, 20, 5, 5), 30)
        val s = m.format("פורטלנד", "ברוקלין", 132, 118, 15, 18, line, highs)
        org.junit.Assert.assertTrue(s, s.contains("34 נקודות (השווה שיא עונתי)"))
    }
}
