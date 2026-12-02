package tech.mmarca.openvitals.features.activity

import androidx.compose.runtime.Immutable
import tech.mmarca.openvitals.core.presentation.SharedPeriodSelection
import tech.mmarca.openvitals.navigation.selectedDayOrNull
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import tech.mmarca.openvitals.domain.insights.CardioLoadTimeWindow
import tech.mmarca.openvitals.domain.insights.MetricDailyGoalKey
import tech.mmarca.openvitals.domain.insights.calculateCardioLoad
import tech.mmarca.openvitals.core.presentation.ScreenError
import tech.mmarca.openvitals.core.presentation.toScreenError
import tech.mmarca.openvitals.core.performance.DefaultDispatcherProvider
import tech.mmarca.openvitals.core.performance.DispatcherProvider
import tech.mmarca.openvitals.core.performance.LoadCoordinator
import tech.mmarca.openvitals.core.period.DatePeriod
import tech.mmarca.openvitals.core.period.PeriodLoadQuery
import tech.mmarca.openvitals.core.period.PeriodRangePreferenceKey
import tech.mmarca.openvitals.core.period.PeriodSelection
import tech.mmarca.openvitals.core.period.PeriodSelectionDriver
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
import tech.mmarca.openvitals.domain.model.PlannedExerciseData
import tech.mmarca.openvitals.data.repository.contract.ActivityRepository
import tech.mmarca.openvitals.data.repository.contract.BodyProfilePreferences
import tech.mmarca.openvitals.data.repository.contract.HeartRepository
import tech.mmarca.openvitals.data.repository.contract.DailyGoalPreferences
import tech.mmarca.openvitals.data.repository.contract.PeriodPreferences
import java.time.LocalDate
import java.time.ZoneId
import javax.inject.Inject
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Immutable
data class ActivitiesUiState(
    val isLoading: Boolean = true,
    /** Only the period's sessions are in yet: the list is drawn, nothing under it. */
    val sessionsOnly: Boolean = false,
    val selectedRange: TimeRange = TimeRange.WEEK,
    val selectedDate: LocalDate = LocalDate.now(),
    val activityWeekMode: ActivityWeekMode = ActivityWeekMode.MONDAY_TO_SUNDAY,
    val dailyGoalMinutes: Double = MetricDailyGoalKey.WORKOUT_MINUTES.defaultValue,
    val selectedActivityType: Int? = null,
    val availableActivityTypes: List<Int> = emptyList(),
    val workouts: List<ExerciseData> = emptyList(),
    val plannedWorkouts: List<PlannedExerciseData> = emptyList(),
    /** Whether this device's Health Connect supports planned exercise at all; gates the "Manage plans" affordance. */
    val plannedWorkoutsAvailable: Boolean = false,
    val previousWorkouts: List<ExerciseData> = emptyList(),
    val baselineWorkouts: List<ExerciseData> = emptyList(),
    val activityTypeAggregates: List<ActivityTypeAggregate> = emptyList(),
    val overviewDays: List<ActivityOverviewDay> = emptyList(),
    val crossDailyRestingHR: List<DailyRestingHR> = emptyList(),
    val error: ScreenError? = null,
)

