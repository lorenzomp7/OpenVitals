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
}
