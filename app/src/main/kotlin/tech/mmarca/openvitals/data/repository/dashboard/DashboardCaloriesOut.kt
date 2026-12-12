package tech.mmarca.openvitals.data.repository.dashboard

import java.time.LocalDate
import tech.mmarca.openvitals.healthconnect.EstimatedBmr
import tech.mmarca.openvitals.domain.model.CaloriesBurnedSource
import tech.mmarca.openvitals.domain.model.DailyNutrition
import tech.mmarca.openvitals.domain.model.totalCaloriesKcal

/**
 * The total-calories tile's day: the basal rate plus the active calories, the same steps and
 * activities the active-calories tile shows; without a BMR reading, the profile's estimate, as the
 * BMR tile shows. When the tile is hidden or either is missing, the total Health Connect gave.
 */
internal fun dashboardCaloriesOut(
    wanted: Boolean,
    date: LocalDate,
    bmrKcalPerDay: Double?,
    activeKcal: Double?,
    recorded: DailyNutrition?,
): DailyNutrition? {
    if (!wanted) return recorded
    val total = totalCaloriesKcal(bmrKcalPerDay ?: EstimatedBmr.kcalPerDay, activeKcal) ?: return recorded
    return DailyNutrition(
        date = date,
        hydrationLiters = 0.0,
        caloriesBurnedKcal = total,
        caloriesBurnedSource = CaloriesBurnedSource.ESTIMATED_ACTIVE_AND_BMR,
    )
}
