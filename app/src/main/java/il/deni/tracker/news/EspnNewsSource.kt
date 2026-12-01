package il.deni.tracker.news

import il.deni.tracker.data.*

class EspnNewsSource(private val http: Http) {
    private val feedUrl = "https://site.api.espn.com/apis/site/v2/sports/basketball/nba/news?limit=50"
    private fun detailUrl(id: String) = "https://content.core.api.espn.com/v1/sports/news/$id"

    suspend fun feed(): List<EspnNewsParser.FeedEntry> = EspnNewsParser.parseFeed(parse(http.get(feedUrl)))

    /** the report, or null when the article is not by / about a Shams scoop */
    suspend fun report(id: String): NewsItem? = EspnNewsParser.parseDetail(parse(http.get(detailUrl(id))))
}
