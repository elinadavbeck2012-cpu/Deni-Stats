package il.deni.tracker.trade

import il.deni.tracker.domain.TeamNames
import il.deni.tracker.news.NewsGlossary

/**
 * Short, clear Hebrew for the common kinds of reports, the way you write them, instead of a long
 * word-for-word translation:
 *   סקרמנטו קינגס פיטרו את המאמן הראשי שלהם - דאג קריסטי לאחר שהתחיל את העונה עם הקינגס על 2-19😬
 * Anything it does not recognise returns null and the normal (short) translation is used.
 */
object ReportComposer {
    enum class Kind(val emoji: String) { STATUS(""), FIRE("😬"), SIGN("💰"), WAIVE("👋"), INJURY("🤕"), HIRE("🆕") }
    class Composed(val text: String, val kind: Kind)

    /** "סקרמנטו קינגס" (city + nickname) like you write it; teams you named by nickname only stay as you named them */
    fun fullHe(code: String): String {
        val city = TeamNames.he(code); val nick = NewsGlossary.nicknamesHe[code] ?: return city
        return if (city == nick) nick else "$city $nick"
    }

    private fun nick(code: String) = NewsGlossary.withPrefix("", NewsGlossary.nicknamesHe[code] ?: TeamNames.he(code))

    private fun team(text: String) = NewsGlossary.protect(text).teams.firstOrNull()

    private val roles = listOf(
        "interim head coach" to ("המאמן הזמני" to "למאמן זמני"),
        "head coach" to ("המאמן הראשי" to "למאמן הראשי"),
        "assistant coach" to ("עוזר המאמן" to "לעוזר מאמן"),
        "associate head coach" to ("עוזר המאמן הבכיר" to "לעוזר מאמן בכיר"),
        "general manager" to ("המנהל הכללי" to "למנהל הכללי"),
        "president of basketball operations" to ("נשיא הכדורסל" to "לנשיא הכדורסל"),
        "coach" to ("המאמן הראשי" to "למאמן הראשי"),
    )
    private fun roleOf(s: String) = roles.firstOrNull { s.contains(it.first, true) }?.second


    private fun fire(t: String): String? {
        val m = Regex("""^(?<team>.+?)\s+(?:(?:have|has|are|is|had|will)\s+)?(?:fired|firing|dismissed|parted ways with|parting ways with|part ways with)\s+(?<rest>.+)$""", RegexOption.IGNORE_CASE).find(t) ?: return null
        val code = team(m.groups["team"]!!.value) ?: return null
        val rest = m.groups["rest"]!!.value
        val (roleHe, _) = roleOf(rest) ?: ("המאמן הראשי" to "") // "fired X" with no role: assume the head coach
        val name = TradeParser.names(rest).firstOrNull() ?: return null
        return Pair(code, "$roleHe|$name").let { (c, v) ->
            val (r, n) = v.split("|")
            val rec = Regex("""\b(\d{1,2}-\d{1,2})\b""").find(t)?.groupValues?.get(1)
            "FIRE|${fullHe(c)} פיטרו את $r שלהם - %NAME:$n%" + (rec?.let { " לאחר שהתחיל את העונה עם ${nick(c)} על $it" } ?: "")
        }
    }

    private val numberWords = mapOf("one" to 1, "two" to 2, "three" to 3, "four" to 4, "five" to 5, "six" to 6)

