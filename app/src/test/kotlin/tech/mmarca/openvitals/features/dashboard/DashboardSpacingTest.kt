package tech.mmarca.openvitals.features.dashboard

import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Test

/** The dashboard has two gaps: one inside a block, twice that between blocks. */
class DashboardSpacingTest {
    @Test fun `inside a block 12 dp, between blocks 24`() {
        assertEquals(12.dp, DashboardItemGap)
        assertEquals(DashboardItemGap * 2, DashboardSectionGap)
    }

    @Test fun `a workout card's source chip adds no invisible room above the card's text`() {
        // With the 48 dp touch frame the chip's row grew 8 dp over and under the chip, so the
        // card had more room at the top than under the time at the bottom.
        assertEquals(0.dp, WorkoutCardChipTouchFrame)
    }

    @Test fun `a workout card's icon is as tall as its source chip and the duration is 18 sp`() {
        // Material's assist chip is 32 dp tall: icon and chip share the row's top edge.
        assertEquals(32.dp, WorkoutCardHeaderHeight)
        assertEquals(18f, WorkoutCardDurationSize.value, 0f)
    }

    @Test fun `a day's date sits a block gap below the day before and close to its own card`() {
        // Under the bar: 6 dp, plus the bar's own 6 dp, one item gap.
        assertEquals(DashboardItemGap / 2, workoutDayHeadingTopPadding(0))
        // Between days: 18 dp, plus the 6 dp under the card above, one block gap; 6 dp below it.
        assertEquals(DashboardSectionGap - DashboardItemGap / 2, workoutDayHeadingTopPadding(3))
    }
}
