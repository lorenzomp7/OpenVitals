package tech.mmarca.openvitals.features.dashboard

import tech.mmarca.openvitals.ui.theme.LayoutMetrics
import androidx.compose.material.icons.automirrored.outlined.List
import tech.mmarca.openvitals.ui.theme.Spacing

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.staggeredgrid.LazyVerticalStaggeredGrid
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridCells
import androidx.compose.foundation.lazy.staggeredgrid.itemsIndexed
import androidx.compose.foundation.lazy.staggeredgrid.rememberLazyStaggeredGridState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Accessible
import androidx.compose.material.icons.automirrored.outlined.DirectionsRun
import androidx.compose.material.icons.automirrored.outlined.DirectionsWalk
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Bed
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.DeviceThermostat
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Favorite
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.LocalDrink
import androidx.compose.material.icons.outlined.LocalFireDepartment
import androidx.compose.material.icons.outlined.MonitorWeight
import androidx.compose.material.icons.outlined.Restaurant
import androidx.compose.material.icons.outlined.SelfImprovement
import androidx.compose.material.icons.outlined.Stairs
import androidx.compose.material.icons.outlined.Straighten
import androidx.compose.material.icons.outlined.Terrain
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalMinimumInteractiveComponentSize
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.PointerInputScope
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import sh.calvin.reorderable.DragGestureDetector
import sh.calvin.reorderable.ReorderableItem
import sh.calvin.reorderable.rememberReorderableLazyStaggeredGridState
import tech.mmarca.openvitals.ui.theme.Motion
import tech.mmarca.openvitals.ui.theme.loopingMotionAllowed
import tech.mmarca.openvitals.R
import tech.mmarca.openvitals.domain.insights.SleepScoreConfidence
import tech.mmarca.openvitals.core.presentation.DateTimeFormatterProvider
import tech.mmarca.openvitals.core.presentation.DisplayValue
import tech.mmarca.openvitals.core.presentation.UnitFormatter
import tech.mmarca.openvitals.domain.model.CaloriesBurnedSource
import tech.mmarca.openvitals.domain.model.DashboardData
import tech.mmarca.openvitals.domain.model.DashboardWeeklyCardioLoad
import tech.mmarca.openvitals.domain.model.ExerciseData
import tech.mmarca.openvitals.features.activity.exerciseTypeIcon
import tech.mmarca.openvitals.features.activity.exerciseTypeLabel
import tech.mmarca.openvitals.ui.components.AutoResizeText
import tech.mmarca.openvitals.healthconnect.SyncedSourceOverlay
import tech.mmarca.openvitals.ui.components.SourceChip
import tech.mmarca.openvitals.ui.components.DayNavigator
import tech.mmarca.openvitals.ui.components.ErrorMessage
import tech.mmarca.openvitals.ui.components.FullScreenLoading
import tech.mmarca.openvitals.ui.components.HealthDatePickerDialog
import tech.mmarca.openvitals.features.dashboard.components.DashboardSummaryCard
import tech.mmarca.openvitals.features.dashboard.components.MetricStatCard
import tech.mmarca.openvitals.ui.components.OpenVitalsCard
import tech.mmarca.openvitals.ui.components.MetricCardPlaceholder
import tech.mmarca.openvitals.ui.components.PullToRefreshBox
import tech.mmarca.openvitals.ui.components.SectionHeader
import tech.mmarca.openvitals.ui.components.OpenVitalsIconButton
import tech.mmarca.openvitals.ui.components.OpenVitalsOutlinedButton
import tech.mmarca.openvitals.ui.components.OpenVitalsButton
import tech.mmarca.openvitals.ui.theme.ActiveCaloriesColor
import tech.mmarca.openvitals.ui.theme.BodyFatColor
import tech.mmarca.openvitals.ui.theme.CaloriesColor
import tech.mmarca.openvitals.ui.theme.CycleColor
import tech.mmarca.openvitals.ui.theme.DistanceColor
import tech.mmarca.openvitals.ui.theme.ElevationColor
import tech.mmarca.openvitals.ui.theme.FloorsColor
import tech.mmarca.openvitals.ui.theme.HeartColor
import tech.mmarca.openvitals.ui.theme.HydrationColor
import tech.mmarca.openvitals.ui.theme.MindfulnessColor
import tech.mmarca.openvitals.ui.theme.NutritionColor
import tech.mmarca.openvitals.ui.theme.SleepColor
import tech.mmarca.openvitals.ui.theme.StepsColor
import tech.mmarca.openvitals.ui.theme.VitalsColor
import tech.mmarca.openvitals.ui.theme.WeightColor
import tech.mmarca.openvitals.ui.theme.WheelchairPushesColor
import tech.mmarca.openvitals.ui.theme.WorkoutColor
import tech.mmarca.openvitals.ui.theme.accentSurfaceContainerColor
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import kotlin.math.roundToInt