    private fun sign(t: String): String? {
        val m = Regex("""^(?:.*?\b)?(?<name>[A-Z][\p{L}'’.\-]+(?:\s+[A-Z][\p{L}'’.\-]+)+)\s+(?:has\s+|have\s+|is\s+|are\s+|will\s+)?(?:agreed to|agrees to|signed|signing|is signing|re-signed|re-signing|will sign|signs)\s+(?:a|an)\s+(?<body>.+?)\s+(?:with|to stay with|to return to)\s+(?:the\s+)?(?<team>.+)$""").find(t) ?: return null
        val code = team(m.groups["team"]!!.value) ?: return null
        val body = m.groups["body"]!!.value
        val name = TradeParser.names(m.groups["name"]!!.value).firstOrNull() ?: return null
        val years = Regex("""(\w+)-year""", RegexOption.IGNORE_CASE).find(body)?.groupValues?.get(1)?.lowercase()?.let { numberWords[it] ?: it.toIntOrNull() }
        val amt = Regex("""\$\s?([\d.,]+)\s*(million|billion)""", RegexOption.IGNORE_CASE).find(body)
        val kind = when {
            "extension" in body.lowercase() -> "הארכת חוזה"
            "two-way" in body.lowercase() -> "חוזה דו-כיווני"
            else -> "חוזה"
        }
        val money = amt?.let { "של ${it.groupValues[1]} ${if (it.groupValues[2].equals("billion", true)) "מיליארד" else "מיליון"} דולר" }
        val yrs = years?.let { when (it) { 1 -> "לשנה"; 2 -> "לשנתיים"; else -> "ל$it שנים" } }
        return "SIGN|%NAME:$name% חתם על $kind${money?.let { " $it" } ?: ""}${yrs?.let { " $it" } ?: ""} עם ${nick(code)}"
    }

    /** "The Bucks released Gary Trent Jr. on Friday and Trent now intends to sign a veteran minimum deal with the Trail Blazers"
     *  -> "מילוואקי באקס שחררו את גארי טרנט ג'וניור שיחתום רשמית בפורטלנד על שכר מינימום" */
    private fun waiveThenSign(t: String): String? {
        val m = Regex("""^(?<team>.+?)\s+(?:have\s+|has\s+)?(?:released|waived|cut|are waiving|are releasing)\s+(?<rest>.+?)(?:\s+on\s+\w+)?(?:,|\s+and|\s+who)\s+.*?(?:intends? to sign|will sign|expected to sign|plans to sign|to sign|agreed to sign|signing)\s+(?<deal>.*?)\s+with\s+(?:the\s+)?(?<team2>.+)$""", RegexOption.IGNORE_CASE).find(t) ?: return null
        val c1 = team(m.groups["team"]!!.value) ?: return null
        val c2 = team(m.groups["team2"]!!.value) ?: return null
        val name = TradeParser.names(m.groups["rest"]!!.value).firstOrNull() ?: return null
        val minimum = m.groups["deal"]!!.value.contains("minimum", true)
        val deal = if (minimum) " על שכר מינימום" else ""
        return "WAIVE|${fullHe(c1)} שחררו את %NAME:$name% שיחתום רשמית ב${TeamNames.he(c2)}$deal"
    }

    private fun waive(t: String): String? {
        waiveThenSign(t)?.let { return it }
        val m = Regex("""^(?<team>.+?)\s+(?<aux>(?:(?:are|is|have|has|will)\s+)*)(?<v>waiving|waived|releasing|released|cutting|cut|waive|release)\s+(?<rest>.+)$""", RegexOption.IGNORE_CASE).find(t) ?: return null
        val code = team(m.groups["team"]!!.value) ?: return null
        val names = TradeParser.names(m.groups["rest"]!!.value)
        if (names.isEmpty()) return null
        val present = m.groups["v"]!!.value.lowercase().endsWith("ing")
        val who = names.joinToString(" ו") { "את %NAME:$it%" }.replace(" ואת", " ואת")
        return "WAIVE|${fullHe(code)} ${if (present) "משחררים" else "שחררו"} $who"
    }

    private fun hire(t: String): String? {
        val m = Regex("""^(?<team>.+?)\s+(?:(?:are|is|have|has|will)\s+)*(?:hiring|hired|naming|named|promoting|promoted|tapping|tapped|appointing|appointed)\s+(?<rest>.+?)\s+as\s+(?:their\s+|the\s+)?(?<role>.+)$""", RegexOption.IGNORE_CASE).find(t) ?: return null
        val code = team(m.groups["team"]!!.value) ?: return null
        val role = roleOf(m.groups["role"]!!.value) ?: return null
        val name = TradeParser.names(m.groups["rest"]!!.value).firstOrNull() ?: return null
        return "HIRE|${fullHe(code)} מינו את %NAME:$name% ${role.second}"
    }

