package tech.mmarca.openvitals.features.heart

import com.google.common.truth.Truth.assertThat
import java.time.LocalDate
import org.junit.Test
import tech.mmarca.openvitals.core.period.DatePeriod
import tech.mmarca.openvitals.domain.model.DailyHrv

/** The numbers the HRV period chart draws, before any pixel is. */
class HrvTrendChartDataTest {

    private val today: LocalDate = LocalDate.of(2026, 6, 10)

    /** A week ending today, with 66 steady nights before it so every day has a band. */
    private val week = DatePeriod(today.minusDays(6), today)

    private fun steadyHistory(from: LocalDate, to: LocalDate, ms: Double = 50.0): List<DailyHrv> =
        generateSequence(from) { it.plusDays(1).takeIf { next -> !next.isAfter(to) } }
            .map { DailyHrv(it, if (it.dayOfMonth % 2 == 0) ms * 0.9 else ms * 1.1) }
            .toList()

    @Test
    fun everyDayWithHistoryGetsABandAndAMean() {
        val nightly = steadyHistory(today.minusDays(80), today)

        val data = hrvTrendChartData(nightly, week, today)

        assertThat(data.nightly).hasSize(7)
        assertThat(data.sevenDay).hasSize(7)
        assertThat(data.band).hasSize(7)
        data.band.forEach { assertThat(it.low).isLessThan(it.high) }
        // The band follows the days across the week: first slot to last.
        assertThat(data.band.first().xFraction).isWithin(1e-6f).of(0.5f / 7)
        assertThat(data.band.last().xFraction).isWithin(1e-6f).of(6.5f / 7)
        assertThat(data.missingXFractions).isEmpty()
    }

    @Test
    fun theSevenDayMeanIsTheGeometricMeanOfTheLastSevenNights() {
        val nightly = steadyHistory(today.minusDays(80), today.minusDays(7)) +
            (0L..6L).map { DailyHrv(today.minusDays(it), 40.0) }

        val data = hrvTrendChartData(nightly, week, today)

        assertThat(data.sevenDay.last().value).isWithin(1e-9).of(40.0)
        assertThat(data.sevenDay.last().date).isEqualTo(today)
    }

    @Test
    fun aDayWithoutAReadingIsMarkedAndLeavesTheLineGap() {
        val missing = today.minusDays(3)
        val nightly = steadyHistory(today.minusDays(80), today).filter { it.date != missing }

        val data = hrvTrendChartData(nightly, week, today)

        assertThat(data.nightly.map { it.date }).doesNotContain(missing)
        assertThat(data.nightly).hasSize(6)
        // Day 3 of 0..6 is the fourth slot.
        assertThat(data.missingXFractions).hasSize(1)
        assertThat(data.missingXFractions.single()).isWithin(1e-6f).of(3.5f / 7)
        // The mean still has a value there: the nights around it carry it.
        assertThat(data.sevenDay.map { it.date }).contains(missing)
    }

    @Test
    fun futureDaysOfThePeriodAreNeitherPlottedNorMarked() {
        val period = DatePeriod(today.minusDays(3), today.plusDays(3))
        val nightly = steadyHistory(today.minusDays(80), today)

        val data = hrvTrendChartData(nightly, period, today)

        assertThat(data.nightly.map { it.date }.maxOrNull()).isEqualTo(today)
        assertThat(data.sevenDay.map { it.date }.maxOrNull()).isEqualTo(today)
        assertThat(data.band).hasSize(4)
        assertThat(data.missingXFractions).isEmpty()
        // Today sits in the fourth slot of seven, the future days keep their empty tail.
        assertThat(data.band.last().xFraction).isWithin(1e-6f).of(3.5f / 7)
    }

    @Test
    fun aPeriodEntirelyInTheFutureIsEmpty() {
        val data = hrvTrendChartData(
            steadyHistory(today.minusDays(80), today),
            DatePeriod(today.plusDays(1), today.plusDays(7)),
            today,
        )

        assertThat(data.nightly).isEmpty()
        assertThat(data.sevenDay).isEmpty()
        assertThat(data.band).isEmpty()
        assertThat(data.missingXFractions).isEmpty()
    }

    @Test
    fun withoutFourteenNightsThereIsAMeanButNoBand() {
        val nightly = (0L..9L).map { DailyHrv(today.minusDays(it), 50.0) }

        val data = hrvTrendChartData(nightly, week, today)

        assertThat(data.band).isEmpty()
        assertThat(data.sevenDay).isNotEmpty()
    }

    @Test
    fun aDaytimeValueIsPlottedButNotAveraged() {
        val nightly = steadyHistory(today.minusDays(80), today.minusDays(1)) +
            DailyHrv(today, 200.0, isDaytime = true)

        val data = hrvTrendChartData(nightly, week, today)

        assertThat(data.nightly.last().value).isEqualTo(200.0)
        // Today's mean is the last six nights', not pulled up by the daytime reading.
        assertThat(data.sevenDay.last().value).isLessThan(100.0)
    }
}
