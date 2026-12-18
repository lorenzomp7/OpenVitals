package tech.mmarca.openvitals.domain.insights

import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.sqrt
import org.junit.Test

class PersonalBaselineTest {

    private val referenceDate: LocalDate = LocalDate.of(2026, 5, 23)

    /** One value per day, the day before [referenceDate] first and going back. */
    private fun series(vararg values: Double): List<BaselineValue> =
        values.mapIndexed { index, value ->
            BaselineValue(referenceDate.minusDays(index + 1L), value)
        }

    private val sevenValues = doubleArrayOf(8.0, 10.0, 12.0, 8.0, 10.0, 12.0, 10.0)

    private val fourteenValues = DoubleArray(14) { if (it % 2 == 0) 8.0 else 12.0 }

    @Test
    fun calculatesTrailingWindowAverages() {
        val values = (1..90).map { offset ->
            BaselineValue(referenceDate.minusDays(offset.toLong()), 10.0)
        } + BaselineValue(referenceDate.minusDays(91), 1_000.0)

        val insight = personalBaselineInsight(
            currentValue = 12.0,
            values = values,
            referenceDate = referenceDate,
        )

        assertNotNull(insight)
        val summaries = checkNotNull(insight).summaries.associateBy { it.windowDays }
        assertEquals(10.0, checkNotNull(summaries[30]).average, 0.0001)
        assertEquals(10.0, checkNotNull(summaries[60]).average, 0.0001)
        assertEquals(10.0, checkNotNull(summaries[90]).average, 0.0001)
        assertEquals(30, insight.primarySummary.windowDays)
        assertEquals(30, insight.primarySummary.sampleCount)
    }

    @Test
    fun aTodayExtremeDoesNotMoveItsOwnAverage() {
        val values = (1..30).map { offset ->
            BaselineValue(referenceDate.minusDays(offset.toLong()), 10.0)
        } + BaselineValue(referenceDate, 1_000.0)

        val insight = checkNotNull(
            personalBaselineInsight(
                currentValue = 1_000.0,
                values = values,
                referenceDate = referenceDate,
            ),
        )

        assertEquals(10.0, insight.primarySummary.average, 0.0001)
        assertEquals(30, insight.primarySummary.sampleCount)
    }

    @Test
    fun fiveSamplesNeverReadUnusual() {
        val insight = checkNotNull(
            personalBaselineInsight(
                currentValue = 100.0,
                values = series(8.0, 10.0, 12.0, 10.0, 10.0),
                referenceDate = referenceDate,
                windows = listOf(30),
            ),
        )

        assertEquals(BaselineStatus.BUILDING, insight.status)
        assertEquals(5, insight.primarySummary.sampleCount)
    }

    @Test
    fun sevenToThirteenSamplesAllowAboveBelowButNotUnusual() {
        val high = checkNotNull(
            personalBaselineInsight(
                currentValue = 100.0,
                values = series(*sevenValues),
                referenceDate = referenceDate,
                windows = listOf(30),
            ),
        )
        val low = checkNotNull(
            personalBaselineInsight(
                currentValue = -100.0,
                values = series(*sevenValues),
                referenceDate = referenceDate,
                windows = listOf(30),
                includeNonPositive = true,
            ),
        )

        assertEquals(BaselineStatus.ABOVE, high.status)
        assertEquals(BaselineStatus.BELOW, low.status)
        assertEquals(7, high.primarySummary.sampleCount)
    }

    @Test
    fun fourteenSamplesAllowUnusual() {
        val insight = checkNotNull(
            personalBaselineInsight(
                currentValue = 100.0,
                values = series(*fourteenValues),
                referenceDate = referenceDate,
                windows = listOf(30),
            ),
        )

        assertEquals(BaselineStatus.UNUSUAL_HIGH, insight.status)
    }

    @Test
    fun usesSampleStandardDeviation() {
        val insight = checkNotNull(
            personalBaselineInsight(
                currentValue = 10.0,
                values = series(*sevenValues),
                referenceDate = referenceDate,
                windows = listOf(30),
            ),
        )

        // Squared distances from the mean of 10 add up to 16; n - 1 = 6.
        assertEquals(sqrt(16.0 / 6.0), insight.primarySummary.standardDeviation, 0.0001)
        assertEquals(10.0 - sqrt(16.0 / 6.0), insight.primarySummary.usualLow, 0.0001)
        assertEquals(10.0 + sqrt(16.0 / 6.0), insight.primarySummary.usualHigh, 0.0001)
    }