    private val body = mapOf(
        "ankle" to "קרסול", "knee" to "ברך", "hamstring" to "שריר הירך האחורי", "hip" to "ירך", "back" to "גב", "shoulder" to "כתף",
        "wrist" to "פרק כף היד", "foot" to "כף הרגל", "calf" to "תאומים", "quad" to "ארבע-ראשי", "groin" to "מפשעה", "thumb" to "אגודל",
        "finger" to "אצבע", "hand" to "כף היד", "elbow" to "מרפק", "achilles" to "אכילס", "toe" to "בוהן", "neck" to "צוואר", "eye" to "עין",
    )

    private fun duration(s: String): String? {
        val m = Regex("""(at least |up to |about |around )?(\w+|\d+)(?:-to-\w+|\s+to\s+\w+)?\s+(?:more\s+)?(week|weeks|month|months|day|days|game|games)""", RegexOption.IGNORE_CASE).find(s) ?: return null
        val n = m.groupValues[2].lowercase().let { numberWords[it] ?: it.toIntOrNull() } ?: return null
        val unit = m.groupValues[3].lowercase().removeSuffix("s")
        val core = when (unit) {
            "week" -> if (n == 1) "שבוע" else if (n == 2) "שבועיים" else "$n שבועות"
            "month" -> if (n == 1) "חודש" else if (n == 2) "חודשיים" else "$n חודשים"
            "day" -> if (n == 1) "יום" else if (n == 2) "יומיים" else "$n ימים"
            else -> if (n == 1) "משחק אחד" else "$n משחקים"
        }
        val prefix = when (m.groupValues[1].trim().lowercase()) { "at least" -> "לפחות "; "up to" -> "עד "; "about", "around" -> "כ-"; else -> "" }
        return prefix + core
    }

    private fun injury(t: String): String? {
        val lower = t.lowercase()
        if (!Regex("""\b(miss|out|sidelined|sprain|strain|tear|fracture|injur)""").containsMatchIn(lower)) return null
        if (!Regex("""will miss|expected to miss|will be out|is out|out for|out at least|sidelined|will undergo""").containsMatchIn(lower)) return null
        val name = TradeParser.names(t).firstOrNull() ?: return null
        val dur = duration(t) ?: return null
        val part = body.entries.firstOrNull { lower.contains(it.key) }?.value
        val code = team(t)
        return "INJURY|%NAME:$name%${code?.let { " (${nick(it)})" } ?: ""} ייעדר $dur${part?.let { " בגלל פציעה ב$it" } ?: ""}"
    }


    // ---- injury / return reports in your wording (learned from your translations) ----------------------
    //  כוכב הספרס - דיארון פוקס צפוי לפספס כמה שבועות עקב מתיחה בשריר הירך האחורי הימני
    //  כוכב המג'יק - פרנץ ואגנר יוערך מחדש לחזרה כ7-10 ימים עקב מתיחה בקרסול השמאלי
    //  טוביאס האריס צפוי לערוך את הופעת הבכורה שלו העונה ביום ראשון נגד הקליפרס

    private class Part(val he: String, val feminine: Boolean = false)
    private val parts = mapOf(
        "hamstring" to Part("שריר הירך האחורי"), "ankle" to Part("קרסול"), "knee" to Part("ברך", true), "calf" to Part("שריר התאומים"),
        "groin" to Part("מפשעה", true), "hip" to Part("ירך", true), "back" to Part("גב"), "shoulder" to Part("כתף", true),
        "wrist" to Part("שורש כף היד"), "foot" to Part("כף הרגל", true), "quad" to Part("שריר ארבע-ראשי"), "elbow" to Part("מרפק"),
        "achilles" to Part("גיד אכילס"), "thumb" to Part("אגודל"), "finger" to Part("אצבע", true), "toe" to Part("בוהן", true),
    )
    private val hurt = listOf("strain" to "מתיחה", "sprain" to "מתיחה", "tear" to "קרע", "fracture" to "שבר", "contusion" to "חבלה", "soreness" to "כאבים", "bruise" to "חבלה")

