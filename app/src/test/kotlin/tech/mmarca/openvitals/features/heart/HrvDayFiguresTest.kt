package tech.mmarca.openvitals.features.heart

import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import tech.mmarca.openvitals.domain.model.DailyHrv

class HrvDayFiguresTest {

    private val day = LocalDate.of(2026, 6, 10)

    @Test fun `a day with no night and no morning reading has no value`() {
        assertNull(hrvDayFigures(null))
    }

    @Test fun `the range and the count are the night's readings so the average falls inside them`() {
        val night = DailyHrv(day, rmssdMs = 60.0, lowMs = 40.0, highMs = 90.0, readingCount = 3)

        val figures = checkNotNull(hrvDayFigures(night))

        assertEquals(60.0, figures.valueMs, 0.0)
        assertEquals(40.0, figures.lowMs, 0.0)
        assertEquals(90.0, figures.highMs, 0.0)
        assertEquals(3, figures.readings)
        assertFalse(figures.isDaytime)
        assertTrue(figures.valueMs in figures.lowMs..figures.highMs)
    }

    @Test fun `a daytime stand-in is its own range`() {
        val figures = checkNotNull(
            hrvDayFigures(DailyHrv(day, 38.0, isDaytime = true, lowMs = 38.0, highMs = 38.0, readingCount = 1)),
        )

        assertTrue(figures.isDaytime)
        assertEquals(38.0, figures.lowMs, 0.0)
        assertEquals(38.0, figures.highMs, 0.0)
        assertEquals(1, figures.readings)
    }

    @Test fun `a value without a range falls back to itself and one reading`() {
        val figures = checkNotNull(hrvDayFigures(DailyHrv(day, 45.0)))

        assertEquals(45.0, figures.lowMs, 0.0)
        assertEquals(45.0, figures.highMs, 0.0)
        assertEquals(1, figures.readings)
    }

    @Test fun `the period figure is the geometric mean of the nights only`() {
        val entries = listOf(
            DailyHrv(day.minusDays(2), 40.0),
            DailyHrv(day.minusDays(1), 90.0),
            DailyHrv(day, 400.0, isDaytime = true),
        )

        // sqrt(40 * 90) = 60; the arithmetic mean with the daytime value would be 176.7.
        assertEquals(60.0, checkNotNull(hrvBaselineCurrentValue(entries)), 0.0001)
    }

    @Test fun `the period figure is absent when every day is a daytime stand-in`() {
        assertNull(hrvBaselineCurrentValue(listOf(DailyHrv(day, 40.0, isDaytime = true))))
        assertNull(hrvBaselineCurrentValue(emptyList()))
    }
}
