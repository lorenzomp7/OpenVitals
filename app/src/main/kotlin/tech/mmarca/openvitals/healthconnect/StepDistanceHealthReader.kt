package tech.mmarca.openvitals.healthconnect

import androidx.health.connect.client.records.DistanceRecord
import androidx.health.connect.client.records.metadata.Device
import androidx.health.connect.client.records.metadata.Metadata
import androidx.health.connect.client.time.TimeRangeFilter
import androidx.health.connect.client.units.meters
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * The Health Connect boundary of the step-derived distance backfill: reads
 * the window's DistanceRecords, partitions ours from foreign, and applies
 * [stepDistanceReconcileActions].
 */
internal class StepDistanceHealthReader(
    private val support: HealthConnectReaderSupport,
    private val appPackageName: String,
) {
    suspend fun reconcileStepDerivedDistance(
        window: ClosedRange<LocalDate>,
        strideMeters: Double,
    ) = withContext(Dispatchers.IO) {
        val zone = ZoneId.systemDefault()
        // Milliseconds, as Health Connect stores them, so an unchanged block compares equal.
        val now = Instant.now().truncatedTo(ChronoUnit.MILLIS)
        // A failed read is null: stop, rather than reconcile against "no steps" and delete every record.
        val stepsByHour = readStepsByHour(window, zone) ?: return@withContext
        val (own, foreignHours) = readWindow(window, zone)

        val actions = stepDistanceReconcileActions(
            desired = stepDistanceBlocks(stepsByHour, foreignHours, zone, strideMeters, now),
            own = own,
        )
        if (actions.isEmpty) return@withContext

        if (actions.toDeleteUids.isNotEmpty()) {
            support.client().deleteRecords(
                recordType = DistanceRecord::class,
                recordIdsList = actions.toDeleteUids,
                clientRecordIdsList = emptyList(),
            )
        }
        if (actions.toUpsert.isNotEmpty()) {
            support.client().insertRecords(
                actions.toUpsert.map { block -> block.toRecord(zone, now) },
            )
        }
    }

    suspend fun purgeStepDerivedDistance(window: ClosedRange<LocalDate>) = withContext(Dispatchers.IO) {
        val zone = ZoneId.systemDefault()
        val (own, _) = readWindow(window, zone)
        if (own.isEmpty()) return@withContext
        support.client().deleteRecords(
            recordType = DistanceRecord::class,
            recordIdsList = own.map { it.uid },
            clientRecordIdsList = emptyList(),
        )
    }

    /** Steps of each local hour of the window, keyed by the hour's start; null when the read failed. */
    private suspend fun readStepsByHour(window: ClosedRange<LocalDate>, zone: ZoneId): Map<Instant, Long>? {
        val slices = support.readActiveEnergySlices(
            start = window.start.atStartOfDay(zone).toInstant(),
            end = window.endInclusive.plusDays(1).atStartOfDay(zone).toInstant(),
            bucket = Duration.ofHours(1),
            includeSteps = true,
            includeActive = false,
        ) ?: return null
        val byHour = mutableMapOf<Instant, Long>()
        for ((sliceStart, energy) in slices) {
            if (energy.steps > 0L) byHour.merge(sliceStart.localHour(zone), energy.steps, Long::plus)
        }
        return byHour
    }

    private suspend fun readWindow(
        window: ClosedRange<LocalDate>,
        zone: ZoneId,
    ): Pair<List<OwnStepDistanceRecord>, Set<Instant>> {
        val startInstant = window.start.atStartOfDay(zone).toInstant()
        val endInstant = window.endInclusive.plusDays(1).atStartOfDay(zone).toInstant()
        val records = support.client().readRecordsPaged(
            recordType = DistanceRecord::class,
            timeRangeFilter = TimeRangeFilter.between(startInstant, endInstant),
            ascendingOrder = true,
            pageSize = 500,
        )

        val own = mutableListOf<OwnStepDistanceRecord>()
        val foreignHours = mutableSetOf<Instant>()
        for (record in records) {
            val clientRecordId = record.metadata.clientRecordId
            val isOwn = clientRecordId?.startsWith(StepDistanceClientRecordIdPrefix) == true &&
                isOpenVitalsRecord(record.metadata.dataOrigin.packageName, appPackageName)
            if (isOwn) {
                own.add(
                    OwnStepDistanceRecord(
                        uid = record.metadata.id,
                        clientRecordId = clientRecordId!!,
                        meters = record.distance.inMeters,
                        end = record.endTime,
                    ),
                )
            } else if (record.distance.inMeters > 0.0) {
                var hour = record.startTime.localHour(zone)
                val last = maxOf(record.endTime.minusMillis(1), record.startTime).localHour(zone)
                while (!hour.isAfter(last)) {
                    foreignHours.add(hour)
                    hour = hour.plus(Duration.ofHours(1))
                }
            }
        }
        return own to foreignHours
    }

    private fun Instant.localHour(zone: ZoneId): Instant =
        atZone(zone).truncatedTo(ChronoUnit.HOURS).toInstant()

    private fun StepDistanceBlock.toRecord(zone: ZoneId, now: Instant): DistanceRecord =
        DistanceRecord(
            startTime = start,
            startZoneOffset = zone.rules.getOffset(start),
            endTime = end,
            endZoneOffset = zone.rules.getOffset(end),
            distance = meters.meters,
            // clientRecordVersion must strictly increase: equal-version behaviour is unspecified.
            metadata = Metadata.manualEntry(
                device = Device(type = Device.TYPE_PHONE),
                clientRecordId = clientRecordId,
                clientRecordVersion = now.toEpochMilli(),
            ),
        )
}
