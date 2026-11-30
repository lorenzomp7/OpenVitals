package tech.mmarca.openvitals.ui.components

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The toggle's wave stays inside the pill's edge, whatever a lobe's shape. */
class ToggleLobeReachTest {
    private val shapes = listOf(0.36f to 0.30f, 0.12f to 0.18f, 0.32f to 0.10f, 0.10f to 0.34f)

    @Test fun `at 100 percent the taller side of every lobe reaches the edge and no further`() {
        shapes.forEach { (up, down) ->
            val (reachUp, reachDown) = toggleLobeReach(up, down, reach = 20f, goal = 1f)
            assertEquals(20f, maxOf(reachUp, reachDown), 0.001f)
            assertTrue(reachUp <= 20f && reachDown <= 20f)
        }
    }

    @Test fun `half the goal is half the reach, in the lobe's own proportion`() {
        val (up, down) = toggleLobeReach(0.32f, 0.10f, reach = 20f, goal = 0.5f)
        assertEquals(10f, up, 0.001f)
        assertEquals(10f * 0.10f / 0.32f, down, 0.001f)
    }

    @Test fun `a goal past 100 percent does not push the wave over the edge`() {
        val (up, down) = toggleLobeReach(0.36f, 0.30f, reach = 20f, goal = 1.6f)
        assertTrue(up <= 20f && down <= 20f)
    }
}
