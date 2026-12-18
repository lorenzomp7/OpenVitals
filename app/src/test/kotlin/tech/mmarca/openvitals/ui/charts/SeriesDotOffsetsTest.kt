package tech.mmarca.openvitals.ui.components

import androidx.compose.ui.geometry.Offset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SeriesDotOffsetsTest {

    private fun year(): List<Offset> = List(366) { Offset(it.toFloat(), 10f) }

    @Test fun `a series of dots alone keeps every point of a year`() {
        val positioned = year()
        val drawn = visibleDecimatedOffsets(positioned, 200f)

        val dots = seriesDotOffsets(positioned, drawn, width = 400f, drawLine = false, drawDots = true)

        // 0..366 minus the points past the width: all 366 points sit inside 0..400.
        assertEquals(366, dots.size)
    }

    @Test fun `dots alone leave out the points outside the viewport`() {
        val positioned = year()

        val dots = seriesDotOffsets(positioned, positioned, width = 99.5f, drawLine = false, drawDots = true)

        assertEquals(100, dots.size)
    }

    @Test fun `a line with too many points shows no dots`() {
        val positioned = year()

        assertTrue(seriesDotOffsets(positioned, positioned, 400f, drawLine = true, drawDots = true).isEmpty())
    }

    @Test fun `a line with few points shows its dots`() {
        val few = List(30) { Offset(it.toFloat(), 1f) }

        assertEquals(30, seriesDotOffsets(few, few, 400f, drawLine = true, drawDots = true).size)
    }

    @Test fun `no dots when the series asks for none`() {
        val positioned = year()

        assertTrue(seriesDotOffsets(positioned, positioned, 400f, drawLine = false, drawDots = false).isEmpty())
    }
}
