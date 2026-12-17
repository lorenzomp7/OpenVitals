package tech.mmarca.openvitals.healthconnect

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The decision table of the step-derived distance backfill, by block of hours. A wrong branch double-counts or deletes unrebuildable records. */
class StepDistanceReconcileTest {

    private val zone = ZoneId.of("Europe/Rome")
    private val day = LocalDate.of(2026, 8, 3)
    private val later = Instant.parse("2030-01-01T00:00:00Z")

    private fun hour(h: Int, date: LocalDate = day): Instant =
        date.atStartOfDay(zone).toInstant().plusSeconds(h * 3_600L)

    private fun blocks(
        steps: Map<Instant, Long>,
        foreign: Set<Instant> = emptySet(),
        stride: Double = 0.7,
        now: Instant = later,
    ) = stepDistanceBlocks(steps, foreign, zone, stride, now)

    private fun own(block: StepDistanceBlock, uid: String = "uid") =
        OwnStepDistanceRecord(uid, block.clientRecordId, block.meters, block.end)

    @Test
    fun `consecutive hours with steps make one block`() {
        val result = blocks(mapOf(hour(8) to 1_000L, hour(9) to 500L, hour(10) to 500L))

        val block = result.single()
        assertEquals(hour(8), block.start)
        assertEquals(hour(11), block.end)
        assertEquals(1_400.0, block.meters, 1e-9)
    }

    @Test
    fun `a gap of one hour splits the block`() {
        val result = blocks(mapOf(hour(8) to 1_000L, hour(10) to 1_000L))

        assertEquals(listOf(hour(8), hour(10)), result.map { it.start })
    }

    @Test
    fun `an hour with no steps is not a block`() {
        assertTrue(blocks(mapOf(hour(8) to 0L)).isEmpty())
    }

    @Test
    fun `a block is cut at local midnight`() {
        val result = blocks(mapOf(hour(23) to 1_000L, hour(0, day.plusDays(1)) to 1_000L))

        assertEquals(listOf(hour(23), hour(0, day.plusDays(1))), result.map { it.start })
        assertEquals(hour(0, day.plusDays(1)), result.first().end)
    }

    @Test
    fun `an hour with distance from another app is left out and splits the block`() {
        val result = blocks(
            steps = mapOf(hour(8) to 1_000L, hour(9) to 1_000L, hour(10) to 1_000L),
            foreign = setOf(hour(9)),
        )

        assertEquals(listOf(hour(8), hour(10)), result.map { it.start })
        assertEquals(listOf(700.0, 700.0), result.map { it.meters })
    }

    @Test
    fun `a block does not end in the future`() {
        val now = hour(9).plusSeconds(20 * 60)

        val block = blocks(mapOf(hour(8) to 1_000L, hour(9) to 100L), now = now).single()

        assertEquals(now, block.end)
    }

    @Test
    fun `the id carries the start with its offset`() {
        val block = blocks(mapOf(hour(8) to 1_000L)).single()

        assertEquals("openvitals_stepdistance_2026-08-03T08:00+02:00", block.clientRecordId)
    }

    @Test
    fun `the two 02-00 hours of the fall-back day get different ids`() {
        val fallBack = LocalDate.of(2025, 10, 26)
        val first = fallBack.atStartOfDay(zone).toInstant().plusSeconds(2 * 3_600L)
        val second = first.plusSeconds(3_600L)
        assertEquals(first.atZone(zone).hour, second.atZone(zone).hour)

        assertNotEquals(
            blocks(mapOf(first to 100L)).single().clientRecordId,
            blocks(mapOf(second to 100L)).single().clientRecordId,
        )
    }

    @Test
    fun `a new block is written and nothing is deleted`() {
        val block = blocks(mapOf(hour(8) to 1_000L)).single()

        val actions = stepDistanceReconcileActions(desired = listOf(block), own = emptyList())

        assertEquals(listOf(block), actions.toUpsert)
        assertTrue(actions.toDeleteUids.isEmpty())
    }

    @Test
    fun `an unchanged block needs no action`() {
        val block = blocks(mapOf(hour(8) to 1_000L)).single()

        assertTrue(stepDistanceReconcileActions(listOf(block), listOf(own(block))).isEmpty)
    }

    @Test
    fun `a value within the epsilon is not rewritten`() {
        val block = blocks(mapOf(hour(8) to 1_000L)).single()

        val actions = stepDistanceReconcileActions(listOf(block), listOf(own(block).copy(meters = 700.2)))

        assertTrue(actions.isEmpty)
    }

    @Test
    fun `a stride change rewrites the block under the same id`() {
        val old = blocks(mapOf(hour(8) to 1_000L), stride = 0.7).single()
        val now = blocks(mapOf(hour(8) to 1_000L), stride = 0.8).single()

        val actions = stepDistanceReconcileActions(listOf(now), listOf(own(old)))

        assertEquals(listOf(now), actions.toUpsert)
        assertTrue(actions.toDeleteUids.isEmpty())
    }

    @Test
    fun `a block that grew into the next hour is rewritten with the new end`() {
        val old = blocks(mapOf(hour(8) to 1_000L)).single()
        val grown = blocks(mapOf(hour(8) to 1_000L, hour(9) to 1_000L)).single()

        val actions = stepDistanceReconcileActions(listOf(grown), listOf(own(old)))

        assertEquals(listOf(grown), actions.toUpsert)
        assertTrue(actions.toDeleteUids.isEmpty())
    }

    @Test
    fun `a block that lost its first hour is replaced under a new id`() {
        val old = blocks(mapOf(hour(8) to 1_000L, hour(9) to 1_000L)).single()
        val shorter = blocks(mapOf(hour(9) to 1_000L), foreign = setOf(hour(8))).single()

        val actions = stepDistanceReconcileActions(listOf(shorter), listOf(own(old, "uid-old")))

        assertEquals(listOf(shorter), actions.toUpsert)
        assertEquals(listOf("uid-old"), actions.toDeleteUids)
    }

    @Test
    fun `a record whose steps vanished is deleted`() {
        val old = blocks(mapOf(hour(8) to 1_000L)).single()

        val actions = stepDistanceReconcileActions(emptyList(), listOf(own(old, "uid-1")))

        assertEquals(listOf("uid-1"), actions.toDeleteUids)
        assertTrue(actions.toUpsert.isEmpty())
    }

    @Test
    fun `an old daily record is deleted and the hourly block is written`() {
        val daily = OwnStepDistanceRecord(
            uid = "uid-daily",
            clientRecordId = "openvitals_stepdistance_2026-08-03",
            meters = 700.0,
            end = hour(23),
        )
        val block = blocks(mapOf(hour(8) to 1_000L)).single()

        val actions = stepDistanceReconcileActions(listOf(block), listOf(daily))

        assertEquals(listOf("uid-daily"), actions.toDeleteUids)
        assertEquals(listOf(block), actions.toUpsert)
    }
}
