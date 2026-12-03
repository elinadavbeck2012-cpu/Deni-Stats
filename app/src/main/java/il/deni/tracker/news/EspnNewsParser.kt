package il.deni.tracker.news

import il.deni.tracker.data.*
import il.deni.tracker.domain.Time
import kotlinx.serialization.json.JsonElement

/** ESPN's NBA news feed + article detail -> Shams Charania reports. Pure parsing, no I/O. */
object EspnNewsParser {
    data class FeedEntry(val id: String, val type: String, val headline: String, val publishedMs: Long)

    fun parseFeed(root: JsonElement): List<FeedEntry> =
        root["articles"].arr().mapNotNull { a ->
            FeedEntry(
                id = a["id"].str() ?: return@mapNotNull null,
                type = a["type"].str() ?: "",
                headline = a["headline"].str() ?: "",
                publishedMs = runCatching { Time.parseIso(a["published"].str() ?: "") }.getOrDefault(0L),
            )
        }

    /** Only short "breaking news" items; previews, recaps, videos and long features are not scoops. */
    fun isCandidate(e: FeedEntry) = e.type == "HeadlineNews"

    private fun stripHtml(html: String): String =
        html.replace(Regex("<[^>]+>"), " ")
            .replace("&amp;", "&").replace("&quot;", "\"").replace("&#39;", "'").replace("&nbsp;", " ")
            .replace(Regex("\\s+"), " ").trim()

    private val attribution = Regex(
        """,?\s*(?:according to |per )?(?:(?:his |their )?(?:agents?|sources?)(?: [A-Za-z]+)*? )?(?:told|tell|tells|says?|said)\s+(?:ESPN's\s+)?(?:Shams\s+)?Charania(?:\s+on\s+[A-Za-z ]+?)?(?=[.,]|$)""",
        RegexOption.IGNORE_CASE,
    )

    /** the one-sentence English text we translate */
    fun cleanLead(headline: String, description: String?): String {
        val base = description?.takeIf { it.length >= 25 } ?: headline.removePrefix("Sources: ").removePrefix("Source: ")
        return attribution.replace(base, "").replace(Regex("\\s+([.,])"), "$1").trim()
    }

    /** ESPN serves a 600x400 crop; the 16:9 master is usually available under another name. */
    fun imageCandidates(url: String): List<String> {
        val big = Regex("_\\d+x\\d+_[0-9]-[0-9]+\\.jpg$")
        return if (big.containsMatchIn(url)) listOf(url.replace(big, "_1296x729_16-9.jpg"), url.replace(big, "_608x342_16-9.jpg"), url)
        else listOf(url)
    }

    /** null = not a Shams report */
    fun parseDetail(root: JsonElement): NewsItem? {
        val h = root["headlines"].arr().firstOrNull() ?: return null
        val type = h["type"].str() ?: ""
        val byline = h["byline"].str() ?: ""
        val story = stripHtml(h["story"].str() ?: "")
        val shamsByline = byline.contains("Charania", true)
        val shamsInText = type == "HeadlineNews" && story.length < 12_000 && story.contains("Charania", true)
        if (!shamsByline && !shamsInText) return null
        val headline = h["headline"].str() ?: return null
        val lead = cleanLead(headline, h["description"].str())
        // the first sentence of the story has the full team names and every asset (the summary is shortened)
        val storyLead = NewsClassifier.firstSentence(story)
        val images = h["images"].arr()
        // only the plain editorial photo; "Media" entries are video thumbnails that can carry ESPN graphics
        val img = images.firstOrNull { it["type"].str() == "header" }["url"].str()
        val mentionsDeni = (headline + " " + story).contains("Avdija", true)
        val teams = NewsGlossary.english.filter { (_, cn) -> (headline + " " + lead).contains(cn.second.removePrefix("Trail ")) || (headline + " " + lead).contains(cn.first) }.keys.toList()
        val kind = NewsClassifier.classify(headline, lead)
        val athletes = h["categories"].arr().filter { it["type"].str() == "athlete" }.mapNotNull { c ->
            val id = c["athleteId"].str() ?: c.path("athlete", "id").str() ?: return@mapNotNull null
            il.deni.tracker.trade.AthleteRef(id, c["description"].str() ?: return@mapNotNull null)
        }
        val trade = if (kind == NewsKind.TRADE) (il.deni.tracker.trade.TradeParser.parse(storyLead) ?: il.deni.tracker.trade.TradeParser.parse(lead)) else null
        return NewsItem(
            id = h["id"].str() ?: return null,
            publishedMs = runCatching { Time.parseIso(h["published"].str() ?: "") }.getOrDefault(0L),
            headline = headline,
            lead = lead,
            kind = kind,
            imageUrl = img,
            link = h.path("links", "web", "href").str(),
            mentionsDeni = mentionsDeni,
            teamCodes = teams,
            athletes = athletes,
            trade = trade,
            storyLead = storyLead,
        )
    }
}
