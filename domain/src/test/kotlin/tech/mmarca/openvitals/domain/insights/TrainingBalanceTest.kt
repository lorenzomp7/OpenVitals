package tech.mmarca.openvitals.domain.insights

import java.time.LocalDate
import kotlin.math.abs
import kotlin.math.exp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import tech.mmarca.openvitals.core.period.WeekPeriodMode

class TrainingBalanceTest {
    private val tolerance = 1e-6
    private val firstDay = LocalDate.of(2025, 1, 1)

    private fun run(load: Double, count: Int, from: LocalDate = firstDay): List<DisciplineLoadDay> =
        (0 until count).map {
            DisciplineLoadDay(from.plusDays(it.toLong()), mapOf(CardioLoadDiscipline.RUNNING to load))
        }

    private fun balance(days: List<DisciplineLoadDay>, count: Int = days.size) =
        calculateTrainingBalance(days, firstDay, firstDay.plusDays(count - 1L))

    @Test
    fun `fitness after one time constant of steady load`() {
        val last = balance(run(50.0, 42)).last()

        assertEquals(50.0 * (1.0 - exp(-1.0)), last.fitness, tolerance)
    }

    @Test
    fun `fatigue after one time constant of steady load`() {
        val last = balance(run(50.0, 7)).last()

        assertEquals(50.0 * (1.0 - exp(-1.0)), last.fatigue, tolerance)
    }

    @Test
    fun `a long steady load settles at the load`() {
        val last = balance(run(50.0, 600)).last()

        assertTrue(abs(last.fitness - 50.0) < 0.01)
        assertTrue(abs(last.fatigue - 50.0) < 0.01)
    }

    @Test
    fun `form is yesterday's fitness minus fatigue`() {
        val result = balance(run(50.0, 40))

        assertEquals(0.0, result.first().form, tolerance)
        result.zipWithNext().forEach { (before, day) ->
            assertEquals(before.fitness - before.fatigue, day.form, tolerance)
        }
    }

    @Test
    fun `a week of rest after a long load is fresh`() {
        val days = run(50.0, 600)
        val result = calculateTrainingBalance(days, firstDay, firstDay.plusDays(606))

        val last = result.last()
        assertEquals(50.0 * exp(-6.0 / 42.0) - 50.0 * exp(-6.0 / 7.0), last.form, 0.01)
        assertTrue(last.form > 0.0)
        assertEquals(TrainingFormState.FRESH, trainingFormState(last))
    }

    @Test
    fun `a month of steady load is loading`() {
        val last = balance(run(50.0, 30)).last()

        assertEquals(50.0 * (1.0 - exp(-29.0 / 42.0)) - 50.0 * (1.0 - exp(-29.0 / 7.0)), last.form, 0.01)
        assertTrue(last.form < 0.0)
        assertEquals(TrainingFormState.LOADING, trainingFormState(last))
    }

    @Test
    fun `missing days are rest`() {
        val sparse = run(50.0, 10).filter { it.date.dayOfYear % 2 == 1 }
        val full = (0 until 10).map {
            val date = firstDay.plusDays(it.toLong())
            sparse.firstOrNull { day -> day.date == date } ?: DisciplineLoadDay(date, emptyMap())
        }

        assertEquals(balance(full).last().fitness, balance(sparse, 10).last().fitness, tolerance)
    }

    @Test
    fun `little fitness has no form state`() {
        val last = balance(run(10.0, 3)).last()

        assertTrue(last.fitness < MinimumFitnessForFormState)
        assertNull(trainingFormState(last))
    }

    @Test
    fun `a recovering day sits between loading and fresh`() {
        val day = TrainingBalanceDay(firstDay, load = 0.0, fitness = 40.0, fatigue = 38.0, form = 2.0)

        assertEquals(TrainingFormState.RECOVERING, trainingFormState(day))
    }

    @Test
    fun `thirteen weekly bars hold every day's load over a rolling span`() {
        val end = firstDay.plusDays(200)
        val start = end.minusDays(89)
        val days = run(10.0, 201)

        val summary = summarizeTrainingForm(days, start, end, WeekPeriodMode.LAST_7_DAYS)!!

        assertEquals(13, summary.weeks.size)
        assertEquals(90 * 10.0, summary.weeks.sumOf { it.loads.values.sum() }, tolerance)
        assertEquals(end, summary.weeks.last().end)
        assertEquals(start, summary.weeks.first().start)
        assertEquals(summary.latest.fitness, summary.weeks.last().fitness, tolerance)
        assertEquals(summary.latest.fatigue, summary.weeks.last().fatigue, tolerance)
    }

    @Test
    fun `the current Monday week is cut at the end date`() {
        val wednesday = LocalDate.of(2026, 8, 12)
        val start = wednesday.minusDays(89)
        val days = run(10.0, 90, from = start)

        val summary = summarizeTrainingForm(days, start, wednesday, WeekPeriodMode.MONDAY_TO_SUNDAY)!!

        val current = summary.weeks.last()
        assertEquals(LocalDate.of(2026, 8, 10), current.start)
        assertEquals(wednesday, current.end)
        assertEquals(30.0, current.loads.values.sum(), tolerance)
        assertEquals(wednesday, summary.latest.date)
    }

    @Test
    fun `no load at all gives no summary`() {
        val end = firstDay.plusDays(89)
        val days = (0 until 90).map { DisciplineLoadDay(firstDay.plusDays(it.toLong()), emptyMap()) }

        assertNull(summarizeTrainingForm(days, firstDay, end, WeekPeriodMode.LAST_7_DAYS))
        assertNotNull(summarizeTrainingForm(run(1.0, 90), firstDay, end, WeekPeriodMode.LAST_7_DAYS))
    }
}
