package tech.mmarca.openvitals.features.dashboard

import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Test

/** A tile keeps the dashboard's height in the edit sheet: only its controls are added on top. */
class DashboardEditRowHeightTest {
    @Test fun `a 2x1 tile under its controls is as tall as on the dashboard`() {
        val tileRow = 94.dp
        assertEquals(tileRow, dashboardEditRowHeight(tileRow) - DashboardEditControlsHeight)
    }
}
