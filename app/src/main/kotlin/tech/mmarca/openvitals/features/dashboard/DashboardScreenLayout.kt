package tech.mmarca.openvitals.features.dashboard

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.ui.unit.dp
import tech.mmarca.openvitals.ui.theme.WorkoutActionMetrics

internal const val DashboardCarouselEdgeScrollDelayMillis = 450L
internal val DashboardCarouselEdgeScrollThreshold = 56.dp
internal val DashboardScreenPadding = WorkoutActionMetrics.screenGutter
internal val DashboardSectionSeparatorSpacing = 4.dp
internal val DashboardQuickActionHeight = WorkoutActionMetrics.height
internal val DashboardActionsSpacing = WorkoutActionMetrics.spacing
internal val DashboardQuickActionIconSize = 18.dp

// Tighter than the default, so "Start workout" fits on one line.
internal val DashboardQuickActionContentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp)

/**
 * The dashboard has two gaps. Inside a block, 12 dp: the date and the rings, the rings and
 * "Start workout + Log", two rows of tiles, the tiles and their page dots, "Activities" and the
 * activities under it. Between blocks, twice that.
 */
internal val DashboardItemGap = tech.mmarca.openvitals.ui.theme.Spacing.md

/** The air between "Start workout + Log" and the tiles, and between the tiles (or their page dots) and "Activities". */
internal val DashboardSectionGap = DashboardItemGap * 2
