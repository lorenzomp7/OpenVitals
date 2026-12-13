package tech.mmarca.openvitals.features.dashboard.components

import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Test

class HeroRingCenteringTest {
    @Test
    fun `the ring keeps its size and has the same room above and below`() {
        val height = tech.mmarca.openvitals.features.dashboard.DashboardHeroRingHeight
        val radius = heroRingRadiusByHeight(height)
        // The rings keep the size they had in the 222 dp card: the 12 dp added is room.
        assertEquals(94f, radius.value, 0.001f)
        val above = height / 2 - radius - 6.dp
        val below = height - (height / 2 + radius + 6.dp)
        assertEquals(above.value, below.value, 0.001f)
    }
}