private const val DashboardDragLongPressMillis = 500L
private const val DashboardEditWiggleDegrees = 0.45f
private val DashboardCompactWidgetHeight = 82.dp

/** Tile height follows the text scale, clamped to [1.0, 1.6]. */
@Composable
internal fun dashboardWidgetRowHeight(): androidx.compose.ui.unit.Dp =
    DashboardCompactWidgetHeight * androidx.compose.ui.platform.LocalDensity.current.fontScale.coerceIn(1f, 1.6f)

/**
 * One row of tiles as the dashboard lays them out. The edit sheet adds only its controls
 * on top, so a tile keeps the height its text was fitted to while it is edited.
 */
@Composable
internal fun dashboardTileRowHeight(): androidx.compose.ui.unit.Dp = dashboardWidgetRowHeight() + Spacing.md

/** The row of size, count and remove buttons over a tile in the edit sheet. */
internal val DashboardEditControlsHeight = tech.mmarca.openvitals.ui.theme.LayoutMetrics.minTouchTarget

/** A row of the edit sheet: the dashboard's row with the tile's controls on top. */
internal fun dashboardEditRowHeight(tileRowHeight: androidx.compose.ui.unit.Dp): androidx.compose.ui.unit.Dp =
    tileRowHeight + DashboardEditControlsHeight

private val DashboardWidgetGridSpacing = 12.dp
private val DashboardWidgetHorizontalPadding = DashboardScreenPadding
private val DashboardWidgetSectionPadding = 8.dp
private val DashboardCardHeightWeight = 12.dp
private val DashboardPillIconSize = 36.dp
private val DashboardPillIconCircle = 20.dp
private val DashboardPillProgressHeight = 4.dp
private val DashboardCircleWidgetStroke = 12.dp

@Composable
private fun dashboardContainerColor(hasProgress: Boolean): Color =
    if (hasProgress) {
        MaterialTheme.colorScheme.surfaceContainerHigh
    } else {
        MaterialTheme.colorScheme.surfaceContainer
    }

@Composable
private fun dashboardIconContainerColor(accentColor: Color): Color =
    accentSurfaceContainerColor(
        accentColor = accentColor,
        amoledAlpha = 0.2f,
        fallback = MaterialTheme.colorScheme.surfaceContainerHighest,
    )

@Composable
private fun dashboardAccentTrackColor(accentColor: Color): Color =
    accentSurfaceContainerColor(
        accentColor = accentColor,
        amoledAlpha = 0.24f,
        fallback = MaterialTheme.colorScheme.outlineVariant,
    )

@Composable
private fun dashboardProgressFillColor(accentColor: Color): Color =
    accentColor.copy(alpha = 0.62f)