@HiltViewModel
class ActivitiesViewModel @Inject constructor(
    private val repository: ActivityRepository,
    private val periodPreferences: PeriodPreferences,
    private val dailyGoalPreferences: DailyGoalPreferences,
    private val heartRepository: HeartRepository,
    private val bodyProfilePreferences: BodyProfilePreferences,
    private val dispatchers: DispatcherProvider = DefaultDispatcherProvider,
    savedStateHandle: androidx.lifecycle.SavedStateHandle,
    private val returnCache: ActivitiesReturnCache = ActivitiesReturnCache(),
    private val healthRepository: tech.mmarca.openvitals.data.repository.contract.HealthRepository? = null,
    private val sharedPeriod: SharedPeriodSelection = SharedPeriodSelection(),
) : ViewModel() {

    private val goalKey = MetricDailyGoalKey.WORKOUT_MINUTES
    private val initialRange = savedStateHandle.get<String>("range")?.let {
        runCatching { TimeRange.valueOf(it) }.getOrNull()
    } ?: sharedPeriod.rangeOr(periodPreferences.timeRangeFor(PeriodRangePreferenceKey.ACTIVITIES))
    private val initialActivityWeekMode = periodPreferences.activityWeekMode
    private val periodDriver = PeriodSelectionDriver(
        initialRange = initialRange,
        initialDate = savedStateHandle.selectedDayOrNull() ?: sharedPeriod.dateOr(java.time.LocalDate.now()),
        initialWeekPeriodMode = initialActivityWeekMode.toWeekPeriodMode(),
        onRangeSelected = { range ->
            periodPreferences.setTimeRangeFor(PeriodRangePreferenceKey.ACTIVITIES, range)
        },
        onSelectionChanged = sharedPeriod::publish,
    )
    private val _uiState = MutableStateFlow(
        ActivitiesUiState(
            selectedRange = initialRange,
            selectedDate = periodDriver.selection.selectedDate,
            activityWeekMode = initialActivityWeekMode,
            dailyGoalMinutes = goalKey.normalize(dailyGoalPreferences.dailyGoalFor(goalKey)),
        )
    )
    val uiState: StateFlow<ActivitiesUiState> = _uiState.asStateFlow()
    private val loadCoordinator = LoadCoordinator()
    private var latestResult: ActivitiesLoadResult? = null

    init {
        observeActivityWeekMode()
        loadInternal(useCache = true)
    }

    /** Read workout intervals for range cardio load, never an entire week/month of raw pulse data. */
    private suspend fun loadOverviewHeartSamples(
        range: TimeRange, start: LocalDate, end: LocalDate, workouts: List<ExerciseData>,
    ): List<HeartRateSample> {
        if (range == TimeRange.YEAR) return emptyList()
        if (range == TimeRange.DAY) return heartRepository.loadHeartRateSamples(start, end)
        val windows = mutableListOf<Pair<java.time.Instant, java.time.Instant>>()
        workouts.sortedBy { it.startTime }.forEach { workout ->
            val previous = windows.lastOrNull()
            if (previous != null && !workout.startTime.isAfter(previous.second)) {
                windows[windows.lastIndex] = previous.first to maxOf(previous.second, workout.endTime)
            } else windows += workout.startTime to workout.endTime
        }
        return windows.flatMap { (from, to) -> heartRepository.loadHeartRateSamples(from, to) }
            .distinctBy { it.time to it.source }
    }

    private fun observeActivityWeekMode() {
        viewModelScope.launch {
            periodPreferences.activityWeekModeFlow.drop(1).collect { mode ->
                periodDriver.weekPeriodMode = mode.toWeekPeriodMode()
                _uiState.value = _uiState.value.copy(activityWeekMode = mode)
                if (_uiState.value.selectedRange == TimeRange.WEEK) {
                    load()
                }
            }
        }
    }

    fun selectRange(range: TimeRange) {
        applyPeriodSelection(periodDriver.selectRange(range))
        loadInternal(useCache = true)
    }

    fun previousPeriod() {
        applyPeriodSelection(periodDriver.previousPeriod())
        loadInternal(useCache = true)
    }

    fun nextPeriod() {
        periodDriver.nextPeriod()?.let { next ->
            applyPeriodSelection(next)
            loadInternal(useCache = true)
        }
    }

    fun selectDate(date: LocalDate) {
        applyPeriodSelection(periodDriver.selectDate(date))
        loadInternal(useCache = true)
    }

    fun selectDay(date: LocalDate) {
        applyPeriodSelection(periodDriver.selectDay(date))
        loadInternal(useCache = true)
    }

    fun resumeCurrentPeriod(refreshCurrent: Boolean = false) {
        val selection = periodDriver.resumeCurrentPeriod()
        if (selection == null) {
            if (refreshCurrent) load()
            return
        }
        applyPeriodSelection(selection)
        load()
    }

    fun increaseDailyGoal() {
        setDailyGoalMinutes(_uiState.value.dailyGoalMinutes + goalKey.step)
    }

    fun decreaseDailyGoal() {
        setDailyGoalMinutes(_uiState.value.dailyGoalMinutes - goalKey.step)
    }

    fun setDailyGoalMinutes(minutes: Double) {
        val goal = goalKey.normalize(minutes)
        dailyGoalPreferences.setDailyGoalFor(goalKey, goal)
        _uiState.value = _uiState.value.copy(dailyGoalMinutes = goal)
    }

    fun selectActivityType(type: Int?) {
        val result = latestResult
        if (result == null) {
            _uiState.value = _uiState.value.copy(selectedActivityType = type)
            return
        }
        _uiState.value = _uiState.value.withLoadedResult(result, type)
    }

    fun deleteActivityEntry(entryId: String) {
        if (entryId.isBlank()) return
        val entry = _uiState.value.workouts.firstOrNull { it.id == entryId } ?: return
        if (!entry.isOpenVitalsEntry) return
        viewModelScope.launch {
            val previous = _uiState.value
            val previousResult = latestResult
            latestResult = latestResult?.withoutActivityEntry(entryId)
            _uiState.value = previous.copy(
                workouts = previous.workouts.filterNot { it.id == entryId },
                activityTypeAggregates = previous.workouts
                    .filterNot { it.id == entryId }
                    .activityTypeAggregates(),
                overviewDays = previous.overviewDays.withoutActivityEntry(entryId),
                error = null,
            )
            runCatching {
                returnCache.clear()
                repository.deleteActivityEntry(entryId)
            }.onSuccess {
                load()
            }.onFailure { error ->
                latestResult = previousResult
                _uiState.value = previous.copy(error = error.toScreenError())
            }
        }
    }

    fun load() = loadInternal(useCache = false)

    private fun loadInternal(useCache: Boolean) {
        loadCoordinator.launch(viewModelScope) load@{
            val query = PeriodLoadQuery(
                range = periodDriver.selection.selectedRange,
                anchorDate = periodDriver.selection.selectedDate,
                weekPeriodMode = _uiState.value.activityWeekMode.toWeekPeriodMode(),
            )
            val windows = activityLoadWindows(
                query = query,
                activityWeekMode = _uiState.value.activityWeekMode,
            )
            val fingerprint = listOf(query, _uiState.value.activityWeekMode,
                bodyProfilePreferences.bodyProfile(), java.time.ZoneId.systemDefault(),
                runCatching { healthRepository?.grantedPermissions() }.getOrNull()).toString()
            var reusedCache = false
            if (useCache) returnCache.get(fingerprint)?.let { result ->
                reusedCache = true
                latestResult = result
                _uiState.value = _uiState.value.copy(isLoading = false)
                    .withLoadedResult(result, _uiState.value.selectedActivityType)
                if (returnCache.isFresh()) return@load
            }
            val date = query.selectedDate
            _uiState.value = _uiState.value.copy(isLoading = !reusedCache, error = null)
            var cacheable = false
            runCatching {
                tech.mmarca.openvitals.healthconnect.withHealthConnectReadOutcome {
                coroutineScope {
                    val currentDataEnd = windows.currentDataEnd
                    val workouts = async { repository.loadWorkoutsWithMetrics(windows.current.start, currentDataEnd) }
                    // The period's sessions first, from one quick read: they can be opened at once
                    // while their distances, the charts and the comparisons are still being read.
                    if (!reusedCache) launch { showSessionsFirst(windows.current.start, currentDataEnd, date) }
                    val plannedWorkouts = async { repository.loadPlannedWorkouts(windows.current.start, windows.current.end) }
                    val previousWorkouts = async { repository.loadWorkouts(windows.previous.start, windows.previous.end) }
                    val baselineWorkouts = async { repository.loadWorkouts(windows.baseline.start, windows.baseline.end) }
                    val dailySteps = async { repository.loadDailySteps(windows.current.start, currentDataEnd) }
                    val nutrition = async { repository.loadDailyNutrition(windows.current.start, currentDataEnd) }
                    val restingHeartRate = async {
                        heartRepository.loadDailyRestingHR(windows.current.start, currentDataEnd)
                    }
                    val hrv = async {
                        heartRepository.loadDailyHRV(windows.current.start, currentDataEnd)
                    }
                    val heartRateSamples = async {
                        loadOverviewHeartSamples(query.range, windows.current.start, currentDataEnd, workouts.await())
                    }
                    val loadedRestingHeartRate = restingHeartRate.await()
                    val loadedWorkouts = workouts.await()
                    val profile = bodyProfilePreferences.bodyProfile().normalized(windows.current.end)
                    ActivitiesLoadResult(
                        workouts = loadedWorkouts,
                        plannedWorkouts = plannedWorkouts.await(),
                        previousWorkouts = previousWorkouts.await(),
                        baselineWorkouts = baselineWorkouts.await(),
                        // Sorts and groups every heart rate sample in the period. Keep it off Main.
                        overviewDays = withContext(dispatchers.default) {
                            activityOverviewDays(
                                start = windows.current.start,
                                end = windows.current.end,
                                steps = dailySteps.await(),
                                nutrition = nutrition.await(),
                                workouts = loadedWorkouts,
                                heartRateSamples = heartRateSamples.await(),
                                restingHeartRate = loadedRestingHeartRate,
                                hrv = hrv.await(),
                                profile = profile,
                            )
                        },
                        crossDailyRestingHR = loadedRestingHeartRate,
                    )
                }
                }.let { outcome -> cacheable = !outcome.degraded; outcome.value }
            }
                .onSuccess { result ->
                    if (!isCurrent) return@load
                    latestResult = result
                    if (cacheable) returnCache.put(fingerprint, result)
                    _uiState.value = _uiState.value
                        .copy(isLoading = false, selectedDate = date)
                        .withLoadedResult(result, _uiState.value.selectedActivityType)
                }
                .onFailure {
                    if (!isCurrent) return@load
                    _uiState.value = _uiState.value.copy(
                        isLoading = false,
                        selectedDate = date,
                        error = it.toScreenError(),
                    )
                }
        }
    }

    /** The sessions alone, before the rest of the period has been read; nothing if it came first. */
    private suspend fun showSessionsFirst(start: LocalDate, end: LocalDate, date: LocalDate) {
        val sessions = runCatching { repository.loadWorkouts(start, end) }.getOrNull().orEmpty()
        if (sessions.isEmpty() || !_uiState.value.isLoading) return
        val firstLook = ActivitiesLoadResult(
            workouts = sessions,
            plannedWorkouts = emptyList(),
            previousWorkouts = emptyList(),
            baselineWorkouts = emptyList(),
            overviewDays = emptyList(),
            crossDailyRestingHR = emptyList(),
        )
        _uiState.value = _uiState.value.copy(isLoading = false, selectedDate = date)
            .withLoadedResult(firstLook, _uiState.value.selectedActivityType)
            .copy(sessionsOnly = true)
    }

    private fun ActivitiesUiState.withLoadedResult(
        result: ActivitiesLoadResult,
        selectedActivityType: Int?,
    ): ActivitiesUiState {
        val filtered = result.filteredBy(selectedActivityType)
        return copy(
            sessionsOnly = false,
            selectedActivityType = selectedActivityType,
            availableActivityTypes = result.availableActivityTypes(),
            workouts = filtered.workouts,
            plannedWorkouts = filtered.plannedWorkouts,
            plannedWorkoutsAvailable = runCatching { repository.plannedWorkoutWritePermissions().isNotEmpty() }
                .getOrDefault(false),
            previousWorkouts = filtered.previousWorkouts,
            baselineWorkouts = filtered.baselineWorkouts,
            activityTypeAggregates = filtered.workouts.activityTypeAggregates(),
            overviewDays = filtered.overviewDays,
            crossDailyRestingHR = filtered.crossDailyRestingHR,
        )
    }

    private fun applyPeriodSelection(selection: PeriodSelection) {
        _uiState.value = _uiState.value.copy(
            // The new period's data is not here yet; the screen must not show the old one as it.
            isLoading = true,
            selectedRange = selection.selectedRange,
            selectedDate = selection.selectedDate,
        )
    }
}

