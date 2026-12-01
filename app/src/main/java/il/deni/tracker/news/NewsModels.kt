package il.deni.tracker.news

import kotlinx.serialization.Serializable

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
    val reportHeader: String = "דיווח🚨:",
    val tradeHeader: String = "טרייד בNBA🚨:",
    val image: ImageStyle = ImageStyle(),
)
