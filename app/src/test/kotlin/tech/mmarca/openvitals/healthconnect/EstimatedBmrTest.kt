package tech.mmarca.openvitals.healthconnect

import java.time.LocalDate
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Without a BMR reading the profile's estimate stands in, one entry a day, never in the future. */
class EstimatedBmrTest {
    private val zone = ZoneId.of("Europe/Rome")

    @Test fun `one entry a day up to today`() {
        val entries = estimatedBmrEntries(1_650.0, LocalDate.of(2026, 11, 1), LocalDate.of(2026, 11, 30), LocalDate.of(2026, 11, 3), zone)
        assertEquals(3, entries.size)
        assertTrue(entries.all { it.kcalPerDay == 1_650.0 && !it.isOpenVitalsEntry })
    }

    @Test fun `no estimate, no entries`() {
        assertTrue(estimatedBmrEntries(null, LocalDate.of(2026, 11, 1), LocalDate.of(2026, 11, 3), LocalDate.of(2026, 11, 3), zone).isEmpty())
    }

    @Test fun `a period wholly ahead gives nothing`() {
        assertTrue(estimatedBmrEntries(1_650.0, LocalDate.of(2026, 12, 1), LocalDate.of(2026, 12, 3), LocalDate.of(2026, 11, 3), zone).isEmpty())
    }
}