internal data class ActivitiesLoadResult(
    val workouts: List<ExerciseData>,
    val plannedWorkouts: List<PlannedExerciseData>,
    val previousWorkouts: List<ExerciseData>,
    val baselineWorkouts: List<ExerciseData>,
    val overviewDays: List<ActivityOverviewDay>,
    val crossDailyRestingHR: List<DailyRestingHR>,
)

private fun ActivitiesLoadResult.filteredBy(type: Int?): ActivitiesLoadResult {
    if (type == null) return this
    return copy(
        workouts = workouts.filterWorkoutsByActivityType(type),
        plannedWorkouts = plannedWorkouts.filterPlansByActivityType(type),
        previousWorkouts = previousWorkouts.filterWorkoutsByActivityType(type),
        baselineWorkouts = baselineWorkouts.filterWorkoutsByActivityType(type),
        overviewDays = overviewDays.map { day ->
            day.copy(workouts = day.workouts.filterWorkoutsByActivityType(type))
        },
    )
}

private fun ActivitiesLoadResult.availableActivityTypes(): List<Int> =
    (workouts.map { it.exerciseType } + plannedWorkouts.map { it.exerciseType })
        .distinct()
        .sorted()

private fun ActivitiesLoadResult.withoutActivityEntry(
    entryId: String,
): ActivitiesLoadResult =
    copy(
        workouts = workouts.filterNot { it.id == entryId },
        overviewDays = overviewDays.withoutActivityEntry(entryId),
    )

