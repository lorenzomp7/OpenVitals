package tech.mmarca.openvitals.healthconnect

import java.time.Duration
import java.time.Instant
import java.time.ZoneId
import kotlin.math.abs

internal const val StepDistanceClientRecordIdPrefix = "openvitals_stepdistance_"

/** A step-derived DistanceRecord OpenVitals wrote earlier, of any past shape. */
internal data class OwnStepDistanceRecord(
    val uid: String,
    val clientRecordId: String,
    val meters: Double,
    val end: Instant,
)

/**
 * One distance record to keep in Health Connect: a run of consecutive hours with steps and no
 * distance from another app. The id carries the start with its UTC offset, so the two 02:00
 * hours of a clock change get different ids.
 */
internal data class StepDistanceBlock(
    val start: Instant,
    val end: Instant,
    val meters: Double,
    val clientRecordId: String,
)

internal data class StepDistanceReconcileActions(
    val toUpsert: List<StepDistanceBlock>,
    val toDeleteUids: List<String>,
) {
    val isEmpty: Boolean get() = toUpsert.isEmpty() && toDeleteUids.isEmpty()
}

private val OneHour: Duration = Duration.ofHours(1)

/**
 * The records the step-derived distance should be. [stepsByHour] is keyed by the start of each
 * local hour; an hour in [foreignHours] already has distance from another app and gets none of
 * ours. Consecutive hours join one block, and a block is cut at local midnight. A block never
 * ends after [now].
 */
internal fun stepDistanceBlocks(
    stepsByHour: Map<Instant, Long>,
    foreignHours: Set<Instant>,
    zone: ZoneId,
    strideMeters: Double,
    now: Instant,
): List<StepDistanceBlock> {
    val runs = mutableListOf<MutableList<Instant>>()
    for (hour in stepsByHour.filter { (hour, steps) -> steps > 0L && hour !in foreignHours }.keys.sorted()) {
        val run = runs.lastOrNull()
        val joins = run != null &&
            hour == run.last().plus(OneHour) &&
            hour.atZone(zone).toLocalDate() == run.first().atZone(zone).toLocalDate()
        if (joins) run!!.add(hour) else runs.add(mutableListOf(hour))
    }
    return runs.map { run ->
        val start = run.first()
        StepDistanceBlock(
            start = start,
            // A record must not end in the future.
            end = minOf(run.last().plus(OneHour), now).coerceAtLeast(start.plusSeconds(1)),
            meters = run.sumOf { stepsByHour.getValue(it) } * strideMeters,
            clientRecordId = StepDistanceClientRecordIdPrefix + start.atZone(zone).toOffsetDateTime(),
        )
    }
}

/**
 * Decision table of the step-derived distance backfill. A block is written when it is new or its
 * meters or end changed; the same id then replaces the record. Every own record whose id is no
 * longer wanted goes: an hour another app now covers, steps that vanished, and the one record per
 * day an older version wrote, which would otherwise add to the hourly ones.
 */
internal fun stepDistanceReconcileActions(
    desired: List<StepDistanceBlock>,
    own: List<OwnStepDistanceRecord>,
): StepDistanceReconcileActions {
    val desiredIds = desired.mapTo(mutableSetOf()) { it.clientRecordId }
    val ownById = own.associateBy { it.clientRecordId }
    return StepDistanceReconcileActions(
        toUpsert = desired.filter { block ->
            val existing = ownById[block.clientRecordId]
            existing == null ||
                abs(existing.meters - block.meters) >= StepDistanceUpdateEpsilonMeters ||
                existing.end != block.end
        },
        toDeleteUids = own.filter { it.clientRecordId !in desiredIds }.map { it.uid },
    )
}

private const val StepDistanceUpdateEpsilonMeters = 0.5
