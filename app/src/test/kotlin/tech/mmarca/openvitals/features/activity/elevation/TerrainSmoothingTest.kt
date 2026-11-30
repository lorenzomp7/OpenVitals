package tech.mmarca.openvitals.features.activity.elevation

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The terrain profile is smoothed by distance along the route, so a model's cell steps go. */
class TerrainSmoothingTest {
    private val along = List(200) { it * 5.0 }

    @Test fun `a staircase of thirty-metre cells becomes a slope`() {
        // A steady climb read off a coarse model: one height per 30 m cell.
        val stairs = along.map { meters -> (meters / 30.0).toInt() * 3.0 }
        val smooth = smoothTerrainAlong(stairs, along, CoarseModelRadiusMeters)
        val inner = 40 until 160
        val stairJump = inner.maxOf { kotlin.math.abs(stairs[it] - stairs[it - 1]) }
        val smoothJump = inner.maxOf { kotlin.math.abs(smooth[it] - smooth[it - 1]) }
        assertEquals(3.0, stairJump, 1e-9)
        assertTrue("largest step $smoothJump", smoothJump < 1.0)
    }

    @Test fun `a flat route stays flat and its level is kept`() {
        val flat = List(along.size) { 120.0 }
        smoothTerrainAlong(flat, along).forEach { assertEquals(120.0, it, 1e-9) }
    }

    @Test fun `a real hill keeps its height`() {
        // A 60 m hill over a kilometre is not noise: the smoothing must not shave it.
        val hill = along.map { meters -> 60.0 * kotlin.math.sin(Math.PI * meters / along.last()) }
        val smooth = smoothTerrainAlong(hill, along, CoarseModelRadiusMeters)
        assertTrue(smooth.max() > 58.0)
    }
}