@Composable
internal fun DashboardWidgetGrid(
    ids: List<DashboardWidgetId>,
    rows: Int,
    specsById: Map<DashboardWidgetId, DashboardWidgetSpec>,
    isEditingDashboard: Boolean,
    widgetBounds: MutableMap<DashboardWidgetId, Rect>,
    dragOverlayWidgetId: DashboardWidgetId?,
    dropTargetWidgetId: DashboardWidgetId? = null,
    onDraggingWidgetChanged: (DashboardWidgetId?) -> Unit,
    onDraggingWidgetBoundsChanged: (DashboardWidgetId, Rect) -> Unit,
    onDragWidgetBy: (DashboardWidgetId, Offset) -> Unit,
    onDropWidget: (DashboardWidgetId) -> Unit,
    onMoveWidgetToTarget: (DashboardWidgetId, DashboardWidgetId) -> Unit,
    onRemoveWidget: (DashboardWidgetId) -> Unit,
    modifier: Modifier = Modifier,
    /** The size each tile will have outside edit mode, shown on its size button. */
    sizeOf: (DashboardWidgetId) -> DashboardTileSize? = { null },
    onCycleWidgetSize: ((DashboardWidgetId) -> Unit)? = null,
    topPadding: Dp = DashboardWidgetSectionPadding,
    bottomPadding: Dp = DashboardWidgetSectionPadding,
    /** Sizes the section so a full-span widget is square, as the shipped design draws the hero rings. */
    squareRowSpan: Boolean = false,
    /** With the sideways pages on, the edit grid is cut into the same pages, each labelled. */
    pagedRows: Int? = null,
) {
    val placements = packDashboardTiles(
        ids.mapNotNull { id -> specsById[id]?.let { id to (sizeOf(id) ?: dashboardTileSize(it, emptyMap())) } },
        rowsPerPage = pagedRows,
    )
    if (placements.isEmpty()) return
    val rowHeight = dashboardTileRowHeight().let { if (isEditingDashboard) dashboardEditRowHeight(it) else it }
    val gridModifier = modifier.fillMaxWidth().padding(
        start = DashboardWidgetHorizontalPadding, end = DashboardWidgetHorizontalPadding,
        top = topPadding, bottom = bottomPadding,
    )
    val tile: @Composable (DashboardTilePlacement) -> Unit = { placement ->
        val spec = specsById.getValue(placement.id)
        val index = ids.indexOf(spec.id)
        val sizedSpec = spec.copy(content = { tileModifier ->
            Box(tileModifier) { DashboardSizedTile(spec, placement.size) }
        })
        DashboardWidgetTile(
            spec = sizedSpec,
            specsById = specsById + (spec.id to sizedSpec),
            isEditingDashboard = isEditingDashboard,
            isDragging = dragOverlayWidgetId == spec.id,
            hideContent = dragOverlayWidgetId == spec.id,
            dragHandleModifier = Modifier.pointerInput(spec.id, isEditingDashboard) {
                if (isEditingDashboard) detectDragGesturesAfterLongPress(
                    onDragStart = { onDraggingWidgetChanged(spec.id) },
                    onDragEnd = { onDropWidget(spec.id); onDraggingWidgetChanged(null) },
                    onDragCancel = { onDraggingWidgetChanged(null) },
                    onDrag = { change, amount -> change.consume(); onDragWidgetBy(spec.id, amount) },
                )
            },
            onRemove = { onRemoveWidget(spec.id) },
            sizeLabel = placement.size.spaces.toString(),
            onCycleSize = onCycleWidgetSize?.let { cycle -> { cycle(spec.id) } },
            onMovePrevious = ids.getOrNull(index - 1)?.let { target -> { onMoveWidgetToTarget(spec.id, target) } },
            onMoveNext = ids.getOrNull(index + 1)?.let { target -> { onMoveWidgetToTarget(spec.id, target) } },
            modifier = Modifier.fillMaxSize()
                .then(if (dropTargetWidgetId == spec.id) Modifier.border(Spacing.xs / 2, MaterialTheme.colorScheme.primary,
                    tech.mmarca.openvitals.features.dashboard.components.DashboardTileShape) else Modifier)
                .onGloballyPositioned { coordinates ->
                val bounds = coordinates.boundsInRoot()
                widgetBounds[spec.id] = bounds
                if (dragOverlayWidgetId == spec.id) onDraggingWidgetBoundsChanged(spec.id, bounds)
            },
        )
    }
    if (pagedRows != null) {
        Column(gridModifier, verticalArrangement = Arrangement.spacedBy(Spacing.md)) {
            placements.groupBy { it.page }.toSortedMap().forEach { (page, pagePlacements) ->
                Text(
                    text = stringResource(R.string.dashboard_edit_page_label, page + 1),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary,
                )
                DashboardPlacedTileGrid(
                    placements = pagePlacements,
                    rowHeight = rowHeight,
                    minimumRows = pagedRows,
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(Spacing.xs / 4, MaterialTheme.colorScheme.outlineVariant, MaterialTheme.shapes.large)
                        .padding(Spacing.sm),
                    tile = tile,
                )
            }
        }
        return
    }
    DashboardPlacedTileGrid(placements = placements, rowHeight = rowHeight, modifier = gridModifier, tile = tile)
}

