package tech.mmarca.openvitals.features.dashboard

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.animation.togetherWith
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import tech.mmarca.openvitals.core.presentation.DateTimeFormatterProvider
import tech.mmarca.openvitals.core.presentation.UnitFormatter
import tech.mmarca.openvitals.domain.model.DashboardData
import tech.mmarca.openvitals.domain.model.ExerciseData
import tech.mmarca.openvitals.features.activity.DeleteActivityConfirmationDialog
import tech.mmarca.openvitals.ui.components.DayNavigator
import tech.mmarca.openvitals.ui.components.HealthConnectSyncStatusBanner
import java.time.LocalDate
import java.time.ZoneId

/**
 * The order the dashboard renders. Outside edit mode, carousel tiles with
 * no data sink below the ones with some, in a stable partition. Edit mode
 * keeps the saved order, so a drag lands where the card is.
 */
internal fun dashboardVisibleWidgetIds(
    dashboardWidgets: List<DashboardWidgetId>,
    specIds: Set<DashboardWidgetId>,
    display: DashboardDisplayState,
    isEditingDashboard: Boolean,
    placedWidgetIds: Set<DashboardWidgetId> = emptySet(),
    sortEmptyTilesLast: Boolean = true,
): List<DashboardWidgetId> {
    val ordered = dashboardWidgets
        .filter { it in specIds }
        // While editing, an unsupported metric the user never placed goes to the tray.
        .filterNot { isEditingDashboard && it in display.unsupportedIds && it !in placedWidgetIds }
    if (placedWidgetIds.isNotEmpty()) return ordered
    if (isEditingDashboard || !sortEmptyTilesLast) return ordered
    val fixed = dashboardWidgetIdsThatFitRows(ordered, DashboardFixedWidgetRows).toSet()
    val rest = ordered.filterNot { it in fixed }
    // On first load, hold the saved order until every tile has answered once.
    // Otherwise the grid would move on every arrival.
    if (rest.any { id -> display.widgets[id]?.isLoading == true && display.isDemoted(id) == null }) {
        return ordered
    }
    // An empty tile goes to the back; a setup offer does not. See [isDemoted].
    val (empty, withData) = rest.partition { id -> display.isDemoted(id) == true }
    return ordered.filter { it in fixed } + withData + empty
}

/** The edit-mode add tray: everything the grid does not show, in layout order. */
internal fun dashboardTrayWidgetIds(
    specIds: List<DashboardWidgetId>,
    visibleIds: List<DashboardWidgetId>,
    isEditingDashboard: Boolean,
): List<DashboardWidgetId> =
    if (isEditingDashboard) specIds.filterNot { it in visibleIds } else emptyList()

/** Today's activities: the workout list wins; the lone workout is the fallback. */
internal fun dashboardActivitiesForDay(data: DashboardData): List<ExerciseData> =
    data.workouts.ifEmpty { data.workout?.let(::listOf).orEmpty() }

private val DashboardScrollTopPadding = 0.dp
private val DashboardScrollBottomPadding = 24.dp
private val DashboardQuickActionsTopPadding = DashboardItemGap

