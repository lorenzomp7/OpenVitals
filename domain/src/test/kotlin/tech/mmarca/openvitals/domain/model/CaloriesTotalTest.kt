package tech.mmarca.openvitals.domain.model

import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Total calories are the basal rate plus the active calories, never Health Connect's own sum. */
class CaloriesTotalTest {
    private val day = LocalDate.of(2026, 12, 10)

    @Test fun `the total is the basal rate plus the active calories`() {
        assertEquals(1_685.0, totalCaloriesKcal(1_635.0, 50.0)!!, 0.001)
        assertNull(totalCaloriesKcal(null, 50.0))
        assertNull(totalCaloriesKcal(1_635.0, null))
    }

    @Test fun `a day with both replaces the Health Connect total, which can sit below the basal rate`() {
        val healthConnect = listOf(DailyNutrition(day, hydrationLiters = 0.4, caloriesBurnedKcal = 1_534.0))

        val days = healthConnect.withTotalsFromBmrAndActive(mapOf(day to 50.0), today = day) { 1_635.0 }

        assertEquals(1_685.0, days.single().caloriesBurnedKcal, 0.001)
        assertEquals(CaloriesBurnedSource.ESTIMATED_ACTIVE_AND_BMR, days.single().caloriesBurnedSource)
        assertEquals(0.4, days.single().hydrationLiters, 0.001)
    }

    @Test fun `a day without active calories keeps the Health Connect total and a future day stays empty`() {
        val tomorrow = day.plusDays(1)
        val healthConnect = listOf(DailyNutrition(day, hydrationLiters = 0.0, caloriesBurnedKcal = 1_534.0))

        val days = healthConnect.withTotalsFromBmrAndActive(mapOf(tomorrow to 0.0), today = day) { 1_635.0 }

        assertEquals(listOf(healthConnect.single()), days)
    }

    @Test fun `a day with active calories but no Health Connect bucket gets its total`() {
        val days = emptyList<DailyNutrition>().withTotalsFromBmrAndActive(mapOf(day to 499.0), today = day) { 1_635.0 }

        assertEquals(2_134.0, days.single().caloriesBurnedKcal, 0.001)
        assertEquals(true, days.single().hasCaloriesBurnedData)
    }
}
