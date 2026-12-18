package tech.mmarca.openvitals.domain.insights

import java.time.LocalDate

const val WeeklyLoadRatioLow = 0.8
const val WeeklyLoadRatioHigh = 1.3
const val MinimumDaysForLoadStatus = 14
const val GabbettTrainingInjuryUrl = "https://doi.org/10.1136/bjsports-2015-095788"

private const val WeekDays = 7L
private const val MonthWindowDays = 28L
private const val WeeksInWindow = 4.0

enum class TrainingLoadStatus {
    UNDERTRAINING,
    MAINTAINING,
    IMPROVING,
    OVERREACHING_RISK,
}

data class DailyLoad(val date: LocalDate, val load: Double, val hasData: Boolean)

data class WeeklyLoadTarget(
    val daysWithData: Int,
    val lastSevenDaysLoad: Double,
    val weeklyAverageLoad: Double,
    val ratio: Double?,
    val recommendedMin: Double?,
    val recommendedMax: Double?,
    val status: TrainingLoadStatus?,
)

/**
 * The last seven days' load against the 28-day weekly average ([WeeklyLoadRatioLow] to
 * [WeeklyLoadRatioHigh] of it): bands the app chose after Gabbett 2016 ([GabbettTrainingInjuryUrl]),
 * not a medical threshold. A day missing from [days] counts as no load. With fewer than
 * [MinimumDaysForLoadStatus] days with data in the 28, there is no ratio, range or status.
 */
fun calculateWeeklyLoadTarget(days: List<DailyLoad>, today: LocalDate): WeeklyLoadTarget {
    val byDate = days.associateBy { it.date }
    val month = (0 until MonthWindowDays).map { today.minusDays(it) }
    val sevenDays = month.take(WeekDays.toInt()).sumOf { byDate[it]?.load ?: 0.0 }
    val monthTotal = month.sumOf { byDate[it]?.load ?: 0.0 }
    val daysWithData = month.count { byDate[it]?.hasData == true }
    val average = monthTotal / WeeksInWindow
    if (daysWithData < MinimumDaysForLoadStatus || average <= 0.0) {
        return WeeklyLoadTarget(daysWithData, sevenDays, average, null, null, null, null)
    }
    val ratio = sevenDays / average
    val status = when {
        ratio < WeeklyLoadRatioLow -> TrainingLoadStatus.UNDERTRAINING
        ratio <= 1.0 -> TrainingLoadStatus.MAINTAINING
        ratio <= WeeklyLoadRatioHigh -> TrainingLoadStatus.IMPROVING
        else -> TrainingLoadStatus.OVERREACHING_RISK
    }
    return WeeklyLoadTarget(
        daysWithData = daysWithData,
        lastSevenDaysLoad = sevenDays,
        weeklyAverageLoad = average,
        ratio = ratio,
        recommendedMin = WeeklyLoadRatioLow * average,
        recommendedMax = WeeklyLoadRatioHigh * average,
        status = status,
    )
}
