package tech.mmarca.openvitals.features.activity

import androidx.health.connect.client.records.ExerciseSessionRecord
import java.time.LocalDate
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import tech.mmarca.openvitals.core.period.WeekPeriodMode
import tech.mmarca.openvitals.domain.insights.CardioLoadConfidence
import tech.mmarca.openvitals.domain.insights.CardioLoadDiscipline
import tech.mmarca.openvitals.domain.insights.CardioLoadEstimate
import tech.mmarca.openvitals.domain.insights.CardioLoadMethod
import tech.mmarca.openvitals.domain.insights.DisciplineLoadDay
import tech.mmarca.openvitals.domain.model.ExerciseData
import tech.mmarca.openvitals.domain.model.HeartRateSample
import tech.mmarca.openvitals.domain.preferences.BodyProfile

class CardioLoadInsightsTest {
    private val today = LocalDate.of(2026, 8, 31)

    private fun day(date: LocalDate, heartPoints: Double? = null) = ActivityOverviewDay(
        date = date,
        cardioLoadScore = CardioLoadEstimate(
            score = 10,
            confidence = CardioLoadConfidence.LOW,
            method = CardioLoadMethod.MOVEMENT_FALLBACK,
        ),
        heartPoints = heartPoints,
        disciplineLoads = mapOf(CardioLoadDiscipline.RUNNING to 10.0),
    )

    private val days = (0 until 30).map { day(today.minusDays(29L - it)) }

    private val older = (0 until 60).map {
        DisciplineLoadDay(today.minusDays(89L - it), mapOf(CardioLoadDiscipline.RUNNING to 10.0))
    }

    @Test
    fun `the weekly target and the form use the same daily load of a computed day`() {
        val zone = ZoneId.of("Europe/Rome")
        val start = today.atStartOfDay(zone).toInstant().plusSeconds(7 * 3_600L)
        val end = start.plusSeconds(45 * 60L)
        val run = ExerciseData(
            id = "run",
            title = null,
            exerciseType = ExerciseSessionRecord.EXERCISE_TYPE_RUNNING,
            startTime = start,
            endTime = end,
            durationMs = 45 * 60_000L,
            source = "watch",
        )
        val samples = (0..45).map { HeartRateSample(start.plusSeconds(it * 60L), 150L, source = "watch") }
        val computed = computeCardioLoadDay(
            date = today,
            steps = null,
            samples = samples,
            workouts = listOf(run),
            restingHeartRate = 60L,
            baselineRestingHeartRate = null,
            observedMaxHeartRate = 190L,
            profile = BodyProfile(),
            zone = zone,
        )
        assertTrue(computed.estimate.usedTrimp)
        assertTrue(computed.estimate.score > 0)
        assertEquals(computed.estimate.score.toDouble(), computed.disciplineLoads.values.sum(), 1e-9)
        val loadedDay = ActivityOverviewDay(
            date = today,
            cardioLoadScore = computed.estimate,
            heartPoints = computed.heartPoints,
            disciplineLoads = computed.disciplineLoads,
        )

        val insights = buildCardioLoadInsights(
            days.dropLast(1) + loadedDay,
            older,
            today,
            WeekPeriodMode.LAST_7_DAYS,
        )

        // The week's other six days hold 10 each in the fixture; today holds the computed load.
        assertEquals(60.0 + computed.estimate.score, insights.weeklyLoadTarget.lastSevenDaysLoad, 1e-9)
        assertEquals(computed.estimate.score.toDouble(), insights.trainingForm!!.latest.load, 1e-9)
    }

    @Test
    fun `without the older days there is no form yet`() {
        val insights = buildCardioLoadInsights(days, null, today, WeekPeriodMode.LAST_7_DAYS)

        assertNull(insights.trainingForm)
        assertEquals(70.0, insights.weeklyLoadTarget.lastSevenDaysLoad, 1e-9)
    }

    @Test
    fun `heart points need heart rate in the week`() {
        assertNull(buildCardioLoadInsights(days, null, today, WeekPeriodMode.LAST_7_DAYS).heartPoints)

        val withPoints = days.dropLast(1) + day(today, heartPoints = 25.0)
        val insights = buildCardioLoadInsights(withPoints, null, today, WeekPeriodMode.LAST_7_DAYS)

        assertEquals(25.0, insights.heartPoints!!.total, 1e-9)
        assertNotNull(insights.heartPoints)
    }
}
