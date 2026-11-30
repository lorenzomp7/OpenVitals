package tech.mmarca.openvitals.features.dashboard

import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import tech.mmarca.openvitals.core.period.PeriodSelection
import tech.mmarca.openvitals.core.period.TimeRange
import tech.mmarca.openvitals.core.presentation.SharedPeriodSelection

/** One period across the app: what a screen opens on, and when the dashboard follows it. */
class SharedPeriodTest {
    private val today = LocalDate.of(2026, 11, 30)

    @Test fun `before any screen chooses, each screen keeps its own fallback`() {
        val shared = SharedPeriodSelection()
        assertEquals(TimeRange.WEEK, shared.rangeOr(TimeRange.WEEK))
        assertEquals(today, shared.dateOr(today))
    }

    @Test fun `a published month is what the next screen opens on`() {
        val shared = SharedPeriodSelection()
        shared.publish(PeriodSelection(TimeRange.MONTH, today.minusMonths(1)))
        assertEquals(TimeRange.MONTH, shared.rangeOr(TimeRange.DAY))
        assertEquals(today.minusMonths(1), shared.dateOr(today))
    }

    @Test fun `the dashboard follows a period chosen elsewhere`() {
        val month = PeriodSelection(TimeRange.MONTH, today)
        assertTrue(dashboardShouldAdopt(month, TimeRange.DAY, today, onCustomPeriod = false))
        assertTrue(dashboardShouldAdopt(PeriodSelection(TimeRange.DAY, today.minusDays(2)), TimeRange.DAY, today, false))
    }

    @Test fun `the dashboard stays when nothing changed or it shows a custom span`() {
        assertFalse(dashboardShouldAdopt(PeriodSelection(TimeRange.DAY, today), TimeRange.DAY, today, false))
        assertFalse(dashboardShouldAdopt(null, TimeRange.DAY, today, false))
        assertFalse(dashboardShouldAdopt(PeriodSelection(TimeRange.WEEK, today), TimeRange.MONTH, today, onCustomPeriod = true))
    }
}
