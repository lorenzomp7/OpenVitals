package tech.mmarca.openvitals.domain.insights

import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Every screen reads the same thirty days for a date's cardio load. */
class CardioLoadReferenceTest {
    private val day = LocalDate.of(2026, 12, 11)

    @Test fun `the window is the thirty days ending on the date`() {
        val window = cardioLoadReferenceWindow(day)
        assertEquals(LocalDate.of(2026, 11, 12), window.start)
        assertEquals(day, window.endInclusive)
    }

    @Test fun `the resting baseline leaves out days outside the window`() {
        val resting = mapOf(
            day to 54L,
            day.minusDays(1) to 56L,
            day.minusDays(2) to 58L,
            // Thirty-one days back: outside, and far off, so it would move the middle.
            day.minusDays(30) to 90L,
            day.minusDays(31) to 95L,
        )
        assertEquals(56L, cardioLoadRestingBaseline(resting, day))
        assertNull(cardioLoadRestingBaseline(emptyMap(), day))
    }
}
