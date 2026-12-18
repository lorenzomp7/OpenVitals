package tech.mmarca.openvitals.features.activity

import androidx.compose.runtime.Immutable
import java.time.LocalDate
import tech.mmarca.openvitals.core.period.WeekPeriodMode
import tech.mmarca.openvitals.domain.insights.CardioLoadConfidence
import tech.mmarca.openvitals.domain.insights.DailyLoad
import tech.mmarca.openvitals.domain.insights.DisciplineLoadDay
import tech.mmarca.openvitals.domain.insights.HeartPointsDay
import tech.mmarca.openvitals.domain.insights.HeartPointsWeek
import tech.mmarca.openvitals.domain.insights.TrainingFormSummary
import tech.mmarca.openvitals.domain.insights.WeeklyLoadTarget
import tech.mmarca.openvitals.domain.insights.calculateHeartPointsWeek
import tech.mmarca.openvitals.domain.insights.calculateWeeklyLoadTarget
import tech.mmarca.openvitals.domain.insights.summarizeTrainingForm

private const val TrainingFormSpanDays = 89L

/** What the cardio load page shows beyond the day: heart points, the weekly target, the form. */
@Immutable
data class CardioLoadInsights(
    val heartPoints: HeartPointsWeek?,
    val weeklyLoadTarget: WeeklyLoadTarget,
    val trainingForm: TrainingFormSummary?,
)

/**
 * The weekly target and the form read the same daily cardio load. The form needs [olderDays],
 * the 60 days before the loaded 30, and stays null while they are not there.
 */
internal fun buildCardioLoadInsights(
    days: List<ActivityOverviewDay>,
    olderDays: List<DisciplineLoadDay>?,
    selectedDate: LocalDate,
    weekPeriodMode: WeekPeriodMode,
): CardioLoadInsights = CardioLoadInsights(
    heartPoints = calculateHeartPointsWeek(
        days = days.map { HeartPointsDay(it.date, it.heartPoints) },
        today = selectedDate,
    ),
    weeklyLoadTarget = calculateWeeklyLoadTarget(
        days = days.map {
            DailyLoad(
                date = it.date,
                load = it.cardioLoad.toDouble(),
                hasData = it.cardioLoadConfidence != CardioLoadConfidence.NO_DATA,
            )
        },
        today = selectedDate,
    ),
    trainingForm = olderDays?.let { older ->
        summarizeTrainingForm(
            days = older + days.map { DisciplineLoadDay(it.date, it.disciplineLoads) },
            start = selectedDate.minusDays(TrainingFormSpanDays),
            end = selectedDate,
            weekPeriodMode = weekPeriodMode,
        )
    },
)