private fun List<ActivityOverviewDay>.withoutActivityEntry(entryId: String): List<ActivityOverviewDay> =
    map { day ->
        day.copy(workouts = day.workouts.filterNot { it.id == entryId })
    }

private fun List<ExerciseData>.filterWorkoutsByActivityType(type: Int): List<ExerciseData> =
    filter { it.exerciseType == type }

private fun List<PlannedExerciseData>.filterPlansByActivityType(type: Int): List<PlannedExerciseData> =
    filter { it.exerciseType == type }

private fun activityOverviewDays(
    start: LocalDate,
    end: LocalDate,
    steps: List<DailySteps>,
    nutrition: List<DailyNutrition>,
    workouts: List<ExerciseData>,
    heartRateSamples: List<HeartRateSample>,
    restingHeartRate: List<DailyRestingHR>,
    hrv: List<DailyHrv>,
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
    val baselineRestingHeartRate = restingHeartRate
        .map { it.bpm }
        .medianOrNull()
    val observedMaxHeartRate = heartRateSamples.maxOfOrNull { it.beatsPerMinute }

    return generateSequence(start) { date ->
        date.plusDays(1).takeUnless { it.isAfter(end) }
    }.map { date ->
        val daySteps = stepsByDate[date]
        val dayNutrition = nutritionByDate[date]
        val dayWorkouts = workouts.overlapping(date, zone)
        ActivityOverviewDay(
            date = date,
            steps = daySteps?.steps ?: 0L,
            distanceMeters = daySteps?.distanceMeters ?: 0.0,
            activeCaloriesKcal = daySteps?.activeCaloriesKcal,
            energyBurnedKcal = dayNutrition?.caloriesBurnedKcal ?: 0.0,
            energyBurnedSource = dayNutrition?.caloriesBurnedSource ?: CaloriesBurnedSource.NO_DATA,
            workouts = dayWorkouts,
            hrvRmssdMs = hrvByDate[date]?.rmssdMs,
            cardioLoadScore = calculateCardioLoad(
                steps = daySteps,
                samples = heartRateSamplesByDate[date].orEmpty(),
                restingHeartRate = restingHeartRateByDate[date]?.bpm,
                baselineRestingHeartRate = baselineRestingHeartRate,
                observedMaxHeartRate = observedMaxHeartRate,
                activityWindows = dayWorkouts.toCardioLoadTimeWindows(date, zone),
                ageYears = profile.ageYears(date),
                explicitMaxHeartRate = profile.maxHeartRateBpm?.toLong(),
                sex = profile.sex,
            ),
        )
    }.toList()
}

