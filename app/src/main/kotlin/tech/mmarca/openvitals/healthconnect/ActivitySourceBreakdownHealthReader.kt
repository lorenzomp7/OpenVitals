package tech.mmarca.openvitals.healthconnect

import androidx.health.connect.client.aggregate.AggregateMetric
import androidx.health.connect.client.aggregate.AggregationResult
import androidx.health.connect.client.records.ActiveCaloriesBurnedRecord
import androidx.health.connect.client.records.DistanceRecord
import androidx.health.connect.client.records.StepsRecord
import androidx.health.connect.client.records.metadata.DataOrigin
import androidx.health.connect.client.request.AggregateRequest
import androidx.health.connect.client.time.TimeRangeFilter
import java.time.Instant
import tech.mmarca.openvitals.domain.model.ActivitySourceBreakdown
import tech.mmarca.openvitals.domain.model.ActivitySourceMetric
import tech.mmarca.openvitals.domain.model.SourceTotal

/**
 * What each app wrote of a daily total, for the detail screen's data-confidence card.
 *
 * One aggregate without an origin filter gives the total Health Connect shows and the apps that
 * contributed; one more per app, filtered to it, gives that app's own figure. That is 1 plus the
 * number of apps calls, so it is read for the detail screen of one metric and never for the
 * dashboard. Only totals and package names are kept.
 */
internal class ActivitySourceBreakdownHealthReader(
    private val support: HealthConnectReaderSupport,
) {
    /** Null when a call failed or no app wrote the metric in the range. */
    suspend fun read(metric: ActivitySourceMetric, start: Instant, end: Instant): ActivitySourceBreakdown? {
        if (!start.isBefore(end)) return null
        val total = aggregate(metric, start, end, origins = emptySet()) ?: return null
        val packages = total.dataOrigins.map { it.packageName }.distinct().sorted()
        if (packages.isEmpty()) return null
        val perSource = packages.map { packageName ->
            val own = aggregate(metric, start, end, origins = setOf(packageName)) ?: return null
            SourceTotal(packageName, own.valueOf(metric))
        }
        return ActivitySourceBreakdown(
            dedupedTotal = total.valueOf(metric),
            perSource = perSource.sortedByDescending { it.value },
        )
    }

    private suspend fun aggregate(
        metric: ActivitySourceMetric,
        start: Instant,
        end: Instant,
        origins: Set<String>,
    ): AggregationResult? =
        support.withNullableLogging("readActivitySourceBreakdown") {
            support.client().aggregate(
                AggregateRequest(
                    metrics = setOf(metric.aggregateMetric()),
                    timeRangeFilter = TimeRangeFilter.between(start, end),
                    dataOriginFilter = origins.mapTo(mutableSetOf()) {
                        DataOrigin(it)
                    },
                ),
            )
        }

    private fun ActivitySourceMetric.aggregateMetric(): AggregateMetric<*> = when (this) {
        ActivitySourceMetric.STEPS -> StepsRecord.COUNT_TOTAL
        ActivitySourceMetric.DISTANCE -> DistanceRecord.DISTANCE_TOTAL
        ActivitySourceMetric.ACTIVE_CALORIES -> ActiveCaloriesBurnedRecord.ACTIVE_CALORIES_TOTAL
    }

    private fun AggregationResult.valueOf(metric: ActivitySourceMetric): Double = when (metric) {
        ActivitySourceMetric.STEPS -> (this[StepsRecord.COUNT_TOTAL] ?: 0L).toDouble()
        ActivitySourceMetric.DISTANCE -> this[DistanceRecord.DISTANCE_TOTAL]?.inMeters ?: 0.0
        ActivitySourceMetric.ACTIVE_CALORIES ->
            this[ActiveCaloriesBurnedRecord.ACTIVE_CALORIES_TOTAL]?.inKilocalories ?: 0.0
    }
}
