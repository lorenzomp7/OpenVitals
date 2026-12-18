package tech.mmarca.openvitals.domain.insights

import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import tech.mmarca.openvitals.domain.model.HrvSample
import tech.mmarca.openvitals.domain.model.SleepData

class NightlyHrvTest {

    private val zone: ZoneId = ZoneId.of("UTC")
    private val day: LocalDate = LocalDate.of(2026, 6, 10)

    private fun at(date: LocalDate, hour: Int, minute: Int = 0): Instant =
        date.atStartOfDay(zone).plusHours(hour.toLong()).plusMinutes(minute.toLong()).toInstant()

    private fun reading(time: Instant, ms: Double) = HrvSample(time = time, rmssdMs = ms, source = "watch")

    /** 23:00 the evening before to 07:00 on [date]. */
    private fun night(date: LocalDate, id: String = "night-$date"): SleepData {
        val start = at(date.minusDays(1), 23)
        val end = at(date, 7)
        return SleepData(
            id = id,
            startTime = start,
            endTime = end,
            durationMs = Duration.between(start, end).toMillis(),
            source = "watch",
        )
    }

    @Test
    fun aDaytimeReadingDoesNotEnterTheNightValue() {
        val samples = listOf(
            reading(at(day.minusDays(1), 23, 30), 50.0),
            reading(at(day, 3), 50.0),
            reading(at(day, 14), 150.0),
        )

        val value = checkNotNull(nightlyHrvForDate(day, samples, listOf(night(day)), zone))

        assertEquals(50.0, value.rmssdMs, 0.0001)
        assertFalse(value.isDaytime)
    }

    @Test
    fun withoutASessionTheFirstMorningReadingIsTheDaytimeValue() {
        val samples = listOf(
            reading(at(day, 9), 44.0),
            reading(at(day, 8), 38.0),
            reading(at(day, 14), 150.0),
        )

        val value = checkNotNull(nightlyHrvForDate(day, samples, emptyList(), zone))

        assertEquals(38.0, value.rmssdMs, 0.0001)
        assertTrue(value.isDaytime)
    }

    @Test
    fun anAfternoonReadingAloneIsADayWithoutAValue() {
        val samples = listOf(reading(at(day, 14), 150.0))

        assertNull(nightlyHrvForDate(day, samples, emptyList(), zone))
        assertNull(nightlyHrvForDate(day, samples, listOf(night(day)), zone))
    }

    @Test
    fun theNightMeanIsTakenInLn() {
        val samples = listOf(
            reading(at(day, 2), 40.0),
            reading(at(day, 4), 90.0),
        )

        val value = checkNotNull(nightlyHrvForDate(day, samples, listOf(night(day)), zone))

        // The geometric mean of 40 and 90 is 60; the plain mean would say 65.
        assertEquals(60.0, value.rmssdMs, 0.0001)
    }

    @Test
    fun aSessionEndingOnDayDGivesDTheEveningBefore() {
        val samples = listOf(
            reading(at(day.minusDays(1), 23, 30), 30.0),
            reading(at(day, 1), 30.0),
        )
        val sessions = listOf(night(day), night(day.minusDays(1)))

        val today = checkNotNull(nightlyHrvForDate(day, samples, sessions, zone))
        val yesterday = nightlyHrvForDate(day.minusDays(1), samples, sessions, zone)

        assertEquals(30.0, today.rmssdMs, 0.0001)
        assertNull(yesterday)
    }

    @Test
    fun theMainSessionOfTheDayWinsOverANap() {
        val nap = SleepData(
            id = "nap",
            startTime = at(day, 13),
            endTime = at(day, 14),
            durationMs = Duration.ofHours(1).toMillis(),
            source = "watch",
        )
        val samples = listOf(reading(at(day, 2), 50.0), reading(at(day, 13, 30), 100.0))

        val value = checkNotNull(nightlyHrvForDate(day, samples, listOf(nap, night(day)), zone))

        assertEquals(50.0, value.rmssdMs, 0.0001)
        assertFalse(value.isDaytime)
    }