private class DashboardDragGestureDetector(
    private val onDragDelta: (Offset) -> Unit,
) : DragGestureDetector {
    override suspend fun PointerInputScope.detect(
        onDragStart: (Offset) -> Unit,
        onDragEnd: () -> Unit,
        onDragCancel: () -> Unit,
        onDrag: (change: PointerInputChange, dragAmount: Offset) -> Unit,
    ) {
        with(DragGestureDetector.LongPress) {
            detect(
                onDragStart = onDragStart,
                onDragEnd = onDragEnd,
                onDragCancel = onDragCancel,
                onDrag = { change, dragAmount ->
                    onDragDelta(dragAmount)
                    onDrag(change, dragAmount)
                },
            )
        }
    }
}

@Composable
internal fun DashboardHiddenWidgets(
    hiddenSpecs: List<DashboardWidgetSpec>,
    onAddWidget: (DashboardWidgetId) -> Unit,
) {
    SectionHeader(stringResource(R.string.dashboard_add_widgets))

    if (hiddenSpecs.isEmpty()) {
        Text(
            text = stringResource(R.string.dashboard_all_widgets_added),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
        )
    } else {
        hiddenSpecs.forEach { spec ->
            OpenVitalsOutlinedButton(
                onClick = { onAddWidget(spec.id) },
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 4.dp),
            ) {
                Icon(Icons.Outlined.Add, contentDescription = null)
                Text(
                    text = spec.title,
                    modifier = Modifier.padding(start = 8.dp),
                )
            }
        }
    }
}

@Composable
internal fun DashboardWidgetTile(
    spec: DashboardWidgetSpec,
    specsById: Map<DashboardWidgetId, DashboardWidgetSpec>,
    isEditingDashboard: Boolean,
    isDragging: Boolean,
    hideContent: Boolean = false,
    dragHandleModifier: Modifier,
    onRemove: () -> Unit,
    onMovePrevious: (() -> Unit)?,
    onMoveNext: (() -> Unit)?,
    modifier: Modifier = Modifier,
    /** The spaces this tile takes outside edit mode; tapping the button moves to the next size. */
    sizeLabel: String? = null,
    onCycleSize: (() -> Unit)? = null,
    /** How many values the tile shows; tapping opens the tile's options, as the size does. */
    detailCount: Int? = null,
) {
    val wiggleRotation = 0f
    val removeWidgetLabel = stringResource(R.string.cd_remove_widget)
    val movePreviousLabel = stringResource(R.string.cd_move_widget_up)
    val moveNextLabel = stringResource(R.string.cd_move_widget_down)
    val editSemanticsModifier = if (isEditingDashboard) {
        Modifier.semantics {
            contentDescription = spec.title
            customActions = buildList {
                onMovePrevious?.let { action ->
                    add(
                        CustomAccessibilityAction(movePreviousLabel) {
                            action()
                            true
                        }
                    )
                }
                onMoveNext?.let { action ->
                    add(
                        CustomAccessibilityAction(moveNextLabel) {
                            action()
                            true
                        }
                    )
                }
                add(
                    CustomAccessibilityAction(removeWidgetLabel) {
                        onRemove()
                        true
                    }
                )
            }
        }
    } else {
        Modifier
    }

    Box(
        modifier = modifier
            .zIndex(if (isDragging) 1f else 0f)
            .graphicsLayer {
                alpha = if (hideContent) 0.25f else 1f
                rotationZ = if (isEditingDashboard && !isDragging) wiggleRotation else 0f
                // The held tile keeps its size and casts no shadow.
            }
            .then(editSemanticsModifier)
            .then(dragHandleModifier),
    ) {
        AnimatedContent(
            targetState = spec.id,
            modifier = Modifier.fillMaxSize().padding(top = if (isEditingDashboard) DashboardEditControlsHeight else 0.dp),
            label = "DashboardWidgetSwap",
        ) { widgetId ->
            val displayedSpec = specsById[widgetId] ?: spec
            displayedSpec.content(Modifier.fillMaxSize())
        }
        if (isEditingDashboard) {
            DashboardEditTileControls(
                sizeLabel = sizeLabel,
                detailCount = detailCount,
                onCycleSize = onCycleSize,
                onRemove = onRemove,
                removeWidgetLabel = removeWidgetLabel,
                modifier = Modifier.align(Alignment.TopStart),
            )
        }
    }
}

