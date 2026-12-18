package tech.mmarca.openvitals.features.activity

import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import tech.mmarca.openvitals.core.period.WeekPeriodMode
import tech.mmarca.openvitals.domain.insights.CardioLoadConfidence
import tech.mmarca.openvitals.domain.insights.CardioLoadDiscipline
import tech.mmarca.openvitals.domain.insights.CardioLoadEstimate
import tech.mmarca.openvitals.domain.insights.CardioLoadMethod
import tech.mmarca.openvitals.domain.insights.DisciplineLoadDay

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
    fun `the weekly target and the form use the same daily load`() {
        val insights = buildCardioLoadInsights(days, older, today, WeekPeriodMode.LAST_7_DAYS)

        assertEquals(70.0, insights.weeklyLoadTarget.lastSevenDaysLoad, 1e-9)
        val form = insights.trainingForm!!
        assertEquals(days.last().cardioLoad.toDouble(), form.latest.load, 1e-9)
        assertEquals(90 * 10.0, form.weeks.sumOf { it.loads.values.sum() }, 1e-9)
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
