package tech.mmarca.openvitals.domain.insights

import java.time.Duration
import java.time.LocalDate
import tech.mmarca.openvitals.domain.model.HeartRateSample

const val HeartPointsWeeklyGoal = 100.0
const val HeartPointsWindowDays = 7
const val NesPaiStudyUrl = "https://doi.org/10.1016/j.amjmed.2016.09.031"

private const val MaxSampleGapMinutes = 5.0

/** Heart rate reserve fraction and points per minute at each knee of the curve. */
private val HeartPointsCurve = listOf(
    0.40 to 0.0,
    0.44 to 0.10,
    0.73 to 2.0 / 3.0,
    0.83 to 4.0 / 3.0,
    1.00 to 2.0,
)

/**
 * Points a minute at [heartRateReserve], the fraction of the reserve (0 to 1, limited to it).
 * An approximate curve chosen by the app, linear between its knees: nothing below 40 percent of
 * the reserve, then rising so that 150 minutes at 73 percent or 75 minutes at 83 percent make
 * 100 points. It is not the PAI score of Nes et al. 2017 ([NesPaiStudyUrl]), only inspired by it.
 */
fun heartPointsPerMinute(heartRateReserve: Double): Double {
    val reserve = heartRateReserve.coerceIn(0.0, 1.0)
    val first = HeartPointsCurve.first()
    if (reserve <= first.first) return 0.0
    for (index in 1 until HeartPointsCurve.size) {
        val (upperReserve, upperPoints) = HeartPointsCurve[index]
        if (reserve <= upperReserve) {
            val (lowerReserve, lowerPoints) = HeartPointsCurve[index - 1]
            val fraction = (reserve - lowerReserve) / (upperReserve - lowerReserve)
            return lowerPoints + fraction * (upperPoints - lowerPoints)
        }
    }
    return HeartPointsCurve.last().second
}

/**
 * One day's heart points from its heart rate samples, or null when the heart rate cannot be
 * used (no resting or maximum rate, a maximum not above the resting rate, fewer than two samples,
 * or no two samples close enough to count). A day with heart rate and no effort is 0.0.
 */
fun calculateDailyHeartPoints(
    samples: List<HeartRateSample>,
    restingHeartRateBpm: Long?,
    maxHeartRateBpm: Long?,
): Double? {
    if (restingHeartRateBpm == null || maxHeartRateBpm == null) return null
    if (maxHeartRateBpm <= restingHeartRateBpm) return null
    val sorted = samples.sortedBy { it.time }.distinctBy { it.time }
    if (sorted.size < 2) return null
    val range = (maxHeartRateBpm - restingHeartRateBpm).toDouble()
    var points = 0.0
    var counted = false
    sorted.zipWithNext().forEach { (start, end) ->
        val minutes = Duration.between(start.time, end.time).seconds.toDouble() / 60.0
        if (minutes <= 0.0 || minutes > MaxSampleGapMinutes) return@forEach
        val averageBpm = (start.beatsPerMinute + end.beatsPerMinute) / 2.0
        val reserve = (averageBpm - restingHeartRateBpm) / range
        points += minutes * heartPointsPerMinute(reserve)
        counted = true
    }
    return if (counted) points else null
}

data class HeartPointsDay(val date: LocalDate, val points: Double?)

data class HeartPointsProjection(val date: LocalDate, val total: Double)

data class HeartPointsWeek(
    val days: List<HeartPointsDay>,
    val total: Double,
    val expiringTomorrow: Double,
    val remainingToGoalToday: Double,
    val goal: Double,
    val projection: List<HeartPointsProjection>,
)

/**
 * The seven days ending [today], or null when none of them has usable heart rate. The projection
 * is the total on each of the next seven days if no new points came in: it only drops the days
 * that leave the window.
 */
fun calculateHeartPointsWeek(
    days: List<HeartPointsDay>,
    today: LocalDate,
    goal: Double = HeartPointsWeeklyGoal,
): HeartPointsWeek? {
    val first = today.minusDays(HeartPointsWindowDays - 1L)
    val byDate = days.associate { it.date to it.points }
    val window = (0 until HeartPointsWindowDays).map { first.plusDays(it.toLong()) }
    if (window.all { byDate[it] == null }) return null
    fun sumFrom(start: LocalDate): Double =
        window.filter { !it.isBefore(start) }.sumOf { byDate[it] ?: 0.0 }
    val total = sumFrom(first)
    return HeartPointsWeek(
        days = window.map { HeartPointsDay(it, byDate[it]) },
        total = total,
        expiringTomorrow = byDate[first] ?: 0.0,
        remainingToGoalToday = (goal - total).coerceAtLeast(0.0),
        goal = goal,
        projection = (1..HeartPointsWindowDays).map { step ->
            HeartPointsProjection(
                date = today.plusDays(step.toLong()),
                total = sumFrom(today.plusDays(step.toLong() - HeartPointsWindowDays + 1L)),
            )
        },
    )
}