    /** "right hamstring strain" -> "מתיחה בשריר הירך האחורי הימני" */
    private fun hurtPhrase(t: String): String? {
        val lower = t.lowercase()
        val kind = hurt.firstOrNull { Regex("""\b${it.first}""").containsMatchIn(lower) }?.second ?: return null
        val (_, part) = parts.entries.firstOrNull { Regex("""\b${it.key}\b""").containsMatchIn(lower) }?.toPair() ?: return null
        val side = Regex("""\b(left|right)\b""").find(lower)?.groupValues?.get(1)?.let {
            if (it == "right") (if (part.feminine) "הימנית" else "הימני") else (if (part.feminine) "השמאלית" else "השמאלי")
        }
        return "$kind ב${part.he}${side?.let { " $it" } ?: ""}"
    }

    private fun starLabel(t: String, code: String?): String? =
        if (code != null && Regex("""\b(star|guard|forward|center|big man|wing)\b""", RegexOption.IGNORE_CASE).containsMatchIn(t)) "כוכב ${nick(code)} - " else code?.let { "" }

    private fun injuryStatus(t: String): String? {
        val lower = t.lowercase()
        val name = TradeParser.names(t).firstOrNull() ?: return null
        val code = team(t)
        val why = hurtPhrase(t) ?: return null
        val head = (starLabel(t, code) ?: "") + "%NAME:$name%"
        Regex("""(?:expected to |will |is set to )miss (?:the next |at least |about )?(several weeks|a few weeks|several games|a few games|[\w-]+ (?:weeks?|months?|games?|days?))""").find(lower)?.let { m ->
            val dur = when (m.groupValues[1]) { "several weeks", "a few weeks" -> "כמה שבועות"; "several games", "a few games" -> "כמה משחקים"; else -> duration(m.groupValues[1]) ?: return null }
            return "$head צפוי לפספס $dur עקב $why"
        }
        Regex("""reevaluated in (\d+)(?:-|\s+to\s+)(\d+) days""").find(lower)?.let { m ->
            return "$head יוערך מחדש לחזרה כ${m.groupValues[1]}-${m.groupValues[2]} ימים עקב $why"
        }
        return null
    }

    // ---- brand partnership ended: "נייקי סיימה את השותפות שלה עם כוכב הרוקטס קווין דוראנט" ----------------
    private val brands = mapOf("nike" to "נייקי", "adidas" to "אדידס", "puma" to "פומה", "under armour" to "אנדר ארמור", "jordan brand" to "ג'ורדן",
        "new balance" to "ניו באלאנס", "anta" to "אנטה", "li-ning" to "לי נינג", "converse" to "קונברס", "reebok" to "ריבוק", "li ning" to "לי נינג")

    /** "Sixers star Jaylen Brown has a partnership with Chinese company Anta ..." -> "כוכב ה76רס ג'יילן בראון חתם על שותפות עם החברה הסינית אנטה" */
    private fun partnershipSigned(t: String): String? {
        val m = Regex("""(?:agreed to|signed|reached|has|have|is joining|joins|partnering|partners)\s+(?:a|an)?\s*(?:\w+\s+)?(?:partnership|endorsement deal|shoe deal|deal)?\s*(?:with|up with)\s+(?:the\s+)?(?<chinese>Chinese\s+)?(?:company\s+|brand\s+)?(?<brand>[A-Z][\w'’.\-]*(?:\s+[A-Z][\w'’.\-]*)?)""").find(t) ?: return null
        val brand = brands.entries.firstOrNull { m.groups["brand"]!!.value.lowercase().contains(it.key) }?.value ?: return null
        val before = t.substring(0, m.range.first)
        val name = TradeParser.names(before).firstOrNull() ?: return null
        val code = team(before)
        val star = Regex("""\b(star|guard|forward|center|big man|wing)\b""", RegexOption.IGNORE_CASE).containsMatchIn(before)
        val who = (if (code != null && star) "כוכב ${nick(code)} " else "") + "%NAME:$name%"
        val firm = if (m.groups["chinese"] != null) "החברה הסינית $brand" else brand
        return "STATUS|$who חתם על שותפות עם $firm"
    }