private data class ActivityLoadWindows(
    val current: DatePeriod,
    val currentDataEnd: LocalDate,
    val previous: DatePeriod,
    val baseline: DatePeriod,
)

private fun activityLoadWindows(
    query: PeriodLoadQuery,
    activityWeekMode: ActivityWeekMode,
): ActivityLoadWindows {
    val current = activityDisplayPeriod(
        selectedRange = query.range,
        selectedDate = query.selectedDate,
        activityWeekMode = activityWeekMode,
        today = query.today,
    )
    if (query.range != TimeRange.WEEK) {
        return ActivityLoadWindows(
            current = current,
            currentDataEnd = current.end,
            previous = query.windows.previous,
            baseline = query.windows.baseline,
        )
    }

    return ActivityLoadWindows(
        current = current,
        currentDataEnd = current.end.coerceAtMost(query.today),
        previous = query.windows.previous,
        baseline = query.windows.baseline,
    )
}

internal fun activityDisplayPeriod(
    selectedRange: TimeRange,
    selectedDate: LocalDate,
    activityWeekMode: ActivityWeekMode,
    today: LocalDate = LocalDate.now(),
): DatePeriod {
    val date = selectedDate.coerceAtMost(today)
    return displayPeriodFor(
        range = selectedRange,
        anchorDate = date,
        today = today,
        weekPeriodMode = activityWeekMode.toWeekPeriodMode(),
    )
}

private fun List<Long>.medianOrNull(): Long? {
    if (isEmpty()) return null
    val sorted = sorted()
    return sorted[sorted.lastIndex / 2]
}

private fun List<ExerciseData>.overlapping(date: LocalDate, zone: ZoneId): List<ExerciseData> {
    val dayStart = date.atStartOfDay(zone).toInstant()
    val dayEnd = date.plusDays(1).atStartOfDay(zone).toInstant()
    return filter { workout ->
        workout.endTime.isAfter(dayStart) && workout.startTime.isBefore(dayEnd)
    }.sortedByDescending { it.startTime }
}

private fun List<ExerciseData>.toCardioLoadTimeWindows(date: LocalDate, zone: ZoneId): List<CardioLoadTimeWindow> {
    val dayStart = date.atStartOfDay(zone).toInstant()
    val dayEnd = date.plusDays(1).atStartOfDay(zone).toInstant()
    return mapNotNull { workout ->
        CardioLoadTimeWindow(
            start = maxOf(workout.startTime, dayStart),
            end = minOf(workout.endTime, dayEnd),
        ).takeIf { it.durationMinutes > 0.0 }
    }
}
