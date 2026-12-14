package tech.mmarca.openvitals.features.dashboard

import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.IntState
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity

/** The air under the "Activities" bar at the foot of the first screen. */
internal val DashboardActivitiesFootRoom = DashboardItemGap

/**
 * Extra room above "Activities", in pixels, so that on the first screen the bar sits at the
 * foot of the screen on any phone, [footRoomPx] above the bottom edge. [itemBottomPx] is where
 * the bar's item ends now, [currentExtraPx] the room it already has: the answer does not depend
 * on it, so it settles at once. When the screen is too short for the bar, there is no extra.
 */
internal fun activitiesFootExtraPx(
    viewportEndPx: Int,
    itemBottomPx: Int,
    currentExtraPx: Int,
    footRoomPx: Int,
): Int = (viewportEndPx - footRoomPx - (itemBottomPx - currentExtraPx)).coerceAtLeast(0)

/**
 * A change smaller than this is not applied. Without it the room could go back and forth by a
 * pixel on every frame (rounding between pixels and dp), re-laying out the dashboard without
 * end at the top of the list: taps were slow and scrolling stuttered (2.17.39 to 2.17.41).
 */
internal const val ActivitiesFootTolerancePx = 2

/** The next room above "Activities": the [computedPx] one, unless it is within the tolerance of [currentPx]. */
internal fun nextActivitiesFootExtraPx(currentPx: Int, computedPx: Int): Int =
    if (kotlin.math.abs(computedPx - currentPx) <= ActivitiesFootTolerancePx) currentPx else computedPx

/**
 * Watches the list while it shows its top and holds the room, in pixels, to put above
 * "Activities". The bar reads it while it is laid out, so a change moves the bar alone and
 * recomposes nothing. Scrolled away, it keeps the last value, so nothing moves under the finger.
 * Editing the dashboard turns it off.
 */
@Composable
internal fun rememberActivitiesFootExtra(listState: LazyListState, enabled: Boolean): IntState {
    val extraPx = remember { mutableIntStateOf(0) }
    val density = LocalDensity.current
    // The header's own bottom padding is half an item gap: the bar's edge is that far above the item's.
    val footRoomPx = with(density) { (DashboardActivitiesFootRoom - DashboardItemGap / 2).roundToPx() }
    LaunchedEffect(listState, enabled, footRoomPx) {
        if (!enabled) {
            extraPx.intValue = 0
            return@LaunchedEffect
        }
        snapshotFlow { listState.layoutInfo }.collect { info ->
            if (listState.firstVisibleItemIndex != 0 || listState.firstVisibleItemScrollOffset != 0) return@collect
            val header = info.visibleItemsInfo.firstOrNull { it.key == ActivitiesHeaderKey } ?: return@collect
            val current = extraPx.intValue
            extraPx.intValue = nextActivitiesFootExtraPx(
                currentPx = current,
                computedPx = activitiesFootExtraPx(
                    viewportEndPx = info.viewportEndOffset - info.afterContentPadding,
                    itemBottomPx = header.offset + header.size,
                    currentExtraPx = current,
                    footRoomPx = footRoomPx,
                ),
            )
        }
    }
    return extraPx
}

/** Adds [extraTopPx] pixels above the content while laying it out: no recomposition when it changes. */
internal fun Modifier.extraTopSpace(extraTopPx: () -> Int): Modifier = layout { measurable, constraints ->
    val extra = extraTopPx().coerceAtLeast(0)
    val placeable = measurable.measure(constraints)
    layout(placeable.width, placeable.height + extra) { placeable.place(0, extra) }
}

internal const val ActivitiesHeaderKey = "activities_header"
