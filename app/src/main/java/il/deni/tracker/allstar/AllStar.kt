package il.deni.tracker.allstar

import il.deni.tracker.domain.Time
import kotlinx.serialization.Serializable
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalTime

/** The daily "vote for Deni for the All-Star" reminder. All times are Israel time. */
@Serializable
data class AllStarSettings(
    val enabled: Boolean = true,
    /** Sunday-Friday */
    val hour: Int = 7, val minute: Int = 0,
    /** Saturday */
    val satHour: Int = 19, val satMinute: Int = 0,
    val url: String = "https://vote.nba.com/?pid=1630166",
    val text: String = "שולחים את דני לאולסטאר - גם היום לא לשכוח להצביע🔥",
    val tripleText: String = "שולחים את דני לאולסטאר - היום זה הכפול 3! כל הצבעה נספרת פי 3 🔥🔥🔥",
    /** voting period (first and last day, inclusive) */
    val startDate: String = "2026-12-15",
    val endDate: String = "2027-01-19",
    /** the "3-for-1" days (NBA: each vote counts three times) */
    val tripleDays: List<String> = listOf("2026-12-22", "2026-12-25", "2026-12-29", "2027-01-05", "2027-01-12", "2027-01-18"),
)

class AllStarFire(val atMs: Long, val triple: Boolean)

object AllStar {
    fun message(s: AllStarSettings, triple: Boolean) = (if (triple) s.tripleText else s.text) + "\n" + s.url

    private fun parse(d: String): LocalDate? = runCatching { LocalDate.parse(d.trim()) }.getOrNull()

    /** the next reminder strictly after [nowMs], or null when voting is over / the reminder is off */
    fun next(s: AllStarSettings, nowMs: Long): AllStarFire? {
        if (!s.enabled) return null
        val start = parse(s.startDate) ?: return null
        val end = parse(s.endDate) ?: return null
        val triples = s.tripleDays.mapNotNull(::parse).toSet()
        var day = Time.israel(nowMs).toLocalDate()
        repeat(60) {
            if (day > end) return null
            if (day >= start) {
                val t = if (day.dayOfWeek == DayOfWeek.SATURDAY) LocalTime.of(s.satHour.coerceIn(0, 23), s.satMinute.coerceIn(0, 59))
                        else LocalTime.of(s.hour.coerceIn(0, 23), s.minute.coerceIn(0, 59))
                val at = day.atTime(t).atZone(Time.ISRAEL).toInstant().toEpochMilli()
                if (at > nowMs) return AllStarFire(at, day in triples)
            }
            day = day.plusDays(1)
        }
        return null
    }
}
