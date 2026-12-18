package tech.mmarca.openvitals.features.activity

import java.time.LocalDate
import java.time.ZoneId
import tech.mmarca.openvitals.domain.insights.CardioLoadDiscipline
import tech.mmarca.openvitals.domain.insights.CardioLoadEstimate
import tech.mmarca.openvitals.domain.insights.CardioLoadTimeWindow
import tech.mmarca.openvitals.domain.insights.DisciplineSession
import tech.mmarca.openvitals.domain.insights.calculateCardioLoad
import tech.mmarca.openvitals.domain.insights.calculateDailyHeartPoints
import tech.mmarca.openvitals.domain.insights.calculateDisciplineLoads
import tech.mmarca.openvitals.domain.model.DailySteps
import tech.mmarca.openvitals.domain.model.ExerciseData
import tech.mmarca.openvitals.domain.model.HeartRateSample
import tech.mmarca.openvitals.domain.preferences.BodyProfile

/** One day's cardio load with the two things the cardio load page derives from the same inputs. */
internal data class CardioLoadDayResult(
    val estimate: CardioLoadEstimate,
    val heartPoints: Double?,
    val disciplineLoads: Map<CardioLoadDiscipline, Double>,
)

/**
 * The one place a day's cardio load, heart points and load by discipline are computed, for the
 * thirty days the screen reads and for the older days the history cache keeps.
 * [workouts] are the workouts that overlap [date].
 */
internal fun computeCardioLoadDay(
    date: LocalDate,
    steps: DailySteps?,
    samples: List<HeartRateSample>,
    workouts: List<ExerciseData>,
    restingHeartRate: Long?,
    baselineRestingHeartRate: Long?,
    observedMaxHeartRate: Long?,
    profile: BodyProfile,
    zone: ZoneId,
): CardioLoadDayResult {
    val estimate = calculateCardioLoad(
        steps = steps,
        samples = samples,
        restingHeartRate = restingHeartRate,
        baselineRestingHeartRate = baselineRestingHeartRate,
        observedMaxHeartRate = observedMaxHeartRate,
        activityWindows = workouts.toCardioLoadTimeWindows(date, zone),
        ageYears = profile.ageYears(date),
        explicitMaxHeartRate = profile.maxHeartRateBpm?.toLong(),
        sex = profile.sex,
    )
    return CardioLoadDayResult(
        estimate = estimate,
        heartPoints = calculateDailyHeartPoints(
            samples = samples,
            restingHeartRateBpm = estimate.restingHeartRateBpm,
            maxHeartRateBpm = estimate.maxHeartRateBpm,
        ),
        disciplineLoads = calculateDisciplineLoads(
            dayEstimate = estimate,
            samples = samples,
            sessions = workouts.mapNotNull { workout ->
                workout.dayWindow(date, zone)?.let { DisciplineSession(workout.exerciseType, it) }
            },
            sex = profile.sex,
        ),
    )
}

internal fun List<ExerciseData>.overlappingDay(date: LocalDate, zone: ZoneId): List<ExerciseData> {
    val dayStart = date.atStartOfDay(zone).toInstant()
    val dayEnd = date.plusDays(1).atStartOfDay(zone).toInstant()
    return filter { workout ->
        workout.endTime.isAfter(dayStart) && workout.startTime.isBefore(dayEnd)
    }.sortedByDescending { it.startTime }
}

/** The part of the workout inside [date], or null when it is shorter than a moment. */
internal fun ExerciseData.dayWindow(date: LocalDate, zone: ZoneId): CardioLoadTimeWindow? {
    val dayStart = date.atStartOfDay(zone).toInstant()
    val dayEnd = date.plusDays(1).atStartOfDay(zone).toInstant()
    return CardioLoadTimeWindow(
        start = maxOf(startTime, dayStart),
        end = minOf(endTime, dayEnd),
    ).takeIf { it.durationMinutes > 0.0 }
}

private fun List<ExerciseData>.toCardioLoadTimeWindows(date: LocalDate, zone: ZoneId): List<CardioLoadTimeWindow> =
    mapNotNull { it.dayWindow(date, zone) }
