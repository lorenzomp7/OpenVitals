package tech.mmarca.openvitals.features.dashboard.components

import org.junit.Assert.assertEquals
import org.junit.Test

/** A toggle set to a number of lines shows that many whenever enough candidates fit. */
class PickFittingLinesTest {
    private val fitsShort: (String) -> Int? = { text -> 12.takeIf { text.length <= 10 } }

    @Test fun `a line that does not fit makes room for the next candidate`() {
        val lines = pickFittingLines(listOf("Goal: 8000", "Distance: 4.2 km", "Floors: 3", "Kcal: 210"), 2, fitsShort)
        assertEquals(listOf("Goal: 8000", "Floors: 3"), lines.map { it.first })
    }

    @Test fun `the candidates keep their order and stop at the count`() {
        val lines = pickFittingLines(listOf("a", "b", "c", "d"), 3) { 12 }
        assertEquals(listOf("a", "b", "c"), lines.map { it.first })
    }

    @Test fun `blank candidates are skipped and too few fitting lines show what fits`() {
        val lines = pickFittingLines(listOf("", "a", "far too long a line"), 3, fitsShort)
        assertEquals(listOf("a"), lines.map { it.first })
    }
}