    @Test
    fun theSeriesHasOneValuePerDayThatHasOne() {
        val samples = listOf(
            reading(at(day.minusDays(1), 2), 40.0),
            reading(at(day, 2), 60.0),
        )
        val sessions = listOf(night(day.minusDays(1)), night(day))

        val series = nightlyHrvSeries(day.minusDays(2), day, samples, sessions, zone)

        assertEquals(listOf(day.minusDays(1), day), series.map { it.date })
        assertEquals(40.0, series[0].rmssdMs, 0.0001)
        assertEquals(60.0, series[1].rmssdMs, 0.0001)
        assertNotNull(series.firstOrNull())
        assertTrue(nightlyHrvSeries(day, day.minusDays(1), samples, sessions, zone).isEmpty())
    }

    @Test
    fun aNonPositiveReadingIsIgnored() {
        val samples = listOf(reading(at(day, 2), 0.0), reading(at(day, 3), 36.0))

        val value = checkNotNull(nightlyHrvForDate(day, samples, listOf(night(day)), zone))

        assertEquals(36.0, value.rmssdMs, 0.0001)
    }

    @Test
    fun aDaytimeStandInIsNotAnOvernightInputForTheSleepScore() {
        val nights = (0L..3L).map { offset ->
            tech.mmarca.openvitals.domain.model.DailyHrv(
                date = day.minusDays(3 - offset),
                rmssdMs = 50.0 + offset,
                isDaytime = offset == 3L,
            )
        }

        val inputs = overnightHrvInputsFromDaily(nights, day.minusDays(3), day)

        // The last day is a daytime reading: it gets no input, and the earlier ones carry on.
        assertEquals(setOf(day.minusDays(2), day.minusDays(1)), inputs.keys)
    }

    @Test
    fun theMorningEndsAtNoonOnTheClockOnTheSpringForwardDay() {
        val rome = ZoneId.of("Europe/Rome")
        val sunday = LocalDate.of(2027, 3, 28)
        fun local(hour: Int, minute: Int) = sunday.atTime(hour, minute).atZone(rome).toInstant()

        // 12:30 on the clock is after noon; twelve elapsed hours after midnight would be 13:00.
        assertNull(nightlyHrvForDate(sunday, listOf(reading(local(12, 30), 40.0)), emptyList(), rome))
        val morning = checkNotNull(
            nightlyHrvForDate(sunday, listOf(reading(local(11, 30), 41.0)), emptyList(), rome),
        )
        assertEquals(41.0, morning.rmssdMs, 0.0001)
        assertTrue(morning.isDaytime)
    }

    @Test
    fun theMorningEndsAtNoonOnTheClockOnTheFallBackDay() {
        val rome = ZoneId.of("Europe/Rome")
        val sunday = LocalDate.of(2026, 10, 25)
        fun local(hour: Int, minute: Int) = sunday.atTime(hour, minute).atZone(rome).toInstant()

        // 11:30 on the clock is before noon; twelve elapsed hours after midnight would be 11:00.
        val morning = checkNotNull(
            nightlyHrvForDate(sunday, listOf(reading(local(11, 30), 43.0)), emptyList(), rome),
        )
        assertEquals(43.0, morning.rmssdMs, 0.0001)
        assertNull(nightlyHrvForDate(sunday, listOf(reading(local(12, 0), 43.0)), emptyList(), rome))
    }

    @Test
    fun theNightValueCarriesTheReadingsItWasTakenFrom() {
        val samples = listOf(
            reading(at(day.minusDays(1), 23, 30), 40.0),
            reading(at(day, 3), 90.0),
            reading(at(day, 5), 60.0),
            reading(at(day, 14), 150.0),
        )

        val value = checkNotNull(nightlyHrvForDate(day, samples, listOf(night(day)), zone))

        // The afternoon 150 is outside the session: it is in neither the mean nor the range.
        assertEquals(40.0, value.lowMs!!, 0.0001)
        assertEquals(90.0, value.highMs!!, 0.0001)
        assertEquals(3, value.readingCount)
        assertTrue(value.rmssdMs in value.lowMs!!..value.highMs!!)
    }

    @Test
    fun aDaytimeStandInIsItsOwnRange() {
        val value = checkNotNull(nightlyHrvForDate(day, listOf(reading(at(day, 8), 38.0)), emptyList(), zone))

        assertEquals(38.0, value.lowMs!!, 0.0001)
        assertEquals(38.0, value.highMs!!, 0.0001)
        assertEquals(1, value.readingCount)
    }
}
