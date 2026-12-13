package tech.mmarca.openvitals.features.achievements

import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import java.time.LocalDate
import javax.inject.Inject
import kotlin.math.roundToLong
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import tech.mmarca.openvitals.R
import tech.mmarca.openvitals.core.presentation.ScreenError
import tech.mmarca.openvitals.core.presentation.toScreenError
import tech.mmarca.openvitals.core.performance.DefaultDispatcherProvider
import tech.mmarca.openvitals.core.performance.DispatcherProvider
import tech.mmarca.openvitals.core.performance.LoadCoordinator
import tech.mmarca.openvitals.domain.model.DailySteps
import tech.mmarca.openvitals.data.repository.contract.ActivityRepository

private val LegacyActivityStartDate: LocalDate = LocalDate.of(2009, 1, 1)

@Immutable
data class AchievementsUiState(
    val isLoading: Boolean = true,
    val badges: List<AchievementProgress> = emptyList(),
    val stats: AchievementStats = AchievementStats(),
    val error: ScreenError? = null,
) {
    val unlockedCount: Int get() = badges.count { it.isUnlocked }
    val totalCount: Int get() = badges.size
    val completionRatio: Float get() = if (totalCount == 0) 0f else unlockedCount.toFloat() / totalCount
    val hasActivityHistory: Boolean get() = stats.trackedDays > 0
    val hasFloorHistory: Boolean get() = stats.hasFloorData

    /** The chip filter: "All" is the whole list; a chip is exactly its category's badges. */
    fun badgesFor(category: AchievementCategory?): List<AchievementProgress> =
        if (category == null) badges else badges.filter { it.definition.category == category }
}

@Immutable
data class AchievementStats(
    val startDate: LocalDate = LegacyActivityStartDate,
    val endDate: LocalDate = LocalDate.now(),
    val trackedDays: Int = 0,
    val maxDailySteps: Long = 0L,
    val totalDistanceMeters: Double = 0.0,
    val maxDailyFloors: Int = 0,
    val totalFloors: Int = 0,
    val hasFloorData: Boolean = false,
)

@Immutable
data class AchievementProgress(
    val definition: AchievementDefinition,
    val currentValue: Double,
    val progressRatio: Float,
    val isUnlocked: Boolean,
    val timesEarned: Int,
    val achievedOn: LocalDate? = null,
)

@HiltViewModel
class AchievementsViewModel @Inject constructor(
    private val activityRepository: ActivityRepository,
    private val dispatchers: DispatcherProvider = DefaultDispatcherProvider,
) : ViewModel() {

    private val _uiState = kotlinx.coroutines.flow.MutableStateFlow(AchievementsUiState())
    val uiState: kotlinx.coroutines.flow.StateFlow<AchievementsUiState> = _uiState

    private val loadCoordinator = LoadCoordinator()

    init {
        load()
    }

    fun refresh() {
        load()
    }

    /**
     * Reads the history a year at a time, newest first, and shows the badges after each year:
     * one read from 2009 to today kept the screen on a spinner until every year had come back,
     * and a read that never answered kept it there for good. A year that takes longer than
     * [AchievementYearReadTimeoutMillis] ends the load with what has come so far and an error.
     * Two empty years in a row before the oldest data found end it as well: nothing older is read.
     */
    fun load(today: LocalDate = LocalDate.now()) {
        val start = LegacyActivityStartDate
        loadCoordinator.launch(viewModelScope) load@{
            _uiState.value = _uiState.value.copy(
                isLoading = true,
                error = null,
            )
            val days = mutableListOf<DailySteps>()
            var yearEnd = today
            var emptyYearsAfterData = 0
            val failure = runCatching {
                while (!yearEnd.isBefore(start) && emptyYearsAfterData < AchievementEmptyYearsToStop) {
                    val yearStart = maxOf(start, yearEnd.minusYears(1).plusDays(1))
                    val year = withTimeoutOrNull(AchievementYearReadTimeoutMillis) {
                        activityRepository.loadDailySteps(yearStart, yearEnd)
                    } ?: throw AchievementReadTimeout()
                    val hadData = days.any { it.hasActivity() }
                    days += year
                    emptyYearsAfterData = if (hadData && year.none { it.hasActivity() }) emptyYearsAfterData + 1 else 0
                    yearEnd = yearStart.minusDays(1)
                    if (!isCurrent) return@load
                    val partial = withContext(dispatchers.default) { days.toAchievementState(start, today) }
                    _uiState.value = partial.copy(isLoading = !yearEnd.isBefore(start) && emptyYearsAfterData < AchievementEmptyYearsToStop)
                }
            }.exceptionOrNull()
            if (!isCurrent) return@load
            if (failure != null) {
                if (failure is kotlinx.coroutines.CancellationException) throw failure
                val shown = if (days.isEmpty()) _uiState.value else withContext(dispatchers.default) { days.toAchievementState(start, today) }
                _uiState.value = shown.copy(
                    isLoading = false,
                    error = if (failure is AchievementReadTimeout) {
                        ScreenError.Text(R.string.screen_error_load_activity)
                    } else {
                        failure.toScreenError()
                    },
                )
            } else {
                _uiState.value = _uiState.value.copy(isLoading = false)
            }
        }
    }
}