/** The band above a tile in edit mode: its shape and value count, and remove. */
@Composable
private fun DashboardEditTileControls(
    sizeLabel: String?,
    detailCount: Int?,
    onCycleSize: (() -> Unit)?,
    onRemove: () -> Unit,
    removeWidgetLabel: String,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier.fillMaxWidth().height(LayoutMetrics.minTouchTarget),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Spacing.xs),
    ) {
        Spacer(Modifier.weight(1f))
        if (sizeLabel != null && onCycleSize != null) {
            DashboardEditChip(text = sizeLabel, onClick = onCycleSize, emphasized = true)
        }
        if (detailCount != null && onCycleSize != null) {
            DashboardEditChip(
                text = detailCount.toString(),
                icon = Icons.AutoMirrored.Outlined.List,
                onClick = onCycleSize,
                emphasized = false,
            )
        }
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier.size(LayoutMetrics.minTouchTarget).clickable(
                onClickLabel = removeWidgetLabel,
                onClick = onRemove,
            ),
        ) {
            Icon(
                imageVector = Icons.Outlined.Close,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.size(Spacing.lg + Spacing.xs / 2),
            )
        }
    }
}

@Composable
private fun DashboardEditChip(
    text: String,
    onClick: (() -> Unit)?,
    emphasized: Boolean,
    icon: ImageVector? = null,
) {
    val container = if (emphasized) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainerHigh
    val content = if (emphasized) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface
    Row(
        modifier = Modifier
            .clip(CircleShape)
            .background(container)
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(horizontal = Spacing.sm + Spacing.xs, vertical = Spacing.xs + Spacing.xs / 2),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Spacing.xs),
    ) {
        if (icon != null) {
            Icon(icon, contentDescription = null, tint = content, modifier = Modifier.size(Spacing.lg))
        }
        Text(text = text, style = MaterialTheme.typography.labelLarge, color = content)
    }
}

@Composable
internal fun DashboardMetricStatWidget(
    title: String,
    value: DisplayValue,
    icon: ImageVector,
    accentColor: Color,
    modifier: Modifier = Modifier,
    progress: DashboardWidgetProgress? = null,
    message: String? = null,
    subtitle: String? = null,
    subtitleColor: Color = MaterialTheme.colorScheme.onSurfaceVariant,
    showTitle: Boolean = true,
    trailing: (@Composable () -> Unit)? = null,
    onClick: (() -> Unit)? = null,
) {
    MetricStatCard(
        title = title,
        value = value,
        icon = icon,
        accentColor = accentColor,
        modifier = modifier,
        message = message,
        subtitle = subtitle,
        subtitleColor = subtitleColor,
        showTitle = showTitle,
        progressFraction = progress?.fraction,
        onClick = onClick,
    )
}

@Composable
internal fun DashboardPillWidget(
    title: String,
    value: DisplayValue,
    icon: ImageVector,
    accentColor: Color,
    modifier: Modifier = Modifier,
    progress: DashboardWidgetProgress? = null,
    message: String? = null,
    subtitle: String? = null,
    subtitleColor: Color = MaterialTheme.colorScheme.onSurfaceVariant,
    showTitle: Boolean = true,
    trailing: (@Composable () -> Unit)? = null,
    onClick: (() -> Unit)? = null,
) {
    // The stat-tile look. An empty tile drops its underline and subtitle.
    MetricStatCard(
        title = title,
        value = value,
        icon = icon,
        accentColor = accentColor,
        modifier = modifier,
        message = message,
        subtitle = subtitle,
        subtitleColor = subtitleColor,
        showTitle = showTitle,
        progressFraction = if (message == null) progress?.fraction else null,
        trailing = trailing,
        onClick = onClick,
    )
}

@Composable
internal fun DashboardCircleWidget(
    title: String,
    value: DisplayValue,
    icon: ImageVector,
    accentColor: Color,
    progress: DashboardWidgetProgress,
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
) {
    DashboardSummaryCard(
        title = title,
        value = value,
        icon = icon,
        accentColor = accentColor,
        progress = progress,
        modifier = modifier,
        onClick = onClick,
    )
}

internal fun dashboardDisplayValue(value: DisplayValue): String =
    if (value.unit.isBlank()) {
        value.value
    } else {
        "${value.value} ${value.unit}"
    }

@Composable
internal fun sleepScoreRatingLabel(score: Int): String =
    stringResource(
        when {
            score >= 90 -> R.string.sleep_score_rating_excellent
            score >= 80 -> R.string.sleep_score_rating_good
            score >= 60 -> R.string.sleep_score_rating_fair
            else -> R.string.sleep_score_rating_poor
        }
    )