@Composable
internal fun DashboardContent(
    data: DashboardData,
    listState: androidx.compose.foundation.lazy.LazyListState = androidx.compose.foundation.lazy.rememberLazyListState(),
    header: @Composable () -> Unit = {},
    /** The day the user asked for, ahead of [data] while a switch loads. */
    selectedDate: LocalDate = data.date,
    display: DashboardDisplayState,
    /** The workouts of the days before [data]'s, newest first, listed under the day's own. */
    earlierWorkouts: List<ExerciseData> = emptyList(),
    historyState: DashboardWorkoutHistoryState? = null,
    periodState: DashboardUiState? = null,
    onSelectRange: (tech.mmarca.openvitals.core.period.TimeRange) -> Unit = {},
    onLoadMoreWorkouts: () -> Unit = {},
    unitFormatter: UnitFormatter,
    dateTimeFormatterProvider: DateTimeFormatterProvider,
    canGoForward: Boolean,
    isRefreshing: Boolean,
    syncPaused: Boolean = false,
    /** When Health Connect's refusal ends; the banner counts down to it. Null while it answers. */
    rateLimitDeadlineEpochMillis: Long? = null,
    dashboardWidgets: List<DashboardWidgetId>,
    isEditingDashboard: Boolean,
    sortEmptyTilesLast: Boolean = true,
    onPreviousDay: () -> Unit,
    onNextDay: () -> Unit,
    onOpenCalendar: () -> Unit,
    onMoveWidgetToTarget: (DashboardWidgetId, DashboardWidgetId) -> Unit,
    onReorderWidgets: (List<DashboardWidgetId>) -> Unit = {},
    onRemoveWidget: (DashboardWidgetId) -> Unit,
    widgetSizes: Map<DashboardWidgetId, Int> = emptyMap(),
    widgetDetailCounts: Map<DashboardWidgetId, Int> = emptyMap(),
    onSetWidgetDetailCount: (DashboardWidgetId, Int) -> Unit = { _, _ -> },
    pagedLayout: Boolean = false,
    /** The id, the chosen spaces and the tile's default spaces. */
    onSetWidgetSize: (DashboardWidgetId, Int, Int) -> Unit = { _, _, _ -> },
    onSetPagedLayout: (Boolean) -> Unit = {},
    onAddWidget: (DashboardWidgetId) -> Unit,
    onOpenMetric: (DashboardWidgetId) -> Unit,
    onSyncWatch: () -> Unit = {},
    onOpenActivities: () -> Unit,
    onOpenActivity: (String) -> Unit,
    onEditActivity: (String) -> Unit,
    onDeleteActivity: (String) -> Unit,
    onOpenLog: () -> Unit,
    onStartActivity: () -> Unit,
    onToggleDashboardEdit: () -> Unit,
    /** The widgets the user placed. Only these keep an unsupported metric in the edit grid. */
    placedWidgetIds: Set<DashboardWidgetId> = emptySet(),
    /** The rings' and the home screen's tiles as drawn, for the home screen's palette. */
    onPaletteIds: (DashboardPaletteIds) -> Unit = {},
) {
    val zone = ZoneId.systemDefault()
    val specWidgetIds = remember(dashboardWidgets, isEditingDashboard) {
        if (isEditingDashboard) {
            DashboardEditableWidgetIds
        } else {
            dashboardWidgets
        }
    }
    // While a switch loads, the tiles read "loading" rather than the old day's numbers.
    // Ordering keeps the old day's partition until the new day lands.
    val awaitingSelectedDay = data.date != selectedDate ||
        (periodState != null && data.period != periodState.dashboardPeriod().takeIf {
            periodState.selectedRange != tech.mmarca.openvitals.core.period.TimeRange.DAY
        })
    val widgetDisplay = remember(display, awaitingSelectedDay) {
        if (awaitingSelectedDay) {
            display.copy(
                widgets = display.widgets.mapValues { (_, model) -> model.copy(isLoading = true) },
            )
        } else {
            display
        }
    }
    val specs = dashboardWidgetSpecs(
        detailCounts = widgetDetailCounts,
        display = widgetDisplay,
        unitFormatter = unitFormatter,
        widgetIds = specWidgetIds,
        isEditingDashboard = isEditingDashboard,
        onOpenMetric = onOpenMetric,
        onSyncWatch = onSyncWatch,
    )
    val specsById = remember(specs) { specs.associateBy { it.id } }
    val visibleIds = remember(
        dashboardWidgets,
        placedWidgetIds,
        specsById,
        display,
        isEditingDashboard,
        sortEmptyTilesLast,
    ) {
        dashboardVisibleWidgetIds(
            dashboardWidgets = dashboardWidgets,
            specIds = specsById.keys,
            display = display,
            isEditingDashboard = isEditingDashboard,
            placedWidgetIds = placedWidgetIds,
            sortEmptyTilesLast = sortEmptyTilesLast,
        )
    }
    // The palette follows what the home screen shows, not the saved order; the editor's
    // grid is not the home screen, so it leaves the palette as it was.
    if (!isEditingDashboard) {
        val paletteIds = remember(visibleIds, specsById, widgetSizes, pagedLayout) {
            dashboardPaletteIds(
                visibleIds = visibleIds,
                hasHero = { specsById[it]?.hero != null },
                sizeOf = { id -> specsById[id]?.let { dashboardTileSize(it, widgetSizes) } },
                paged = pagedLayout,
            )
        }
        val reportPalette by androidx.compose.runtime.rememberUpdatedState(onPaletteIds)
        androidx.compose.runtime.LaunchedEffect(paletteIds) { reportPalette(paletteIds) }
    }
    val hiddenSpecs = remember(isEditingDashboard, specs, visibleIds) {
        val trayIds = dashboardTrayWidgetIds(
            specIds = specs.map { it.id },
            visibleIds = visibleIds,
            isEditingDashboard = isEditingDashboard,
        ).toSet()
        specs.filter { it.id in trayIds }
    }
    var activityPendingDelete by remember { mutableStateOf<ExerciseData?>(null) }

    Box(
        modifier = Modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 1080.dp),
        ) {
            if (syncPaused || rateLimitDeadlineEpochMillis != null) {
                HealthConnectSyncStatusBanner(
                    syncPaused = syncPaused,
                    syncInProgress = false,
                    rateLimitDeadlineEpochMillis = rateLimitDeadlineEpochMillis,
                    modifier = Modifier.padding(
                        start = DashboardScreenPadding,
                        end = DashboardScreenPadding,
                        top = DashboardScrollTopPadding,
                    ),
                )
            }

            // A tile carried to the top or bottom edge in the editor scrolls the list.
            val dragAutoScroll = remember(listState) { tech.mmarca.openvitals.ui.components.DragAutoScroll(listState) }
            // On the first screen "Activities" sits at the foot of the screen, whatever its height.
            // Read only while the bar is laid out: a change moves the bar and recomposes nothing.
            val activitiesFootExtra = rememberActivitiesFootExtra(listState, enabled = !isEditingDashboard)
            val activitiesFootExtraPx = remember(activitiesFootExtra) { { activitiesFootExtra.intValue } }
            androidx.compose.runtime.CompositionLocalProvider(
                tech.mmarca.openvitals.ui.components.LocalDragAutoScroll provides dragAutoScroll,
            ) {
            androidx.compose.foundation.lazy.LazyColumn(
                state = listState,
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .then(tech.mmarca.openvitals.ui.components.dragAutoScrollViewportModifier(dragAutoScroll)),
                contentPadding = PaddingValues(
                    top = DashboardScrollTopPadding,
                    bottom = DashboardScrollBottomPadding,
                ),
            ) {
                item(key = "dashboard_header") { header() }
                // Explicit keys, or a change above re-creates every sibling below.
                item(key = "day_navigator") {
                    if (periodState != null) DashboardPeriodSelector(
                        state = periodState,
                        onSelectRange = onSelectRange,
                        onPrevious = onPreviousDay,
                        onNext = onNextDay,
                        onOpenCalendar = onOpenCalendar,
                        modifier = Modifier.padding(horizontal = DashboardScreenPadding),
                    ) else DayNavigator(
                        date = selectedDate,
                        canGoForward = canGoForward,
                        onPreviousDay = onPreviousDay,
                        onNextDay = onNextDay,
                        onOpenCalendar = onOpenCalendar,
                        modifier = Modifier.padding(
                            horizontal = DashboardScreenPadding,
                            vertical = 4.dp,
                        ),
                    )
                }

                item(key = "widgets") {
                    // The tile page survives the per-day key below.
                    val tilePage = androidx.compose.runtime.saveable.rememberSaveable { androidx.compose.runtime.mutableIntStateOf(0) }
                    androidx.compose.runtime.CompositionLocalProvider(LocalDashboardTilePage provides tilePage) {
                    // Reveal animations play once per day on display.
                    // The editor and the dashboard swap in place: the one leaving fades out,
                    // then the other fades in. The height jumps while neither is visible.
                    key(data.date) { androidx.compose.animation.AnimatedContent(
                        targetState = isEditingDashboard,
                        contentAlignment = Alignment.TopCenter,
                        transitionSpec = {
                            val motion = tech.mmarca.openvitals.ui.theme.ScreenMotion
                            (motion.fadeThroughEnter() togetherWith motion.fadeThroughExit()) using
                                androidx.compose.animation.SizeTransform(clip = true) { _, _ ->
                                    androidx.compose.animation.core.snap(motion.FadeThroughOutMillis)
                                }
                        },
                        label = "dashboardEditTransition",
                    ) { editing ->
                        DashboardWidgetCarousel(
                            visibleIds = visibleIds,
                            specsById = specsById,
                            isEditingDashboard = editing,
                            onMoveWidgetToTarget = onMoveWidgetToTarget,
                            onReorderWidgets = onReorderWidgets,
                            onRemoveWidget = onRemoveWidget,
                            widgetSizes = widgetSizes,
                            onSetWidgetDetailCount = onSetWidgetDetailCount,
                            pagedLayout = pagedLayout,
                            onSetWidgetSize = onSetWidgetSize,
                            onSetPagedLayout = onSetPagedLayout,
                            actionContent = {
                                DashboardQuickActions(
                                    onOpenLog = onOpenLog,
                                    onStartActivity = onStartActivity,
                                    // One item gap under the rings.
                                    modifier = Modifier.padding(
                                        start = DashboardScreenPadding,
                                        end = DashboardScreenPadding,
                                        top = DashboardQuickActionsTopPadding,
                                    ),
                                )
                            },
                            hiddenContent = {
                                if (editing) {
                                    DashboardHiddenWidgets(
                                        hiddenSpecs = hiddenSpecs,
                                        onAddWidget = onAddWidget,
                                    )
                                }
                            },
                        )
                    } }
                    }
                }

                // The sensor-status card is absent: the top-bar battery action is the entry point.

                dashboardActivitiesToday(
                    // The old day's workouts must not sit under the new day's date.
                    workouts = if (awaitingSelectedDay) {
                        emptyList()
                    } else {
                        // The selected day first, then back through the days before it.
                        val ofDay = dashboardActivitiesForDay(data)
                        val shown = ofDay.map { it.id }.toSet()
                        val all = ofDay + earlierWorkouts.filterNot { it.id in shown }
                        // Arranging the tiles needs no year of sessions under them: the latest few.
                        if (isEditingDashboard) all.take(EditingWorkoutCount) else all
                    },
                    isLoading = awaitingSelectedDay,
                    zone = zone,
                    unitFormatter = unitFormatter,
                    dateTimeFormatterProvider = dateTimeFormatterProvider,
                    onOpenActivities = onOpenActivities,
                    onOpenActivity = onOpenActivity,
                    onEditActivity = onEditActivity,
                    onRequestDeleteActivity = { workout -> activityPendingDelete = workout },
                    extraTopPx = activitiesFootExtraPx,
                )

                if (historyState != null && !awaitingSelectedDay && !isEditingDashboard) {
                    item(key = "activity_history_control") {
                        DashboardWorkoutHistoryControl(historyState, onLoadMoreWorkouts)
                    }
                }
                item(key = "bottom_spacer") { Spacer(Modifier.height(10.dp)) }
            }
            }
        }

        activityPendingDelete?.let { workout ->
            DeleteActivityConfirmationDialog(
                workout = workout,
                onDismiss = { activityPendingDelete = null },
                onConfirm = {
                    activityPendingDelete = null
                    onDeleteActivity(workout.id)
                },
            )
        }
    }
}

/** The sessions left under the tiles while they are being arranged. */
private const val EditingWorkoutCount = 3
