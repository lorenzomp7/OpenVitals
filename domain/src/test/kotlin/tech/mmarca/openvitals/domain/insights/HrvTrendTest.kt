package tech.mmarca.openvitals.domain.insights

import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import tech.mmarca.openvitals.core.period.DatePeriod
import tech.mmarca.openvitals.domain.model.DailyHrv

class HrvTrendTest {

    private val ref: LocalDate = LocalDate.of(2026, 6, 10)

    /** Days ref-66 .. ref-7 alternate 40 and 60, then [recent] runs ref-6 .. ref. */
    private fun history(recent: List<Double>): List<DailyHrv> {
        val normal = (7L..66L).map { offset ->
            DailyHrv(ref.minusDays(offset), if (offset % 2 == 0L) 40.0 else 60.0)
        }
        val last = recent.mapIndexed { index, ms -> DailyHrv(ref.minusDays(6L - index), ms) }
        return normal + last
    }

    @Test
    fun underFourteenNightsTheStatusIsCollecting() {
        val nights = (0L..12L).map { DailyHrv(ref.minusDays(7 + it), 50.0) } +
            (0L..6L).map { DailyHrv(ref.minusDays(it), 50.0) }

        val trend = hrvTrend(nights, ref)

        assertEquals(HrvTrendStatus.COLLECTING, trend.status)
        assertEquals(13, trend.baselineNights)
        assertNull(trend.normalLowMs)
        assertNull(trend.normalHighMs)
        assertNull(trend.percentFromNormal)
        assertEquals(50.0, checkNotNull(trend.sevenDayMeanMs), 0.0001)
    }

    @Test
    fun aDaytimeValueIsNotANight() {
        val nights = (0L..20L).map { DailyHrv(ref.minusDays(7 + it), 50.0, isDaytime = true) } +
            (0L..6L).map { DailyHrv(ref.minusDays(it), 50.0, isDaytime = true) }

        val trend = hrvTrend(nights, ref)

        assertEquals(HrvTrendStatus.COLLECTING, trend.status)
        assertEquals(0, trend.baselineNights)
        assertNull(trend.sevenDayMeanMs)
    }

    @Test
    fun aSteadySeriesWithOneIsolatedBadDayStaysWithinNormal() {
        val trend = hrvTrend(history(listOf(49.0, 49.0, 49.0, 25.0, 49.0, 49.0, 49.0)), ref)

        assertEquals(HrvTrendStatus.WITHIN_NORMAL, trend.status)
        assertEquals(60, trend.baselineNights)
    }

    @Test
    fun threeWeeksOfDeclineReadBelowNormal() {
        val decline = (27L..66L).map { DailyHrv(ref.minusDays(it), if (it % 2 == 0L) 59.0 else 61.0) } +
            (21L..26L).map { DailyHrv(ref.minusDays(it), 55.0) } +
            (7L..20L).map { DailyHrv(ref.minusDays(it), 50.0) } +
            (0L..6L).map { DailyHrv(ref.minusDays(it), 40.0) }

        val trend = hrvTrend(decline, ref)

        assertEquals(HrvTrendStatus.BELOW_NORMAL, trend.status)
        assertTrue(checkNotNull(trend.percentFromNormal) < 0)
        assertEquals(40.0, checkNotNull(trend.sevenDayMeanMs), 0.0001)
    }

    @Test
    fun aRiseAboveTheBandReadsAboveNormal() {
        val trend = hrvTrend(history(List(7) { 80.0 }), ref)

        assertEquals(HrvTrendStatus.ABOVE_NORMAL, trend.status)
        assertTrue(checkNotNull(trend.percentFromNormal) > 0)
    }

    @Test
    fun theNormalLeavesOutTheLastSevenDays() {
        val calm = hrvTrend(history(List(7) { 50.0 }), ref)
        val crash = hrvTrend(history(List(7) { 10.0 }), ref)

        assertEquals(calm.normalLowMs, crash.normalLowMs)
        assertEquals(calm.normalHighMs, crash.normalHighMs)
        assertEquals(calm.baselineNights, crash.baselineNights)
    }

    @Test
    fun theNormalIsInLn() {
        val trend = hrvTrend(history(List(7) { 49.0 }), ref)

        // Half the nights at 40, half at 60: the centre is their geometric mean, about 48.99.
        val centre = Math.sqrt(40.0 * 60.0)
        assertEquals(
            (49.0 / centre - 1.0) * 100.0,
            checkNotNull(trend.percentFromNormal).toDouble(),
            1.0,
        )
        assertTrue(checkNotNull(trend.normalLowMs) < centre)
        assertTrue(checkNotNull(trend.normalHighMs) > centre)
    }

    @Test
    fun theSeriesGivesEachDayItsOwnBandAndMean() {
        val nights = history(List(7) { 49.0 })
        val period = DatePeriod(ref.minusDays(2), ref)

        val series = hrvTrendSeries(nights, period)

        assertEquals(listOf(ref.minusDays(2), ref.minusDays(1), ref), series.map { it.date })
        series.forEach {
            assertNotNull(it.sevenDayMeanMs)
            assertTrue(checkNotNull(it.normalLowMs) < checkNotNull(it.normalHighMs))
        }
        assertEquals(49.0, checkNotNull(series.last().sevenDayMeanMs), 0.0001)
        assertTrue(hrvTrendSeries(nights, DatePeriod(ref, ref.minusDays(1))).isEmpty())
    }

    @Test
    fun theSeriesHasNoBandWhereTheHistoryIsTooShort() {
        val nights = (0L..5L).map { DailyHrv(ref.minusDays(it), 50.0) }

        val series = hrvTrendSeries(nights, DatePeriod(ref.minusDays(3), ref))

        assertTrue(series.all { it.normalLowMs == null && it.normalHighMs == null })
        assertEquals(50.0, checkNotNull(series.last().sevenDayMeanMs), 0.0001)
    }

    @Test
    fun fourteenNormalNightsAreEnoughAndTheWindowEdgesAreSixtySixAndSeven() {
        val recent = (0L..6L).map { DailyHrv(ref.minusDays(it), 50.0) }
        val fourteen = (0L..13L).map { DailyHrv(ref.minusDays(7 + it), if (it % 2 == 0L) 40.0 else 60.0) }

        val enough = hrvTrend(fourteen + recent, ref)
        assertEquals(14, enough.baselineNights)
        assertNotNull(enough.normalLowMs)

        // ref-67 is outside the normal, ref-66 is inside, ref-6 belongs to the recent week.
        val edges = listOf(
            DailyHrv(ref.minusDays(67), 90.0),
            DailyHrv(ref.minusDays(66), 90.0),
            DailyHrv(ref.minusDays(6), 90.0),
        )
        val trend = hrvTrend(fourteen + recent.filter { it.date != ref.minusDays(6) } + edges, ref)
        assertEquals(15, trend.baselineNights)
    }
}
