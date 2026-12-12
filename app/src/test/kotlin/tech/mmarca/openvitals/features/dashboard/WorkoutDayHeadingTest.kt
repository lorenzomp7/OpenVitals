package tech.mmarca.openvitals.features.dashboard

import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Every day of the activities list opens with its date, the first day's too. */
class WorkoutDayHeadingTest {
    private val day = LocalDate.of(2026, 12, 11)

    @Test fun `the first activity carries its date`() {
        assertEquals(day, workoutDayHeading(index = 0, day = day, previousDay = null))
    }

    @Test fun `a second activity of the same day has no date of its own`() {
        assertNull(workoutDayHeading(index = 1, day = day, previousDay = day))
    }

    @Test fun `the list crossing into another day shows that day's date`() {
        val earlier = day.minusDays(1)
        assertEquals(earlier, workoutDayHeading(index = 2, day = earlier, previousDay = day))
    }
}
