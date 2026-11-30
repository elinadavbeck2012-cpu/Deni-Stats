package il.deni.tracker.domain

import java.time.Instant
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale

object Time {
    val ISRAEL: ZoneId = ZoneId.of("Asia/Jerusalem")
    private val HE = Locale("he", "IL")

    private val dayFmt = DateTimeFormatter.ofPattern("EEEE, d בMMMM", HE)
    private val shortDayFmt = DateTimeFormatter.ofPattern("EEE, d.M", HE)
    private val hourFmt = DateTimeFormatter.ofPattern("HH:mm", HE)
    private val fullFmt = DateTimeFormatter.ofPattern("d.M.yyyy HH:mm", HE)

    fun israel(ms: Long): ZonedDateTime = Instant.ofEpochMilli(ms).atZone(ISRAEL)
    fun day(ms: Long): String = israel(ms).format(dayFmt)
    fun shortDay(ms: Long): String = israel(ms).format(shortDayFmt)
    fun hour(ms: Long): String = israel(ms).format(hourFmt)
    fun full(ms: Long): String = israel(ms).format(fullFmt)

    /** ESPN/NBA ISO timestamps, with or without seconds ("2026-10-22T02:00Z"). */
    fun parseIso(s: String): Long = OffsetDateTime.parse(s).toInstant().toEpochMilli()

    /** NBA season year as ESPN labels it: the 2026-27 season is 2027. */
    fun seasonOf(ms: Long): Int {
        val d = Instant.ofEpochMilli(ms).atZone(ISRAEL)
        return if (d.monthValue >= 8) d.year + 1 else d.year
    }
}

object Hebrew {
    /** "רבע 3", "הארכה", "הארכה 2", "מחצית" ... */
    fun periodLabel(period: Int, onBreak: Boolean = false): String = when {
        period <= 0 -> ""
        period <= 4 -> "רבע $period"
        period == 5 -> "הארכה"
        else -> "הארכה ${period - 4}"
    }

    fun stageLabel(stage: Stage, note: String? = null): String = when (stage) {
        Stage.REGULAR -> "עונה סדירה"
        Stage.CUP -> when {
            note == null -> "גביע ה-NBA"
            note.contains("Quarter", true) -> "גביע ה-NBA · רבע גמר"
            note.contains("Semi", true) -> "גביע ה-NBA · חצי גמר"
            note.contains("Championship", true) || note.contains("Final", true) -> "גביע ה-NBA · גמר"
            else -> "גביע ה-NBA · שלב הבתים"
        }
        Stage.PLAY_IN -> "פליי-אין"
        Stage.PLAYOFFS -> "פלייאוף"
        Stage.PRESEASON -> "משחק הכנה"
    }
}