/** How long one year of history may take before the screen stops waiting. */
internal const val AchievementYearReadTimeoutMillis = 30_000L

/** Empty years in a row, older than the data found, after which older years are not read. */
internal const val AchievementEmptyYearsToStop = 2

private class AchievementReadTimeout : Exception("Health Connect did not answer in time")

private fun DailySteps.hasActivity(): Boolean = steps > 0L || distanceMeters > 0.0 || floorsClimbed != null

private fun List<DailySteps>.toAchievementState(
    start: LocalDate,
    end: LocalDate,
): AchievementsUiState {
    val sorted = sortedBy { it.date }
    val maxDailySteps = sorted.maxOfOrNull { it.steps } ?: 0L
    val totalDistanceMeters = sorted.sumOf { it.distanceMeters }
    val floorDays = sorted.filter { it.floorsClimbed != null }
    val maxDailyFloors = floorDays.maxOfOrNull { it.floorsClimbed ?: 0 } ?: 0
    val totalFloors = floorDays.sumOf { it.floorsClimbed ?: 0 }
    val stats = AchievementStats(
        startDate = start,
        endDate = end,
        trackedDays = sorted.count { it.hasActivity() },
        maxDailySteps = maxDailySteps,
        totalDistanceMeters = totalDistanceMeters,
        maxDailyFloors = maxDailyFloors,
        totalFloors = totalFloors,
        hasFloorData = floorDays.isNotEmpty(),
    )
    val badges = AchievementDefinitions.map { definition ->
        definition.progressFor(sorted, stats)
    }
    return AchievementsUiState(
        isLoading = false,
        badges = badges,
        stats = stats,
    )
}

private fun AchievementDefinition.progressFor(
    days: List<DailySteps>,
    stats: AchievementStats,
): AchievementProgress {
    val currentValue = when (metric) {
        AchievementMetric.DAILY_STEPS -> stats.maxDailySteps.toDouble()
        AchievementMetric.LIFETIME_DISTANCE_METERS -> stats.totalDistanceMeters
        AchievementMetric.DAILY_FLOORS -> stats.maxDailyFloors.toDouble()
        AchievementMetric.LIFETIME_FLOORS -> stats.totalFloors.toDouble()
    }
    val timesEarned = when (metric) {
        AchievementMetric.DAILY_STEPS -> days.count { it.steps >= target.roundToLong() }
        AchievementMetric.DAILY_FLOORS -> days.count { (it.floorsClimbed ?: 0) >= target.roundToLong() }
        AchievementMetric.LIFETIME_DISTANCE_METERS,
        AchievementMetric.LIFETIME_FLOORS -> if (currentValue >= target) 1 else 0
    }
    val achievedOn = when (metric) {
        AchievementMetric.DAILY_STEPS -> days.firstOrNull { it.steps >= target.roundToLong() }?.date
        AchievementMetric.DAILY_FLOORS -> days.firstOrNull { (it.floorsClimbed ?: 0) >= target.roundToLong() }?.date
        AchievementMetric.LIFETIME_DISTANCE_METERS -> days.firstCumulativeDate(target) { it.distanceMeters }
        AchievementMetric.LIFETIME_FLOORS -> days.firstCumulativeDate(target) { (it.floorsClimbed ?: 0).toDouble() }
    }
    return AchievementProgress(
        definition = this,
        currentValue = currentValue,
        progressRatio = if (target <= 0.0) 0f else (currentValue / target).coerceIn(0.0, 1.0).toFloat(),
        isUnlocked = currentValue >= target,
        timesEarned = timesEarned,
        achievedOn = achievedOn,
    )
}

private fun List<DailySteps>.firstCumulativeDate(
    target: Double,
    value: (DailySteps) -> Double,
): LocalDate? {
    var total = 0.0
    for (day in this) {
        total += value(day)
        if (total >= target) return day.date
    }
    return null
}
