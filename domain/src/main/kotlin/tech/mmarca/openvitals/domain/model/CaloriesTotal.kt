package tech.mmarca.openvitals.domain.model

import java.time.LocalDate

/**
 * A day's total calories: its basal rate plus its active calories (steps and activities).
 * Null when either is missing.
 */
fun totalCaloriesKcal(bmrKcalPerDay: Double?, activeKcal: Double?): Double? =
    if (bmrKcalPerDay != null && activeKcal != null) bmrKcalPerDay + activeKcal else null

/**
 * Each day's total as its basal rate plus its active calories. A day missing one of the two
 * keeps the total Health Connect gave; days after [today] are left as they are.
 */
fun List<DailyNutrition>.withTotalsFromBmrAndActive(
    activeKcalByDate: Map<LocalDate, Double>,
    today: LocalDate,
    bmrKcalPerDayOn: (LocalDate) -> Double?,
): List<DailyNutrition> {
    val byDate = associateBy { it.date }
    return (byDate.keys + activeKcalByDate.keys).sorted().mapNotNull { date ->
        val existing = byDate[date]
        val total = if (date.isAfter(today)) null else totalCaloriesKcal(bmrKcalPerDayOn(date), activeKcalByDate[date])
        if (total == null) {
            existing
        } else {
            (existing ?: DailyNutrition(date = date, hydrationLiters = 0.0, caloriesBurnedKcal = 0.0)).copy(
                caloriesBurnedKcal = total,
                caloriesBurnedSource = CaloriesBurnedSource.ESTIMATED_ACTIVE_AND_BMR,
                hasCaloriesBurnedData = true,
            )
        }
    }
}