    private fun partnership(t: String): String? {
        partnershipSigned(t)?.let { return it }
        val m = Regex("""^(?<brand>[A-Z][\w'’.\- ]*?)\s+(?:has\s+|have\s+)?(?:terminated|ended|ends|ending|cut ties with|severed|is ending|is terminating)\s+(?:its|their|the)?\s*(?:partnership|endorsement deal|endorsement|shoe deal|deal|contract|relationship)?\s*(?:with\s+)?(?<rest>.+)$""").find(t) ?: return null
        val brand = brands.entries.firstOrNull { m.groups["brand"]!!.value.lowercase().contains(it.key) }?.value ?: return null
        val rest = m.groups["rest"]!!.value
        val name = TradeParser.names(rest).firstOrNull() ?: return null
        val code = team(rest)
        val star = Regex("""\b(star|guard|forward|center|big man|wing)\b""", RegexOption.IGNORE_CASE).containsMatchIn(rest)
        val who = (if (code != null && star) "כוכב ${nick(code)} " else "") + "%NAME:$name%"
        return "STATUS|$brand סיימה את השותפות שלה עם $who"
    }

    // ---- return timeline / role reports ---------------------------------------------------------------
    private val months = mapOf("january" to "ינואר", "february" to "פברואר", "march" to "מרץ", "april" to "אפריל", "may" to "מאי", "june" to "יוני",
        "july" to "יולי", "august" to "אוגוסט", "september" to "ספטמבר", "october" to "אוקטובר", "november" to "נובמבר", "december" to "דצמבר")

    private fun starPrefix(before: String, code: String?) =
        if (code != null && Regex("""\b(star|guard|forward|center|big man|wing)\b""", RegexOption.IGNORE_CASE).containsMatchIn(before)) "כוכב ${nick(code)} " else ""

    /** "Timberwolves star guard Anthony Edwards has begun on-court workouts and is targeting a mid-to-late January return" */
    private fun workouts(t: String): String? {
        val m = Regex("""(?:has\s+)?begun\s+(?:on-court\s+)?workouts.*?targeting\s+(?:a\s+)?(?<when>(?:early|mid|late|mid-to-late|early-to-mid)\s+)?(?<month>[A-Za-z]+)\s+return""", RegexOption.IGNORE_CASE).find(t) ?: return null
        val month = months[m.groups["month"]!!.value.lowercase()] ?: return null
        val before = t.substring(0, m.range.first)
        val name = TradeParser.names(before).firstOrNull() ?: return null
        val w = when (m.groups["when"]?.value?.trim()?.lowercase()) {
            "early" -> "בתחילת "; "mid" -> "באמצע "; "late" -> "בסוף "; "mid-to-late" -> "באמצע-סוף "; "early-to-mid" -> "בתחילת-אמצע "; else -> "ב"
        }
        return "STATUS|${starPrefix(before, team(before))}%NAME:$name% החל אימוני מגרש ומכוון לחזרה $w$month"
    }

    /** "Frustrated by his diminishing role, DeMar DeRozan isn't expected to rejoin the Nuggets ... while either a trade or release is explored" */
    private fun notRejoining(t: String): String? {
        if (!Regex("""(?:isn't|is not|not)\s+expected\s+to\s+rejoin""", RegexOption.IGNORE_CASE).containsMatchIn(t)) return null
        val name = TradeParser.names(t.replace(Regex("""^\s*frustrat\w*[^,]*,\s*""", RegexOption.IGNORE_CASE), "")).firstOrNull() ?: return null
        val code = team(t) ?: return null
        val frustrated = Regex("""frustrat\w*\s+(?:by|over|with)\s+(?:his\s+)?(?:diminishing|reduced|limited|smaller)\s+role""", RegexOption.IGNORE_CASE).containsMatchIn(t)
        val explored = when {
            Regex("""trade or release|release or trade""", RegexOption.IGNORE_CASE).containsMatchIn(t) -> "נבחן טרייד או שחרור"
            Regex("""\btrade\b""", RegexOption.IGNORE_CASE).containsMatchIn(t) -> "נבחן טרייד"
            else -> null
        }
        return "STATUS|%NAME:$name% לא צפוי לחזור ל${nick(code).removePrefix("ה")} בעתיד הקרוב" + (if (frustrated) " על רקע תסכולו מהקטנת תפקידו" else "") + (explored?.let { ", ו$it" } ?: "")
    }

