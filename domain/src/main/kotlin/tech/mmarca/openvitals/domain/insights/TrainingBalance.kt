package tech.mmarca.openvitals.domain.insights

import java.time.LocalDate
import kotlin.math.exp
import tech.mmarca.openvitals.core.period.TimeRange
import tech.mmarca.openvitals.core.period.WeekPeriodMode
import tech.mmarca.openvitals.core.period.periodFor

const val FitnessTimeConstantDays = 42.0
const val FatigueTimeConstantDays = 7.0
const val FreshFormFractionOfFitness = 0.10
const val MinimumFitnessForFormState = 1.0

data class TrainingBalanceDay(
    val date: LocalDate,
    val load: Double,
    val fitness: Double,
    val fatigue: Double,
    val form: Double,
)

enum class TrainingFormState {
    LOADING,
    RECOVERING,
    FRESH,
}

/**
 * Fitness and fatigue as exponential averages of the daily load over 42 and 7 days, from zero the
 * day before [start]; form is the day before's fitness minus fatigue. A day missing from [days] is
 * rest. The constants are an app choice in the spirit of the Banister impulse-response model;
 * the result is a description, not a clinical threshold.
 */
fun calculateTrainingBalance(
    days: List<DisciplineLoadDay>,
    start: LocalDate,
    end: LocalDate,
): List<TrainingBalanceDay> {
    val loadByDate = days.associate { it.date to it.total }
    val fitnessRate = 1.0 - exp(-1.0 / FitnessTimeConstantDays)
    val fatigueRate = 1.0 - exp(-1.0 / FatigueTimeConstantDays)
    var fitness = 0.0
    var fatigue = 0.0
    val result = mutableListOf<TrainingBalanceDay>()
    var date = start
    while (!date.isAfter(end)) {
        val load = loadByDate[date] ?: 0.0
        val form = fitness - fatigue
        fitness += (load - fitness) * fitnessRate
        fatigue += (load - fatigue) * fatigueRate
        result += TrainingBalanceDay(date, load, fitness, fatigue, form)
        date = date.plusDays(1)
    }
    return result
}

/** Null while the fitness is too small to say anything about form. */
fun trainingFormState(day: TrainingBalanceDay): TrainingFormState? = when {
    day.fitness < MinimumFitnessForFormState -> null
    day.form < 0.0 -> TrainingFormState.LOADING
    day.form >= FreshFormFractionOfFitness * day.fitness -> TrainingFormState.FRESH
    else -> TrainingFormState.RECOVERING
}

data class WeeklyDisciplineBar(
    val start: LocalDate,
    val end: LocalDate,
    val loads: Map<CardioLoadDiscipline, Double>,
    val fitness: Double,
    val fatigue: Double,
)

data class TrainingFormSummary(
    val weeks: List<WeeklyDisciplineBar>,
    val latest: TrainingBalanceDay,
    val state: TrainingFormState?,
)

/**
 * The last [weekCount] weeks as bars of load by discipline, with the fitness and fatigue of each
 * week's last day, oldest first. The newest week stops at [end] and no week starts before [start].
 * Null when no day in the range has any load.
 */
fun summarizeTrainingForm(
    days: List<DisciplineLoadDay>,
    start: LocalDate,
    end: LocalDate,
    weekPeriodMode: WeekPeriodMode,
    weekCount: Int = 13,
): TrainingFormSummary? {
    val inRange = days.filter { !it.date.isBefore(start) && !it.date.isAfter(end) }
    if (inRange.none { it.total > 0.0 }) return null
    val balance = calculateTrainingBalance(inRange, start, end)
    val balanceByDate = balance.associateBy { it.date }
    val latest = balance.lastOrNull() ?: return null
    val weeks = (weekCount - 1 downTo 0).map { index ->
        val period = periodFor(
            range = TimeRange.WEEK,
            anchorDate = end.minusWeeks(index.toLong()),
            today = end,
            weekPeriodMode = weekPeriodMode,
            clipCurrentWeekToToday = true,
        )
        val weekStart = maxOf(period.start, start)
        val weekEnd = minOf(period.end, end)
        val loads = CardioLoadDiscipline.entries.associateWith { discipline ->
            inRange
                .filter { !it.date.isBefore(weekStart) && !it.date.isAfter(weekEnd) }
                .sumOf { it.loads[discipline] ?: 0.0 }
        }.filterValues { it > 0.0 }
        val lastDay = balanceByDate[weekEnd]
        WeeklyDisciplineBar(
            start = weekStart,
            end = weekEnd,
            loads = loads,
            fitness = lastDay?.fitness ?: 0.0,
            fatigue = lastDay?.fatigue ?: 0.0,
        )
    }
    return TrainingFormSummary(weeks = weeks, latest = latest, state = trainingFormState(latest))
}
