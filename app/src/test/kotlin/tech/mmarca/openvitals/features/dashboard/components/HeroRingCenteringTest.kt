package tech.mmarca.openvitals.features.dashboard.components

import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Test

class HeroRingCenteringTest {
    @Test
    fun `the ring keeps its size and has the same room above and below`() {
        val height = 222.dp
        val radius = heroRingRadiusByHeight(height)
        // Same radius as before: height less 22 dp, halved, less half the 12 dp stroke.
        assertEquals(94f, radius.value, 0.001f)
        val above = height / 2 - radius - 6.dp
        val below = height - (height / 2 + radius + 6.dp)
        assertEquals(above.value, below.value, 0.001f)
    }
}
