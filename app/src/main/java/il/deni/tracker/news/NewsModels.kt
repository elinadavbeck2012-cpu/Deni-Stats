package il.deni.tracker.news

import kotlinx.serialization.Serializable

/** default structure of a report message: bold header, then the text */
const val DEFAULT_MESSAGE_TEMPLATE = "*{כותרת}*\n{טקסט}"

enum class NewsKind { REPORT, TRADE }

/** One Shams Charania report as published by ESPN. */
@Serializable
data class NewsItem(
    val id: String,
    val publishedMs: Long,
    /** ESPN's original English headline / one-sentence summary */
    val headline: String,
    val lead: String,
    val kind: NewsKind,
    /** Hebrew translation of [lead]; null = translation not available (offline / model not downloaded) */
    val hebrew: String? = null,
    val imageUrl: String? = null,
    val link: String? = null,
    val mentionsDeni: Boolean = false,
    val teamCodes: List<String> = emptyList(),
    /** a message you wrote/edited yourself: used as is (null = built from the template) */
    val customMessage: String? = null,
    /** first sentence of ESPN's story (full team names): the basis for the short Hebrew wording */
    val storyLead: String = "",
    /** players ESPN tagged on the article (for trade photos) */
    val athletes: List<il.deni.tracker.trade.AthleteRef> = emptyList(),
    /** parsed trade (teams, players, picks), when this is a trade we could read */
    val trade: il.deni.tracker.trade.TradeInfo? = null,
)

enum class BannerPosition(val label: String) { BOTTOM("למטה"), TOP("למעלה") }

/** The fixed image template (settings). Colors are ARGB longs. */
@Serializable
data class ImageStyle(
    val bannerText: String = "DENI AVDIJA|EB",
    val position: BannerPosition = BannerPosition.BOTTOM,
    val bannerColor: Long = 0xFFC8102E,
    val textColor: Long = 0xFFFFFFFF,
    val heightPct: Int = 14,
    val darkGradient: Boolean = true,
    val accentStripe: Boolean = true,
    /** the banner text repeated faintly, diagonally, over the WHOLE picture (so a crop of the banner is not enough to steal it) */
    val watermark: Boolean = true,
    /** 2..40 (%) */
    val watermarkOpacity: Int = 10,
    /** For photos YOU pick (e.g. the graphic from Shams' tweet): cut off ESPN's red "BREAKING NEWS" block and hide the ESPN logo. */
    val cleanEnabled: Boolean = true,
    /** % of the height removed from the bottom (the sample graphic's red block starts at 77%). */
    val cropBottomPct: Int = 24,
    val cropTopPct: Int = 0,
    val hideLogo: Boolean = true,
)

@Serializable
data class NewsSettings(
    val enabled: Boolean = true,
    val intervalMin: Int = 5,
    /** false = every Shams report; true = only reports mentioning Deni or his team */
    val onlyDeniAndTeam: Boolean = false,
    val includeEnglish: Boolean = false,
    /** a small emoji at the end of a short report (😬 firing, 🤕 injury, 💰 contract...) */
    val reportEmoji: Boolean = true,
    /** optional: your own Claude API key → reports are rewritten as one logical Hebrew sentence (blank = off) */
    val claudeKey: String = "",
    val reportHeader: String = "דיווח🚨:",
    val tradeHeader: String = "טרייד בNBA🚨:",
    /** message structure; placeholders: {כותרת} {טקסט} {אנגלית} {קבוצות} {שעה} {תאריך} */
    val reportTemplate: String = DEFAULT_MESSAGE_TEMPLATE,
    val tradeTemplate: String = DEFAULT_MESSAGE_TEMPLATE,
    val image: ImageStyle = ImageStyle(),
    /** the look of the trade graphic (two players + white strip) */
    val tradeImage: il.deni.tracker.gameday.TradeStyle = il.deni.tracker.gameday.TradeStyle(),
)
