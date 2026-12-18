package tech.mmarca.openvitals.features.activity

import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import tech.mmarca.openvitals.domain.insights.CardioLoadConfidence
import tech.mmarca.openvitals.domain.insights.CardioLoadEstimate
import tech.mmarca.openvitals.domain.insights.CardioLoadDiscipline
import tech.mmarca.openvitals.core.presentation.ScreenError
import tech.mmarca.openvitals.core.presentation.toScreenError
import tech.mmarca.openvitals.core.performance.DefaultDispatcherProvider
import tech.mmarca.openvitals.core.performance.DispatcherProvider
import tech.mmarca.openvitals.core.performance.LoadCoordinator
import tech.mmarca.openvitals.core.period.TimeRange
import tech.mmarca.openvitals.core.period.displayPeriodFor
import tech.mmarca.openvitals.domain.preferences.ActivityWeekMode
import tech.mmarca.openvitals.domain.preferences.BodyProfile
import tech.mmarca.openvitals.domain.preferences.toWeekPeriodMode
import tech.mmarca.openvitals.domain.model.CaloriesBurnedSource
import tech.mmarca.openvitals.domain.model.DailyHrv
import tech.mmarca.openvitals.domain.model.DailyNutrition
import tech.mmarca.openvitals.domain.model.DailyRestingHR
import tech.mmarca.openvitals.domain.model.DailySteps
import tech.mmarca.openvitals.domain.model.ExerciseData
import tech.mmarca.openvitals.domain.model.HeartRateSample
import tech.mmarca.openvitals.data.repository.contract.ActivityRepository
import tech.mmarca.openvitals.data.repository.contract.BodyProfilePreferences
import tech.mmarca.openvitals.data.repository.contract.HeartRepository
import tech.mmarca.openvitals.data.repository.contract.CalorieDisplayPreferences
import tech.mmarca.openvitals.data.repository.contract.DailyGoalPreferences
import tech.mmarca.openvitals.domain.insights.MetricDailyGoalKey
import tech.mmarca.openvitals.domain.insights.cardioLoadReferenceWindow
import tech.mmarca.openvitals.domain.insights.cardioLoadRestingBaseline
import tech.mmarca.openvitals.data.repository.contract.PeriodPreferences
import tech.mmarca.openvitals.navigation.selectedDayOrNull
import java.time.LocalDate
import java.time.ZoneId
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private const val ActivityOverviewLookbackDays = 30L

@Immutable
data class ActivityOverviewDay(
    val date: LocalDate,
    val steps: Long = 0L,
    val distanceMeters: Double = 0.0,
    val activeCaloriesKcal: Double? = null,
    val energyBurnedKcal: Double = 0.0,
    val energyBurnedSource: CaloriesBurnedSource = CaloriesBurnedSource.NO_DATA,
    val workouts: List<ExerciseData> = emptyList(),
    val hrvRmssdMs: Double? = null,
    val cardioLoadScore: CardioLoadEstimate = CardioLoadEstimate.NoData,
    /** Null when the day's heart rate cannot be used. */
    val heartPoints: Double? = null,
    val disciplineLoads: Map<CardioLoadDiscipline, Double> = emptyMap(),
) {
    val hasActivity: Boolean
        get() = steps > 0L ||
            distanceMeters > 0.0 ||
            activeCaloriesKcal.orZero() > 0.0 ||
            energyBurnedKcal > 0.0 ||
            workouts.isNotEmpty() ||
            cardioLoadConfidence != CardioLoadConfidence.NO_DATA

    val cardioLoad: Int
        get() = cardioLoadScore.score

    val cardioLoadConfidence: CardioLoadConfidence
        get() = cardioLoadScore.confidence
}

@Immutable
data class ActivityOverviewUiState(
    val isLoading: Boolean = true,
    val selectedDate: LocalDate = LocalDate.now(),
    val days: List<ActivityOverviewDay> = emptyList(),
    val activityWeekMode: ActivityWeekMode = ActivityWeekMode.MONDAY_TO_SUNDAY,
    val weeklyCardioGoal: Double = MetricDailyGoalKey.WEEKLY_CARDIO_LOAD.defaultValue,
    val cardioInsights: CardioLoadInsights? = null,
    val error: ScreenError? = null,
) {
    val today: ActivityOverviewDay
        get() = days.firstOrNull { it.date == selectedDate } ?: ActivityOverviewDay(selectedDate)

    val metricDays: List<ActivityOverviewDay>
        get() = days.daysIn(
            displayPeriodFor(
                range = TimeRange.WEEK,
                anchorDate = selectedDate,
                weekPeriodMode = activityWeekMode.toWeekPeriodMode(),
            )
        )
}