@Composable
internal fun dashboardGramDisplayValue(value: Double, unitFormatter: UnitFormatter): DisplayValue =
    DisplayValue(unitFormatter.count(value.roundToInt()), stringResource(R.string.unit_grams))

internal fun dashboardGoalProgress(current: Double, target: Double, label: String): DashboardWidgetProgress =
    DashboardWidgetProgress(
        fraction = if (target > 0.0) {
            (current / target).toFloat().coerceIn(0f, 1f)
        } else {
            0f
        },
        label = label,
    )

/** No touch frame round the workout card's source chip: it is a label, not a button. */
internal val WorkoutCardChipTouchFrame = 0.dp

/** The workout card's top row: the icon and the source chip are both this tall. */
internal val WorkoutCardHeaderHeight = 32.dp

/** The duration, "1h 01m", and the workout type, "Strength training": 18 sp, medium. */
internal val WorkoutCardDurationSize = 18.sp
internal val WorkoutCardDurationLineHeight = 24.sp

/** The workout type, "Strength training": 18 sp, medium, like the duration. */
@Composable
internal fun WorkoutCardTypeStyle() = MaterialTheme.typography.titleMedium.copy(
    fontSize = WorkoutCardDurationSize,
    lineHeight = WorkoutCardDurationLineHeight,
)

@Composable
internal fun WorkoutCard(
    workout: ExerciseData,
    zone: ZoneId,
    unitFormatter: UnitFormatter,
    dateTimeFormatterProvider: DateTimeFormatterProvider,
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    onEdit: (() -> Unit)? = null,
) {
    val start = workout.startTime.atZone(zone)
    OpenVitalsCard(
        modifier = modifier.fillMaxWidth(),
        onClick = onClick,
        containerColor = MaterialTheme.colorScheme.surfaceContainer,
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(12.dp),
        ) {
            // The type of workout heads the card ("Strength training"): a card under Activities
            // is a workout already. The icon is as tall as the source chip, so the row's top
            // edge is one line and the card has the same 12 dp above it as under the time.
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(WorkoutCardHeaderHeight)
                        .background(
                            color = dashboardIconContainerColor(WorkoutColor),
                            shape = CircleShape,
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = exerciseTypeIcon(workout.exerciseType),
                        contentDescription = null,
                        tint = WorkoutColor,
                        modifier = Modifier.size(18.dp),
                    )
                }
                Spacer(Modifier.width(8.dp))
                Text(
                    text = exerciseTypeLabel(workout.exerciseType),
                    style = WorkoutCardTypeStyle(),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                if (onEdit != null) {
                OpenVitalsIconButton(
                    onClick = onEdit,
                    modifier = Modifier.size(36.dp),
                ) {
                        Icon(
                            imageVector = Icons.Outlined.Edit,
                            contentDescription = stringResource(R.string.cd_edit_entry),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                }
                if (workout.source.isNotBlank()) {
                    // The chip does nothing on tap; without its 48 dp touch frame the row is
                    // as tall as the chip.
                    CompositionLocalProvider(LocalMinimumInteractiveComponentSize provides WorkoutCardChipTouchFrame) {
                        SourceChip(
                            source = workout.source,
                            synced = SyncedSourceOverlay.isSyncedRecord(workout.clientRecordId),
                            // "Zepp": 14 sp, medium, in the same colour as the date above the card.
                            // The chip is disabled (it does nothing on tap) and would draw its label
                            // at 38 % opacity, which made the 14 sp look smaller than the date.
                            labelStyle = MaterialTheme.typography.labelLarge.copy(
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            ),
                            modifier = Modifier.height(WorkoutCardHeaderHeight),
                        )
                    }
                }
            }
            Spacer(Modifier.weight(1f))
            Spacer(Modifier.height(8.dp))
            Text(
                text = unitFormatter.duration(workout.durationMs),
                style = MaterialTheme.typography.titleMedium.copy(
                    fontSize = WorkoutCardDurationSize,
                    lineHeight = WorkoutCardDurationLineHeight,
                ),
                color = MaterialTheme.colorScheme.onSurface,
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = dateTimeFormatterProvider.shortTime().format(start),
                // "14:07": 12 sp, medium.
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
