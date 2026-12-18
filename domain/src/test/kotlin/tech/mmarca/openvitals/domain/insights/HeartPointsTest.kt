package tech.mmarca.openvitals.domain.insights

import java.time.Instant
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import tech.mmarca.openvitals.domain.model.HeartRateSample

class HeartPointsTest {
    private val tolerance = 1e-6
    private val firstDay = LocalDate.of(2026, 8, 3)

    /** 31 samples a minute apart at one rate: 30 minutes. */
    private fun halfHour(bpm: Long): List<HeartRateSample> {
        val start = Instant.parse("2026-08-03T10:00:00Z")
        return (0..30).map { HeartRateSample(start.plusSeconds(it * 60L), bpm, source = "watch") }
    }

    private fun points(bpm: Long): Double? = calculateDailyHeartPoints(halfHour(bpm), 60L, 160L)

    private fun week(vararg values: Double?): List<HeartPointsDay> =
        values.mapIndexed { index, value -> HeartPointsDay(firstDay.plusDays(index.toLong()), value) }

    @Test
    fun `the curve passes through its anchors`() {
        assertEquals(0.0, heartPointsPerMinute(0.30), tolerance)
        assertEquals(0.0, heartPointsPerMinute(0.40), tolerance)
        assertEquals(0.10, heartPointsPerMinute(0.44), tolerance)
        assertEquals(2.0 / 3.0, heartPointsPerMinute(0.73), tolerance)
        assertEquals(4.0 / 3.0, heartPointsPerMinute(0.83), tolerance)
        assertEquals(2.0, heartPointsPerMinute(1.0), tolerance)
        assertEquals(0.383333, heartPointsPerMinute(0.585), tolerance)
    }

    @Test
    fun `half an hour at a steady rate gives the expected points`() {
        assertEquals(20.0, points(133)!!, tolerance)
        assertEquals(40.0, points(143)!!, tolerance)
        assertEquals(3.0, points(104)!!, tolerance)
        assertEquals(0.0, points(100)!!, tolerance)
        assertEquals(60.0, points(160)!!, tolerance)
    }

    @Test
    fun `below forty percent of the reserve is zero points, not missing`() {
        assertEquals(0.0, points(90)!!, tolerance)
    }

    @Test
    fun `unusable heart rate gives null`() {
        assertNull(calculateDailyHeartPoints(emptyList(), 60L, 160L))
        assertNull(calculateDailyHeartPoints(halfHour(133), null, 160L))
        assertNull(calculateDailyHeartPoints(halfHour(133), 60L, null))
        assertNull(calculateDailyHeartPoints(halfHour(133), 160L, 160L))
        assertNull(calculateDailyHeartPoints(halfHour(133), 170L, 160L))
        val start = Instant.parse("2026-08-03T10:00:00Z")
        val sparse = listOf(
            HeartRateSample(start, 133L, source = "watch"),
            HeartRateSample(start.plusSeconds(6 * 60L), 133L, source = "watch"),
        )
        assertNull(calculateDailyHeartPoints(sparse, 60L, 160L))
    }

    @Test
    fun `a week sums its days and says what expires tomorrow`() {
        val result = calculateHeartPointsWeek(week(20.0, 40.0, 3.0, 0.0, 60.0, 20.0, 20.0), firstDay.plusDays(6))!!

        assertEquals(163.0, result.total, tolerance)
        assertEquals(20.0, result.expiringTomorrow, tolerance)
        assertEquals(0.0, result.remainingToGoalToday, tolerance)
        assertEquals(100.0, result.goal, tolerance)
        assertEquals(7, result.days.size)
        assertEquals(firstDay, result.days.first().date)
    }

    @Test
    fun `the window slides with today`() {
        val days = week(20.0, 40.0, 3.0, 0.0, 60.0, 20.0, 20.0, 40.0)

        val sixth = calculateHeartPointsWeek(days, firstDay.plusDays(6))!!
        val seventh = calculateHeartPointsWeek(days, firstDay.plusDays(7))!!

        assertEquals(163.0, sixth.total, tolerance)
        assertEquals(183.0, seventh.total, tolerance)
        assertEquals(7, seventh.days.size)
        assertEquals(firstDay.plusDays(1), seventh.days.first().date)
    }

    @Test
    fun `the projection drops the days that expire, with no new points`() {
        val result = calculateHeartPointsWeek(
            week(20.0, 40.0, 3.0, 0.0, 60.0, 20.0, 20.0, 40.0),
            firstDay.plusDays(6),
        )!!

        assertEquals(
            listOf(143.0, 103.0, 100.0, 100.0, 40.0, 20.0, 0.0),
            result.projection.map { it.total },
        )
        assertEquals(firstDay.plusDays(7), result.projection.first().date)
        assertEquals(firstDay.plusDays(13), result.projection.last().date)
    }

    @Test
    fun `points still to earn today are what is missing from the goal`() {
        val result = calculateHeartPointsWeek(
            week(null, null, null, null, null, null, 20.0),
            firstDay.plusDays(6),
        )!!

        assertEquals(80.0, result.remainingToGoalToday, tolerance)
    }

    @Test
    fun `a week without any heart rate is insufficient`() {
        assertNull(calculateHeartPointsWeek(week(null, null, null, null, null, null, null), firstDay.plusDays(6)))
        assertNotNull(calculateHeartPointsWeek(week(null, null, null, null, null, null, 0.0), firstDay.plusDays(6)))
    }

    @Test
    fun `samples out of order or twice at the same time give the same points`() {
        val ordered = halfHour(133)
        val shuffled = (ordered.reversed() + ordered.take(5))

        assertEquals(20.0, calculateDailyHeartPoints(shuffled, 60L, 160L)!!, tolerance)
    }

    @Test
    fun `a gap of exactly five minutes still counts and a longer one does not`() {
        val start = Instant.parse("2026-08-03T10:00:00Z")
        val five = listOf(
            HeartRateSample(start, 133L, source = "watch"),
            HeartRateSample(start.plusSeconds(5 * 60L), 133L, source = "watch"),
        )

        assertEquals(5.0 * 2.0 / 3.0, calculateDailyHeartPoints(five, 60L, 160L)!!, tolerance)
    }

    @Test
    fun `heart rate only outside the seven days is not enough`() {
        val days = week(20.0, null, null, null, null, null, null)

        assertNull(calculateHeartPointsWeek(days, firstDay.plusDays(7)))
    }

    @Test
    fun `a week with a day without heart rate still sums the others`() {
        val result = calculateHeartPointsWeek(week(null, 40.0, null, 3.0, null, null, 20.0), firstDay.plusDays(6))!!

        assertEquals(63.0, result.total, tolerance)
        assertEquals(0.0, result.expiringTomorrow, tolerance)
        assertNull(result.days.first().points)
    }
}