@HiltViewModel
class ActivityOverviewViewModel @Inject constructor(
    private val activityRepository: ActivityRepository,
    private val heartRepository: HeartRepository,
    private val periodPreferences: PeriodPreferences,
    private val calorieDisplayPreferences: CalorieDisplayPreferences,
    private val bodyProfilePreferences: BodyProfilePreferences,
    private val dailyGoalPreferences: DailyGoalPreferences,
    private val cardioLoadHistoryLoader: CardioLoadHistoryLoader,
    private val dispatchers: DispatcherProvider = DefaultDispatcherProvider,
    savedStateHandle: androidx.lifecycle.SavedStateHandle,
) : ViewModel() {

    private val initialDay: java.time.LocalDate? = savedStateHandle.selectedDayOrNull()

    private val _uiState = MutableStateFlow(
        ActivityOverviewUiState(
            activityWeekMode = periodPreferences.activityWeekMode,
            weeklyCardioGoal = dailyGoalPreferences.dailyGoalFor(MetricDailyGoalKey.WEEKLY_CARDIO_LOAD),
        )
    )
    val uiState: StateFlow<ActivityOverviewUiState> = _uiState.asStateFlow()
    private val loadCoordinator = LoadCoordinator()

    init {
        observePreferences()
        load(initialDay ?: java.time.LocalDate.now())
    }

    private fun observePreferences() {
        viewModelScope.launch {
            periodPreferences.activityWeekModeFlow.collect { mode ->
                _uiState.value = _uiState.value.copy(activityWeekMode = mode)
            }
        }
        viewModelScope.launch {
            var skipInitial = true
            calorieDisplayPreferences.showOpenVitalsCalculatedCaloriesFlow.collect {
                if (skipInitial) {
                    skipInitial = false
                } else {
                    load(_uiState.value.selectedDate)
                }
            }
        }
    }

    /** Moves the weekly cardio goal by [steps] of its step; the dashboard reads it on return. */
    fun changeWeeklyCardioGoal(steps: Int) {
        val key = MetricDailyGoalKey.WEEKLY_CARDIO_LOAD
        val goal = key.normalize(_uiState.value.weeklyCardioGoal + steps * key.step)
        dailyGoalPreferences.setDailyGoalFor(key, goal)
        _uiState.value = _uiState.value.copy(weeklyCardioGoal = goal)
    }

    fun load(today: LocalDate = LocalDate.now()) {
        loadCoordinator.launch(viewModelScope) load@{
            val end = today
            val start = end.minusDays(ActivityOverviewLookbackDays - 1)
            _uiState.value = _uiState.value.copy(
                isLoading = true,
                selectedDate = today,
                error = null,
            )
            if (_uiState.value.days.isEmpty()) {
                // The selected day alone reads in a fraction of the month's time,
                // so the screen opens on it while the history loads behind.
                runCatching { loadActivityOverview(end, end) }.onSuccess { quick ->
                    if (!isCurrent) return@load
                    val profile = bodyProfilePreferences.bodyProfile().normalized(end)
                    val quickDays = withContext(dispatchers.default) { quick.toDays(end, end, profile) }
                    if (!isCurrent) return@load
                    if (_uiState.value.days.isEmpty()) {
                        _uiState.value = _uiState.value.copy(days = quickDays)
                    }
                }
            }
            runCatching {
                loadActivityOverview(start, end)
            }.onSuccess { result ->
                if (!isCurrent) return@load
                val profile = bodyProfilePreferences.bodyProfile().normalized(end)
                val weekMode = _uiState.value.activityWeekMode.toWeekPeriodMode()
                // Only the form of the same day stays: another day's form would be a wrong one.
                val previousForm = _uiState.value.cardioInsights?.trainingForm?.takeIf { it.latest.date == today }
                val (days, insights) = withContext(dispatchers.default) {
                    val loaded = result.toDays(start, end, profile)
                    // The form of the last load of this day stays until the new one is ready.
                    loaded to buildCardioLoadInsights(loaded, null, today, weekMode)
                        .copy(trainingForm = previousForm)
                }
                if (!isCurrent) return@load
                _uiState.value = _uiState.value.copy(
                    isLoading = false,
                    selectedDate = today,
                    days = days,
                    cardioInsights = insights,
                )
                // The older days come second: the screen is already usable, the form fills in.
                val older = cardioLoadHistoryLoader.olderDays(end, start, profile)
                if (!isCurrent) return@load
                // A history with a day missing is no history: the form stays hidden (null).
                val withForm = withContext(dispatchers.default) {
                    buildCardioLoadInsights(days, older, today, weekMode)
                }
                if (!isCurrent) return@load
                _uiState.value = _uiState.value.copy(cardioInsights = withForm)
            }.onFailure { error ->
                if (!isCurrent) return@load
                _uiState.value = _uiState.value.copy(
                    isLoading = false,
                    selectedDate = today,
                    error = error.toScreenError(),
                )
            }
        }
    }

    private suspend fun loadActivityOverview(
        start: LocalDate,
        end: LocalDate,
    ): ActivityOverviewLoadResult = coroutineScope {
        val steps = async { activityRepository.loadDailySteps(start, end) }
        val nutrition = async { activityRepository.loadDailyNutrition(start, end) }
        val workouts = async { activityRepository.loadWorkouts(start, end) }
        val heartRateSamples = async { heartRepository.loadHeartRateSamples(start, end) }
        val restingHeartRate = async { heartRepository.loadDailyRestingHR(start, end) }
        val hrv = async { heartRepository.loadDailyHRV(start, end) }
        // The peak of the thirty days the dashboard reads too, whatever span this load covers.
        val maxHeartRate = async {
            val zone = ZoneId.systemDefault()
            val window = cardioLoadReferenceWindow(end)
            heartRepository.loadMaxHeartRate(
                window.start.atStartOfDay(zone).toInstant(),
                window.endInclusive.plusDays(1).atStartOfDay(zone).toInstant(),
            )
        }
        ActivityOverviewLoadResult(
            steps = steps.await(),
            nutrition = nutrition.await(),
            workouts = workouts.await(),
            heartRateSamples = heartRateSamples.await(),
            restingHeartRate = restingHeartRate.await(),
            hrv = hrv.await(),
            maxHeartRate = maxHeartRate.await(),
        )
    }

    private data class ActivityOverviewLoadResult(
        val steps: List<DailySteps>,
        val nutrition: List<DailyNutrition>,
        val workouts: List<ExerciseData>,
        val heartRateSamples: List<HeartRateSample>,
        val restingHeartRate: List<DailyRestingHR>,
        val hrv: List<DailyHrv>,
        val maxHeartRate: Long?,
    )

    private fun ActivityOverviewLoadResult.toDays(
        start: LocalDate,
        end: LocalDate,
        profile: BodyProfile,
    ): List<ActivityOverviewDay> {
        val stepsByDate = steps.associateBy { it.date }
        val nutritionByDate = nutrition.associateBy { it.date }
        val hrvByDate = hrv.associateBy { it.date }
        val zone = ZoneId.systemDefault()
        val heartRateSamplesByDate = heartRateSamples
            .sortedBy { it.time }
            .groupBy { it.time.atZone(zone).toLocalDate() }
        val restingHeartRateByDate = restingHeartRate.associateBy { it.date }
        val baselineRestingHeartRate = cardioLoadRestingBaseline(restingHeartRate.associate { it.date to it.bpm }, end)
        val observedMaxHeartRate = maxHeartRate ?: heartRateSamples.maxOfOrNull { it.beatsPerMinute }
        return generateSequence(start) { date ->
            date.plusDays(1).takeUnless { it.isAfter(end) }
        }.map { date ->
            val daySteps = stepsByDate[date]
            val dayNutrition = nutritionByDate[date]
            val dayHrv = hrvByDate[date]
            val dayWorkouts = workouts.overlappingDay(date, zone)
            val daySamples = heartRateSamplesByDate[date].orEmpty()
            val dayLoad = computeCardioLoadDay(
                date = date,
                steps = daySteps,
                samples = daySamples,
                workouts = dayWorkouts,
                restingHeartRate = restingHeartRateByDate[date]?.bpm,
                baselineRestingHeartRate = baselineRestingHeartRate,
                observedMaxHeartRate = observedMaxHeartRate,
                profile = profile,
                zone = zone,
            )
            ActivityOverviewDay(
                date = date,
                steps = daySteps?.steps ?: 0L,
                distanceMeters = daySteps?.distanceMeters ?: 0.0,
                activeCaloriesKcal = daySteps?.activeCaloriesKcal,
                energyBurnedKcal = dayNutrition?.caloriesBurnedKcal ?: 0.0,
                energyBurnedSource = dayNutrition?.caloriesBurnedSource ?: CaloriesBurnedSource.NO_DATA,
                workouts = dayWorkouts,
                hrvRmssdMs = dayHrv?.rmssdMs,
                cardioLoadScore = dayLoad.estimate,
                heartPoints = dayLoad.heartPoints,
                disciplineLoads = dayLoad.disciplineLoads,
            )
        }.toList()
    }
}

private fun Double?.orZero(): Double = this ?: 0.0

private fun List<ActivityOverviewDay>.daysIn(period: tech.mmarca.openvitals.core.period.DatePeriod): List<ActivityOverviewDay> {
    val daysByDate = associateBy { it.date }
    return generateSequence(period.start) { date ->
        date.plusDays(1).takeUnless { it.isAfter(period.end) }
    }.map { day ->
        daysByDate[day] ?: ActivityOverviewDay(date = day)
    }.toList()
}
