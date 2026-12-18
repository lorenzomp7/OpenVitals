package tech.mmarca.openvitals.domain.insights

import androidx.health.connect.client.records.ExerciseSessionRecord
import java.time.Instant
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import tech.mmarca.openvitals.domain.model.HeartRateSample

class CardioLoadDisciplinesTest {
    private val tolerance = 1e-9
    private val start = Instant.parse("2026-08-10T06:00:00Z")

    @Test
    fun `exercise types map to their discipline`() {
        assertEquals(
            CardioLoadDiscipline.RUNNING,
            cardioLoadDisciplineOf(ExerciseSessionRecord.EXERCISE_TYPE_RUNNING),
        )
        assertEquals(
            CardioLoadDiscipline.RUNNING,
            cardioLoadDisciplineOf(ExerciseSessionRecord.EXERCISE_TYPE_RUNNING_TREADMILL),
        )
        assertEquals(
            CardioLoadDiscipline.CYCLING,
            cardioLoadDisciplineOf(ExerciseSessionRecord.EXERCISE_TYPE_BIKING_STATIONARY),
        )
        assertEquals(
            CardioLoadDiscipline.WALKING,
            cardioLoadDisciplineOf(ExerciseSessionRecord.EXERCISE_TYPE_WALKING),
        )
        assertEquals(
            CardioLoadDiscipline.OTHER,
            cardioLoadDisciplineOf(ExerciseSessionRecord.EXERCISE_TYPE_HIKING),
        )
        assertEquals(
            CardioLoadDiscipline.OTHER,
            cardioLoadDisciplineOf(ExerciseSessionRecord.EXERCISE_TYPE_SWIMMING_POOL),
        )
        assertEquals(
            CardioLoadDiscipline.STRENGTH,
            cardioLoadDisciplineOf(ExerciseSessionRecord.EXERCISE_TYPE_WEIGHTLIFTING),
        )
    }

    @Test
    fun `a day scored from heart rate splits by session and sums to the day's load`() {
        val window = CardioLoadTimeWindow(start, start.plusSeconds(50 * 60L))
        val samples = (0..50).map { HeartRateSample(start.plusSeconds(it * 60L), 150L, source = "watch") }
        val estimate = calculateCardioLoad(
            steps = null,
            samples = samples,
            restingHeartRate = 60L,
            baselineRestingHeartRate = null,
            observedMaxHeartRate = null,
            activityWindows = listOf(window),
            explicitMaxHeartRate = 190L,
        )
        assertTrue(estimate.usedTrimp)

        val loads = calculateDisciplineLoads(
            dayEstimate = estimate,
            samples = samples,
            sessions = listOf(DisciplineSession(ExerciseSessionRecord.EXERCISE_TYPE_RUNNING, window)),
            sex = null,
        )

        assertEquals(estimate.score.toDouble(), loads.values.sum(), tolerance)
        assertTrue(loads.getValue(CardioLoadDiscipline.RUNNING) > 0.0)
    }

    @Test
    fun `a movement day is split by session minutes`() {
        val estimate = CardioLoadEstimate(
            score = 10,
            confidence = CardioLoadConfidence.LOW,
            method = CardioLoadMethod.MOVEMENT_FALLBACK,
        )
        val run = CardioLoadTimeWindow(start, start.plusSeconds(30 * 60L))
        val walk = CardioLoadTimeWindow(start.plusSeconds(3_600L), start.plusSeconds(3_600L + 30 * 60L))

        val loads = calculateDisciplineLoads(
            dayEstimate = estimate,
            samples = emptyList(),
            sessions = listOf(
                DisciplineSession(ExerciseSessionRecord.EXERCISE_TYPE_RUNNING, run),
                DisciplineSession(ExerciseSessionRecord.EXERCISE_TYPE_WALKING, walk),
            ),
            sex = null,
        )

        assertEquals(5.0, loads.getValue(CardioLoadDiscipline.RUNNING), tolerance)
        assertEquals(5.0, loads.getValue(CardioLoadDiscipline.WALKING), tolerance)
        assertEquals(10.0, loads.values.sum(), tolerance)
    }

    @Test
    fun `a movement day without workouts is all other`() {
        val estimate = CardioLoadEstimate(
            score = 4,
            confidence = CardioLoadConfidence.LOW,
            method = CardioLoadMethod.MOVEMENT_FALLBACK,
        )

        val loads = calculateDisciplineLoads(estimate, emptyList(), emptyList(), sex = null)

        assertEquals(mapOf(CardioLoadDiscipline.OTHER to 4.0), loads)
    }

    @Test
    fun `a day without data has no load`() {
        val loads = calculateDisciplineLoads(CardioLoadEstimate.NoData, emptyList(), emptyList(), sex = null)

        assertTrue(loads.isEmpty())
    }

    @Test
    fun `a day's total is the sum of its disciplines`() {
        val day = DisciplineLoadDay(
            LocalDate.of(2026, 8, 10),
            mapOf(CardioLoadDiscipline.RUNNING to 30.0, CardioLoadDiscipline.OTHER to 5.0),
        )

        assertEquals(35.0, day.total, tolerance)
    }

    @Test
    fun `overlapping sessions are scaled down so the parts equal the day's load`() {
        val run = CardioLoadTimeWindow(start, start.plusSeconds(40 * 60L))
        val ride = CardioLoadTimeWindow(start.plusSeconds(20 * 60L), start.plusSeconds(60 * 60L))
        val samples = (0..60).map { HeartRateSample(start.plusSeconds(it * 60L), 150L, source = "watch") }
        val estimate = calculateCardioLoad(
            steps = null,
            samples = samples,
            restingHeartRate = 60L,
            baselineRestingHeartRate = null,
            observedMaxHeartRate = null,
            activityWindows = listOf(run, ride),
            explicitMaxHeartRate = 190L,
        )
        assertTrue(estimate.usedTrimp)
        fun sessionTrimp(window: CardioLoadTimeWindow) = calculateCardioLoad(
            steps = null,
            samples = samples,
            restingHeartRate = 60L,
            baselineRestingHeartRate = null,
            observedMaxHeartRate = null,
            activityWindows = listOf(window),
            explicitMaxHeartRate = 190L,
            onlyInsideActivityWindows = true,
        ).trimpScore ?: 0.0
        // The minutes shared by the two sessions count twice when each is scored alone.
        assertTrue(sessionTrimp(run) + sessionTrimp(ride) > estimate.score.toDouble())

        val loads = calculateDisciplineLoads(
            dayEstimate = estimate,
            samples = samples,
            sessions = listOf(
                DisciplineSession(ExerciseSessionRecord.EXERCISE_TYPE_RUNNING, run),
                DisciplineSession(ExerciseSessionRecord.EXERCISE_TYPE_BIKING, ride),
            ),
            sex = null,
        )

        assertEquals(estimate.score.toDouble(), loads.values.sum(), tolerance)
        assertTrue(loads.getValue(CardioLoadDiscipline.RUNNING) > 0.0)
        assertTrue(loads.getValue(CardioLoadDiscipline.CYCLING) > 0.0)
        assertTrue(CardioLoadDiscipline.OTHER !in loads)
    }
}
