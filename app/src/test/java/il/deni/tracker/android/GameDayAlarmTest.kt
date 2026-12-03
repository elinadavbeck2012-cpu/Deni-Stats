package il.deni.tracker.android

import android.app.AlarmManager
import android.app.Application
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import il.deni.tracker.domain.*
import il.deni.tracker.gameday.GameDaySettings
import il.deni.tracker.track.AlarmScheduler
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class GameDayAlarmTest {
    private val now = Time.parseIso("2026-12-01T12:00Z")
    private fun game(id: String, startIso: String, status: GameStatus = GameStatus.SCHEDULED) =
        GameSummary(id, Time.parseIso(startIso), status, home = Side(TeamRef("POR")), away = Side(TeamRef("GSW")))

    @Test fun alarmFiresSixHoursFiveMinutesBeforeTipOff_andSkipsPastOrPostponedGames() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val am = app.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val scheduler = AlarmScheduler(app)
        val games = listOf(
            game("a", "2026-12-03T03:00Z"),                                  // future -> alarm
            game("b", "2026-12-01T15:00Z"),                                  // tip-off in 3 h: 6h05 before is already past -> no alarm
            game("c", "2026-12-05T03:00Z", GameStatus.POSTPONED),            // postponed -> no alarm
            game("d", "2027-06-01T03:00Z"),                                  // far away (beyond the 21-day horizon)
        )
        scheduler.rescheduleGameDay(games, GameDaySettings(), now)
        val alarms = shadowOf(am).scheduledAlarms
        assertEquals(1, alarms.size)
        assertEquals(Time.parseIso("2026-12-03T03:00Z") - (6 * 60 + 5) * 60_000L, alarms[0].triggerAtMs)
        assertEquals("2026-12-02T20:55:00Z", java.time.Instant.ofEpochMilli(alarms[0].triggerAtMs).toString())

        // a 60-minute lead moves game "a"'s alarm (the old one is cancelled) and now ALSO catches game "b" (tip-off in 3 h)
        scheduler.rescheduleGameDay(games, GameDaySettings(leadMinutes = 60), now)
        val times = shadowOf(am).scheduledAlarms.map { it.triggerAtMs }.sorted()
        assertEquals(listOf(Time.parseIso("2026-12-01T14:00Z"), Time.parseIso("2026-12-03T02:00Z")), times)

        // switching it off removes it
        scheduler.rescheduleGameDay(games, GameDaySettings(enabled = false), now)
        assertTrue(shadowOf(am).scheduledAlarms.isEmpty())
    }
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class GameDayClockAlarmTest {
    @Test fun fixedClockTimeSchedulesAtThatTimeInIsraelTime() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val am = app.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val game = GameSummary("a", Time.parseIso("2026-12-04T03:00Z"), GameStatus.SCHEDULED, home = Side(TeamRef("POR")), away = Side(TeamRef("GSW")))
        AlarmScheduler(app).rescheduleGameDay(listOf(game),
            GameDaySettings(timing = il.deni.tracker.gameday.GameDayTimingMode.CLOCK, clockHour = 20, clockMinute = 0), Time.parseIso("2026-12-01T12:00Z"))
        val alarms = shadowOf(am).scheduledAlarms
        assertEquals(1, alarms.size)
        assertEquals("2026-12-03T20:00", Time.israel(alarms[0].triggerAtMs).toLocalDateTime().toString())
    }
}
