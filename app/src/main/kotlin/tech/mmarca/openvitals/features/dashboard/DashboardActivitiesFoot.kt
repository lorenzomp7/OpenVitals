package tech.mmarca.openvitals.features.dashboard

import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp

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
 * Watches the list while it shows its top and returns the room to put above "Activities".
 * Scrolled away, it keeps the last value, so nothing moves under the finger. Editing the
 * dashboard turns it off.
 */
@Composable
internal fun rememberActivitiesFootPadding(listState: LazyListState, enabled: Boolean): Dp {
    var extraPx by remember { mutableIntStateOf(0) }
    val density = LocalDensity.current
    // The header's own bottom padding is half an item gap: the bar's edge is that far above the item's.
    val footRoomPx = with(density) { (DashboardActivitiesFootRoom - DashboardItemGap / 2).roundToPx() }
    LaunchedEffect(listState, enabled, footRoomPx) {
        if (!enabled) {
            extraPx = 0
            return@LaunchedEffect
        }
        snapshotFlow { listState.layoutInfo }.collect { info ->
            if (listState.firstVisibleItemIndex != 0 || listState.firstVisibleItemScrollOffset != 0) return@collect
            val header = info.visibleItemsInfo.firstOrNull { it.key == ActivitiesHeaderKey } ?: return@collect
            extraPx = activitiesFootExtraPx(
                viewportEndPx = info.viewportEndOffset - info.afterContentPadding,
                itemBottomPx = header.offset + header.size,
                currentExtraPx = extraPx,
                footRoomPx = footRoomPx,
            )
        }
    }
    return with(density) { extraPx.toDp() }
}

internal const val ActivitiesHeaderKey = "activities_header"
