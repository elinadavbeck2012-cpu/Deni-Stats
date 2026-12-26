package il.deni.tracker.news

/**
 * TRADE = a trade that is actually happening/agreed ("agreed to trade", "acquire", "are trading").
 * Everything else (trade request, exploring trades, signings, injuries, firings...) is a REPORT.
 * Only the first sentence is looked at: later sentences mention trades as background
 * ("...was traded from the Bulls on Saturday").
 */
object NewsClassifier {
    private val tradeWord = Regex("""\b(trad(e|es|ed|ing)|acquir(e|es|ed|ing)|in a deal)\b""", RegexOption.IGNORE_CASE)

    private val notAnActualTrade = listOf(
        Regex("""(want|wants|wanted|request|requests|requested|seek|seeks|seeking|explor\w+|looking for|look for|shop|shops|shopping|open to|discuss\w*|inquir\w+|interest\w*|demand\w*|push\w*|pursu\w+|fielding)\W+(?:\w+\W+){0,3}?trades?\b""", RegexOption.IGNORE_CASE),
        Regex("""\btrades?\s+or\s+release\b|\brelease\s+or\s+trade\b|\btrade\b(?:\W+\w+){0,6}?\W+(?:is|are|being)\s+explored""", RegexOption.IGNORE_CASE),
        Regex("""\btrade\s+(request|exception|talks?|market|deadline|rumors?|window|chip|asset|value|kicker)""", RegexOption.IGNORE_CASE),
        Regex("""\b(no[- ]trade|won't trade|will not trade|not trading|not to trade|failed to trade|failed trade|traded from|was traded|were traded)\b""", RegexOption.IGNORE_CASE),
    )

    fun firstSentence(text: String): String {
        val t = text.trim()
        // split on a period followed by a space and a capital letter, ignoring abbreviations like "Jr." / "No."
        val m = Regex("""(?<!\bJr)(?<!\bSr)(?<!\bNo)(?<!\bSt)\.\s+(?=[A-Z"])""").find(t)
        return if (m != null) t.substring(0, m.range.first + 1) else t
    }

    fun classify(headline: String, lead: String): NewsKind {
        for (text in listOf(headline, firstSentence(lead))) {
            if (tradeWord.containsMatchIn(text) && notAnActualTrade.none { it.containsMatchIn(text) }) return NewsKind.TRADE
        }
        return NewsKind.REPORT
    }
}
