package il.deni.tracker.news

import il.deni.tracker.domain.TeamNames
import il.deni.tracker.domain.Time

/**
 * The WhatsApp text for a Shams report. The structure is a template you can edit in settings:
 *   *{כותרת}*
 *   {טקסט}
 * (default: bold header, then one sentence in Hebrew). A message you edited by hand for one report
 * ([NewsItem.customMessage]) always wins.
 */
object NewsMessage {
    const val DEFAULT_TEMPLATE = DEFAULT_MESSAGE_TEMPLATE

    val placeholders: List<Pair<String, String>> = listOf(
        "{כותרת}" to "הכותרת (דיווח / טרייד)", "{טקסט}" to "הטקסט בעברית", "{אנגלית}" to "הטקסט המקורי באנגלית",
        "{קבוצות}" to "שמות הקבוצות שמוזכרות", "{שעה}" to "שעת הפרסום", "{תאריך}" to "תאריך הפרסום",
    )

    /** the message built from the template, ignoring any hand edit */
    fun formatAuto(item: NewsItem, s: NewsSettings): String {
        val header = if (item.kind == NewsKind.TRADE) s.tradeHeader else s.reportHeader
        val template = (if (item.kind == NewsKind.TRADE) s.tradeTemplate else s.reportTemplate).ifBlank { DEFAULT_TEMPLATE }
        val body = item.hebrew?.takeIf { it.isNotBlank() } ?: item.lead
        var out = template
            .replace("{כותרת}", header)
            .replace("{טקסט}", body)
            .replace("{אנגלית}", item.lead)
            .replace("{קבוצות}", item.teamCodes.joinToString(" ו") { TeamNames.he(it) })
            .replace("{שעה}", Time.hour(item.publishedMs))
            .replace("{תאריך}", Time.day(item.publishedMs))
        if (s.includeEnglish && item.hebrew != null && !template.contains("{אנגלית}")) out += "\n\n" + item.lead
        return out
    }

    fun format(item: NewsItem, s: NewsSettings): String = item.customMessage?.takeIf { it.isNotBlank() } ?: formatAuto(item, s)

    /** Short text for the notification body. */
    fun preview(item: NewsItem): String = item.hebrew?.takeIf { it.isNotBlank() } ?: item.lead
}
