package tech.mmarca.openvitals.domain.insights

import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class WeeklyLoadTargetTest {
    private val tolerance = 1e-6
    private val firstDay = LocalDate.of(2026, 7, 1)
    private val today = firstDay.plusDays(27)

    /** 28 days from [firstDay], each with the load [loadOf] gives it. */
    private fun month(hasData: (Int) -> Boolean = { true }, loadOf: (Int) -> Double): List<DailyLoad> =
        (0 until 28).map { DailyLoad(firstDay.plusDays(it.toLong()), loadOf(it), hasData(it)) }

    @Test
    fun `a steady month is maintaining`() {
        val target = calculateWeeklyLoadTarget(month { 10.0 }, today)

        assertEquals(70.0, target.lastSevenDaysLoad, tolerance)
        assertEquals(70.0, target.weeklyAverageLoad, tolerance)
        assertEquals(1.0, target.ratio!!, tolerance)
        assertEquals(TrainingLoadStatus.MAINTAINING, target.status)
        assertEquals(56.0, target.recommendedMin!!, tolerance)
        assertEquals(91.0, target.recommendedMax!!, tolerance)
        assertEquals(28, target.daysWithData)
    }

    @Test
    fun `a week well above the average is a risk of overtraining`() {
        val target = calculateWeeklyLoadTarget(month { if (it >= 21) 20.0 else 10.0 }, today)

        assertEquals(140.0, target.lastSevenDaysLoad, tolerance)
        assertEquals(87.5, target.weeklyAverageLoad, tolerance)
        assertEquals(1.6, target.ratio!!, tolerance)
        assertEquals(TrainingLoadStatus.OVERREACHING_RISK, target.status)
        assertEquals(70.0, target.recommendedMin!!, tolerance)
        assertEquals(113.75, target.recommendedMax!!, tolerance)
    }

    @Test
    fun `a week a little above the average is improving`() {
        val target = calculateWeeklyLoadTarget(month { if (it >= 21) 12.0 else 10.0 }, today)

        assertEquals(84.0 / 73.5, target.ratio!!, tolerance)
        assertEquals(TrainingLoadStatus.IMPROVING, target.status)
    }

    @Test
    fun `a week without load is under-training`() {
        val target = calculateWeeklyLoadTarget(month { if (it >= 21) 0.0 else 10.0 }, today)

        assertEquals(0.0, target.ratio!!, tolerance)
        assertEquals(TrainingLoadStatus.UNDERTRAINING, target.status)
    }

    @Test
    fun `fewer than fourteen days with data gives no status`() {
        val thirteen = calculateWeeklyLoadTarget(month(hasData = { it >= 15 }) { 10.0 }, today)

        assertEquals(13, thirteen.daysWithData)
        assertNull(thirteen.status)
        assertNull(thirteen.ratio)
        assertNull(thirteen.recommendedMin)
        assertNull(thirteen.recommendedMax)

        val fourteen = calculateWeeklyLoadTarget(month(hasData = { it >= 14 }) { 10.0 }, today)

        assertEquals(14, fourteen.daysWithData)
        assertNotNull(fourteen.status)
    }

    @Test
    fun `days that are missing count as zero load`() {
        val days = month { 10.0 }.filter { it.date != today }

        val target = calculateWeeklyLoadTarget(days, today)

        assertEquals(60.0, target.lastSevenDaysLoad, tolerance)
        assertEquals(27, target.daysWithData)
    }

    @Test
    fun `days with data but no load at all give no status`() {
        val target = calculateWeeklyLoadTarget(month { 0.0 }, today)

        assertEquals(28, target.daysWithData)
        assertNull(target.ratio)
        assertNull(target.status)
        assertNull(target.recommendedMin)
    }

    @Test
    fun `no days at all give an empty target`() {
        val target = calculateWeeklyLoadTarget(emptyList(), today)

        assertEquals(0, target.daysWithData)
        assertEquals(0.0, target.lastSevenDaysLoad, tolerance)
        assertNull(target.status)
    }

    @Test
    fun `a ratio of exactly one point three is still improving`() {
        // 28-day total 4 x 70 = 280 with the last week at 91: ratio 91 / 70 = 1.3.
        val target = calculateWeeklyLoadTarget(
            month { if (it >= 21) 13.0 else (280.0 - 91.0) / 21.0 },
            today,
        )

        assertEquals(1.3, target.ratio!!, tolerance)
        assertEquals(TrainingLoadStatus.IMPROVING, target.status)
    }

    @Test
    fun `a ratio of exactly zero point eight is still maintaining`() {
        // Last week 7 x 9 = 63, the 21 days before 21 x 12 = 252: average 315 / 4, ratio 63 / 78.75 = 0.8.
        val target = calculateWeeklyLoadTarget(month { if (it >= 21) 9.0 else 12.0 }, today)

        assertEquals(0.8, target.ratio!!, tolerance)
        assertEquals(TrainingLoadStatus.MAINTAINING, target.status)
    }
}
