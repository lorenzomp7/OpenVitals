package tech.mmarca.openvitals.domain.insights

import androidx.health.connect.client.records.ExerciseSessionRecord
import java.time.LocalDate
import tech.mmarca.openvitals.domain.model.HeartRateSample
import tech.mmarca.openvitals.domain.model.cyclingExercises
import tech.mmarca.openvitals.domain.preferences.BiologicalSex

/** The groups the form chart stacks. [OTHER] also holds the load outside workouts. */
enum class CardioLoadDiscipline {
    RUNNING,
    CYCLING,
    WALKING,
    STRENGTH,
    OTHER,
}

private val runningExercises = setOf(
    ExerciseSessionRecord.EXERCISE_TYPE_RUNNING,
    ExerciseSessionRecord.EXERCISE_TYPE_RUNNING_TREADMILL,
)

private val strengthExercises = setOf(
    ExerciseSessionRecord.EXERCISE_TYPE_STRENGTH_TRAINING,
    ExerciseSessionRecord.EXERCISE_TYPE_WEIGHTLIFTING,
    ExerciseSessionRecord.EXERCISE_TYPE_CALISTHENICS,
)

fun cardioLoadDisciplineOf(exerciseType: Int): CardioLoadDiscipline = when {
    exerciseType in runningExercises -> CardioLoadDiscipline.RUNNING
    exerciseType in cyclingExercises -> CardioLoadDiscipline.CYCLING
    exerciseType == ExerciseSessionRecord.EXERCISE_TYPE_WALKING -> CardioLoadDiscipline.WALKING
    exerciseType in strengthExercises -> CardioLoadDiscipline.STRENGTH
    else -> CardioLoadDiscipline.OTHER
}

/** A workout's type and the part of it inside the day. */
data class DisciplineSession(val exerciseType: Int, val window: CardioLoadTimeWindow)

/**
 * Splits one day's cardio load ([dayEstimate]'s score) by discipline; the parts always add up to it.
 * A day scored from heart rate gives each session its own TRIMP over the session alone (scaled down
 * if they overshoot the day), and the rest goes to [CardioLoadDiscipline.OTHER]. A day scored from
 * movement is split by session minutes, or goes wholly to OTHER without sessions. A day with no
 * data has an empty map.
 */
fun calculateDisciplineLoads(
    dayEstimate: CardioLoadEstimate,
    samples: List<HeartRateSample>,
    sessions: List<DisciplineSession>,
    sex: BiologicalSex?,
): Map<CardioLoadDiscipline, Double> {
    val dayLoad = dayEstimate.score.toDouble()
    if (dayLoad <= 0.0 || dayEstimate.confidence == CardioLoadConfidence.NO_DATA) return emptyMap()
    val loads = mutableMapOf<CardioLoadDiscipline, Double>()
    fun add(discipline: CardioLoadDiscipline, value: Double) {
        loads[discipline] = (loads[discipline] ?: 0.0) + value
    }
    val resting = dayEstimate.restingHeartRateBpm
    val max = dayEstimate.maxHeartRateBpm
    if (dayEstimate.usedTrimp && resting != null && max != null) {
        val raw = sessions.map { session ->
            session to (
                calculateCardioLoad(
                    steps = null,
                    samples = samples,
                    restingHeartRate = resting,
                    baselineRestingHeartRate = null,
                    observedMaxHeartRate = null,
                    activityWindows = listOf(session.window),
                    explicitMaxHeartRate = max,
                    sex = sex,
                    onlyInsideActivityWindows = true,
                ).trimpScore ?: 0.0
                )
        }
        val sessionsTotal = raw.sumOf { it.second }
        val scale = if (sessionsTotal > dayLoad) dayLoad / sessionsTotal else 1.0
        raw.forEach { (session, value) -> add(cardioLoadDisciplineOf(session.exerciseType), value * scale) }
        add(CardioLoadDiscipline.OTHER, dayLoad - minOf(sessionsTotal, dayLoad))
    } else {
        val minutes = sessions.sumOf { it.window.durationMinutes }
        if (minutes > 0.0) {
            sessions.forEach { session ->
                add(
                    cardioLoadDisciplineOf(session.exerciseType),
                    dayLoad * session.window.durationMinutes / minutes,
                )
            }
        } else {
            add(CardioLoadDiscipline.OTHER, dayLoad)
        }
    }
    return loads.filterValues { it > 0.0 }
}

/** One day's cardio load by discipline; an empty map is a day without load. */
data class DisciplineLoadDay(val date: LocalDate, val loads: Map<CardioLoadDiscipline, Double>) {
    val total: Double
        get() = loads.values.sum()
}