    @Test
    fun primaryWindowIsShortestWithEnoughSamples() {
        // 8 days in the last 30; 40 more between day 31 and day 60.
        val values = (1..8).map { BaselineValue(referenceDate.minusDays(it.toLong()), 10.0) } +
            (31..60).map { BaselineValue(referenceDate.minusDays(it.toLong()), 20.0) }

        val insight = checkNotNull(
            personalBaselineInsight(
                currentValue = 10.0,
                values = values,
                referenceDate = referenceDate,
            ),
        )

        assertEquals(30, insight.primarySummary.windowDays)
        assertEquals(8, insight.primarySummary.sampleCount)

        val sparse = checkNotNull(
            personalBaselineInsight(
                currentValue = 10.0,
                values = (1..3).map { BaselineValue(referenceDate.minusDays(it.toLong()), 10.0) } +
                    (31..60).map { BaselineValue(referenceDate.minusDays(it.toLong()), 20.0) },
                referenceDate = referenceDate,
            ),
        )
        assertEquals(60, sparse.primarySummary.windowDays)
        assertEquals(33, sparse.primarySummary.sampleCount)
    }

    @Test
    fun logScaleComparesInLn() {
        val values = series(20.0, 40.0, 80.0, 20.0, 40.0, 80.0, 40.0)
        val insight = checkNotNull(
            personalBaselineInsight(
                currentValue = 40.0,
                values = values,
                referenceDate = referenceDate,
                windows = listOf(30),
                logScale = true,
            ),
        )

        // Geometric mean of 20, 40, 80, 20, 40, 80, 40 is exactly 40.
        assertEquals(40.0, insight.primarySummary.average, 0.0001)
        val logs = values.map { ln(it.value) }
        val mean = logs.average()
        val sd = sqrt(logs.sumOf { (it - mean) * (it - mean) } / 6.0)
        assertEquals(exp(mean - sd), insight.primarySummary.usualLow, 0.0001)
        assertEquals(exp(mean + sd), insight.primarySummary.usualHigh, 0.0001)
        assertEquals(BaselineStatus.USUAL, insight.status)
    }

    @Test
    fun marksValuesInsideStandardDeviationAsUsual() {
        val insight = personalBaselineInsight(
            currentValue = 11.0,
            values = series(*sevenValues),
            referenceDate = referenceDate,
            windows = listOf(30),
        )

        assertEquals(BaselineStatus.USUAL, checkNotNull(insight).status)
    }

    @Test
    fun marksValuesOutsideUsualRangeButBelowAnomalyThreshold() {
        val insight = personalBaselineInsight(
            currentValue = 14.0,
            values = series(*fourteenValues),
            referenceDate = referenceDate,
            windows = listOf(30),
        )

        // Standard deviation is about 2.08, so 14 is 1.9 SD above 10.
        assertEquals(BaselineStatus.ABOVE, checkNotNull(insight).status)
    }

    @Test
    fun marksTwoStandardDeviationsAsAnomaly() {
        val insight = personalBaselineInsight(
            currentValue = 15.0,
            values = series(*fourteenValues),
            referenceDate = referenceDate,
            windows = listOf(30),
        )

        assertEquals(BaselineStatus.UNUSUAL_HIGH, checkNotNull(insight).status)
    }

    @Test
    fun dropsZeroAndNegativeDaysByDefault() {
        // A zero day on a count metric is a day nothing was logged.
        val insight = checkNotNull(
            personalBaselineInsight(
                currentValue = 0.3,
                values = series(-0.2, 0.0, 0.1, 0.3, 0.5, 0.1, 0.3, 0.5, 0.3),
                referenceDate = referenceDate,
                windows = listOf(30),
            ),
        )

        assertEquals(7, insight.primarySummary.sampleCount)
        assertEquals(0.3, insight.primarySummary.average, 0.0001)
    }

    @Test
    fun keepsZeroAndNegativeDaysForASignedMetric() {
        // A skin temperature variation below its baseline is a reading, not a gap.
        val insight = checkNotNull(
            personalBaselineInsight(
                currentValue = -0.4,
                values = series(-0.2, 0.0, 0.1, 0.3, 0.5, 0.1, 0.3, 0.5, 0.3),
                referenceDate = referenceDate,
                windows = listOf(30),
                includeNonPositive = true,
            ),
        )

        assertEquals(9, insight.primarySummary.sampleCount)
        assertEquals(1.9 / 9.0, insight.primarySummary.average, 0.0001)
        assertEquals(-0.4 - 1.9 / 9.0, insight.deviation, 0.0001)
        assertEquals(BaselineStatus.BELOW, insight.status)
    }

    @Test
    fun returnsNullWhenThereAreNoSamples() {
        val insight = personalBaselineInsight(
            currentValue = 11.0,
            values = listOf(BaselineValue(referenceDate, 10.0)),
            referenceDate = referenceDate,
            windows = listOf(30),
        )

        assertNull(insight)
    }
}