    /** "DeMar DeRozan and the Nuggets have agreed to part ways" -> "דמאר דרוזן והנאגטס סיכמו על פרידה והשחקן לא ימשיך בקבוצה" */
    private fun partWays(t: String): String? {
        val m = Regex("""^(?<a>.+?)\s+and\s+(?:the\s+)?(?<b>.+?)\s+(?:have\s+|has\s+)?(?:mutually\s+)?(?:agreed to|agree to|decided to|are set to|will)\s+(?:part ways|a split|split|separate|a separation|go separate ways)""", RegexOption.IGNORE_CASE).find(t) ?: return null
        val a = m.groups["a"]!!.value; val b = m.groups["b"]!!.value
        val teamFirst = team(a) != null && team(b) == null
        val code = (if (teamFirst) team(a) else team(b)) ?: return null
        val name = TradeParser.names(if (teamFirst) b else a).firstOrNull() ?: return null
        return "STATUS|%NAME:$name% ו${nick(code)} סיכמו על פרידה והשחקן לא ימשיך בקבוצה"
    }

    private val days = mapOf("sunday" to "ביום ראשון", "monday" to "ביום שני", "tuesday" to "ביום שלישי", "wednesday" to "ביום רביעי",
        "thursday" to "ביום חמישי", "friday" to "ביום שישי", "saturday" to "במוצאי שבת", "tonight" to "הלילה", "tomorrow" to "מחר")

    private fun debut(t: String): String? {
        val lower = t.lowercase()
        if (!Regex("""(?:expected|set|slated|will)\s+(?:to\s+)?(?:make|return)?.*season debut""").containsMatchIn(lower)) return null
        val name = TradeParser.names(t).firstOrNull() ?: return null
        val day = days.entries.firstOrNull { it.key in lower }?.value
        val teams = NewsGlossary.protect(t).teams
        val opp = Regex("""(?:against|vs\.?|versus)\s+(?:the\s+)?(.+)$""").find(t)?.groupValues?.get(1)?.let { team(it) } ?: teams.toList().getOrNull(1)
        return "%NAME:$name% צפוי לערוך את הופעת הבכורה שלו העונה${day?.let { " $it" } ?: ""}${opp?.let { " נגד ${nick(it)}" } ?: ""}"
    }

    /**
     * [sentence]: the first sentence of the report (English). [name]: Hebrew spelling of a player/coach name.
     */
    fun compose(sentence: String, emoji: Boolean, name: (String) -> String): Composed? {
        val t = TradeParser.core(sentence).trim()
        if (t.isBlank()) return null
        val raw = partWays(t)?.let { it } ?: workouts(t) ?: notRejoining(t) ?: partnership(t) ?: injuryStatus(t)?.let { "STATUS|$it" } ?: debut(t)?.let { "STATUS|$it" } ?: fire(t) ?: hire(t) ?: waive(t) ?: sign(t) ?: injury(t) ?: return null
        val kind = Kind.valueOf(raw.substringBefore("|"))
        var text = raw.substringAfter("|")
        text = Regex("%NAME:(.+?)%").replace(text) { name(it.groupValues[1]) }
        return Composed(text + if (emoji) kind.emoji else "", kind)
    }

    /** names mentioned in a composed sentence (so the screen can offer to correct their spelling) */
    fun namesIn(sentence: String): List<String> = TradeParser.names(TradeParser.core(sentence))
}
