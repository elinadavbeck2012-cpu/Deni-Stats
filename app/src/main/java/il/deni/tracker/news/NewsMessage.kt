package il.deni.tracker.news

/**
 * The WhatsApp text for a report:
 *   *דיווח🚨:*
 *   <one sentence in Hebrew>
 * and for a trade `*טרייד בNBA🚨:*` + the explanation on the next line.
 */
object NewsMessage {
    fun format(item: NewsItem, s: NewsSettings): String {
        val header = if (item.kind == NewsKind.TRADE) s.tradeHeader else s.reportHeader
        val body = item.hebrew?.takeIf { it.isNotBlank() } ?: item.lead
        val sb = StringBuilder("*").append(header).append("*\n").append(body)
        if (s.includeEnglish && item.hebrew != null) sb.append("\n\n").append(item.lead)
        return sb.toString()
    }

    /** Short text for the notification body. */
    fun preview(item: NewsItem): String = item.hebrew?.takeIf { it.isNotBlank() } ?: item.lead
}
