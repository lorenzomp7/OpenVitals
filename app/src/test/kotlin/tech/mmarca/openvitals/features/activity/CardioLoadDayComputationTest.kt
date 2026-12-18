package tech.mmarca.openvitals.features.activity

import androidx.health.connect.client.records.ExerciseSessionRecord
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import tech.mmarca.openvitals.domain.insights.CardioLoadDiscipline
import tech.mmarca.openvitals.domain.model.ExerciseData
import tech.mmarca.openvitals.domain.model.HeartRateSample
import tech.mmarca.openvitals.domain.preferences.BodyProfile

class CardioLoadDayComputationTest {
    private val rome = ZoneId.of("Europe/Rome")
    private val day = LocalDate.of(2026, 8, 10)

    private fun workout(start: Instant, end: Instant, type: Int = ExerciseSessionRecord.EXERCISE_TYPE_RUNNING) =
        ExerciseData(
            id = "w-${start.epochSecond}",
            title = null,
            exerciseType = type,
            startTime = start,
            endTime = end,
            durationMs = end.toEpochMilli() - start.toEpochMilli(),
            source = "watch",
        )

    @Test
    fun `a workout across midnight counts only the part inside the day`() {
        val dayStart = day.atStartOfDay(rome).toInstant()
        val dayEnd = day.plusDays(1).atStartOfDay(rome).toInstant()
        val late = workout(dayEnd.minusSeconds(20 * 60L), dayEnd.plusSeconds(40 * 60L))

        val window = late.dayWindow(day, rome)!!
        val next = late.dayWindow(day.plusDays(1), rome)!!

        assertEquals(dayEnd.minusSeconds(20 * 60L), window.start)
        assertEquals(dayEnd, window.end)
        assertEquals(20.0, window.durationMinutes, 1e-9)
        assertEquals(dayEnd, next.start)
        assertEquals(40.0, next.durationMinutes, 1e-9)
        assertTrue(dayStart.isBefore(window.start))
    }

    @Test
    fun `a workout outside the day has no window and does not overlap it`() {
        val dayEnd = day.plusDays(1).atStartOfDay(rome).toInstant()
        val tomorrow = workout(dayEnd.plusSeconds(3_600L), dayEnd.plusSeconds(7_200L))

        assertNull(tomorrow.dayWindow(day, rome))
        assertTrue(listOf(tomorrow).overlappingDay(day, rome).isEmpty())
    }

    @Test
    fun `a day of the clock change is twenty-three hours long`() {
        val springForward = LocalDate.of(2026, 3, 29)
        val dayStart = springForward.atStartOfDay(rome).toInstant()
        val dayEnd = springForward.plusDays(1).atStartOfDay(rome).toInstant()
        val allDay = workout(dayStart.minusSeconds(3_600L), dayEnd.plusSeconds(3_600L))

        assertEquals(23 * 60.0, allDay.dayWindow(springForward, rome)!!.durationMinutes, 1e-9)
    }

    @Test
    fun `overlapping workouts come newest first`() {
        val dayStart = day.atStartOfDay(rome).toInstant()
        val morning = workout(dayStart.plusSeconds(8 * 3_600L), dayStart.plusSeconds(9 * 3_600L))
        val evening = workout(dayStart.plusSeconds(18 * 3_600L), dayStart.plusSeconds(19 * 3_600L))

        assertEquals(listOf(evening, morning), listOf(morning, evening).overlappingDay(day, rome))
    }

    @Test
    fun `a day with a run has heart points and a load that adds up by discipline`() {
        val start = day.atStartOfDay(rome).toInstant().plusSeconds(7 * 3_600L)
        val samples = (0..45).map { HeartRateSample(start.plusSeconds(it * 60L), 150L, source = "watch") }
        val run = workout(start, start.plusSeconds(45 * 60L))

        val result = computeCardioLoadDay(
            date = day,
            steps = null,
            samples = samples,
            workouts = listOf(run),
            restingHeartRate = 60L,
            baselineRestingHeartRate = null,
            observedMaxHeartRate = 190L,
            profile = BodyProfile(),
            zone = rome,
        )

        assertTrue(result.estimate.score > 0)
        assertNotNull(result.heartPoints)
        assertTrue(result.heartPoints!! > 0.0)
        assertEquals(result.estimate.score.toDouble(), result.disciplineLoads.values.sum(), 1e-9)
        assertTrue(result.disciplineLoads.getValue(CardioLoadDiscipline.RUNNING) > 0.0)
    }

    @Test
    fun `a day without data has no points and no load`() {
        val result = computeCardioLoadDay(
            date = day,
            steps = null,
            samples = emptyList(),
            workouts = emptyList(),
            restingHeartRate = null,
            baselineRestingHeartRate = null,
            observedMaxHeartRate = null,
            profile = BodyProfile(),
            zone = rome,
        )

        assertEquals(0, result.estimate.score)
        assertNull(result.heartPoints)
        assertTrue(result.disciplineLoads.isEmpty())
    }
}
