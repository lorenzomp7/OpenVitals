package tech.mmarca.openvitals.domain.dashboard

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import tech.mmarca.openvitals.domain.insights.CardioLoadConfidence
import tech.mmarca.openvitals.domain.model.CaloriesBurnedSource
import tech.mmarca.openvitals.domain.model.DashboardData
import tech.mmarca.openvitals.domain.model.DashboardMetric
import tech.mmarca.openvitals.domain.dashboard.DashboardAggregator.medianLongOrNull
import tech.mmarca.openvitals.domain.model.DashboardWeeklyCardioLoad
import tech.mmarca.openvitals.domain.model.DashboardWeeklyCardioLoadTargetSource
import java.time.LocalDate

class DashboardAggregatorTest {

    @Test fun `merge derived projection keeps base calories unless estimated projection loaded`() {
        val base = DashboardData(
            date = LocalDate.of(2026, 6, 1),
            caloriesKcal = 100.0,
            caloriesKcalSource = CaloriesBurnedSource.NO_DATA,
        )
        val projection = DashboardData(
            date = LocalDate.of(2026, 6, 1),
            caloriesKcal = 456.0,
            caloriesKcalSource = CaloriesBurnedSource.ESTIMATED_ACTIVE_AND_BMR,
            loadedMetrics = setOf(DashboardMetric.CALORIES_OUT),
        )

        val merged = DashboardAggregator.mergeDerivedDashboardProjection(base, projection)

        assertEquals(456.0, merged.caloriesKcal, 0.01)
        assertEquals(CaloriesBurnedSource.ESTIMATED_ACTIVE_AND_BMR, merged.caloriesKcalSource)
        assertEquals(setOf(DashboardMetric.CALORIES_OUT), merged.loadedMetrics)
    }

    @Test fun `median long returns middle value`() {
        assertEquals(5L, listOf(1L, 5L, 9L).medianLongOrNull())
        assertNull(emptyList<Long>().medianLongOrNull())
    }

    @Test fun `a month's cardio goal is the weekly goal for each of its weeks`() {
        assertEquals(105, DashboardAggregator.periodCardioTarget(weeklyTarget = 105, days = 7))
        // 30 days hold 4.3 weeks: 105 × 30 / 7 = 450.
        assertEquals(450, DashboardAggregator.periodCardioTarget(weeklyTarget = 105, days = 30))
        assertEquals(420, DashboardAggregator.periodCardioTarget(weeklyTarget = 105, days = 28))
    }

    @Test fun `the toggle measures the week against the whole goal, readiness against the share due`() {
        val load = DashboardWeeklyCardioLoad(
            currentScore = 500,
            targetScore = 430,
            goalScore = 1_000,
            todayScore = 100,
            confidence = CardioLoadConfidence.MEDIUM,
            targetSource = DashboardWeeklyCardioLoadTargetSource.USER_GOAL,
        )

        assertEquals(50, load.progressPercent)
        assertEquals(10, load.todayProgressPercent)
    }
}
