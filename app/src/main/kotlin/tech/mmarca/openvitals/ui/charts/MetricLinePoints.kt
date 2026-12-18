package tech.mmarca.openvitals.ui.components

import java.time.Instant
import java.time.ZoneId
import tech.mmarca.openvitals.core.stats.timeBucketedAverageOrNull

fun <T> List<T>.mapLinePoints(
    time: (T) -> Instant,
    value: (T) -> Double,
): List<MetricLinePoint> =
    map { entry ->
        val entryTime = time(entry)
        MetricLinePoint(
            date = entryTime.atZone(ZoneId.systemDefault()).toLocalDate(),
            time = entryTime,
            value = value(entry),
        )
    }.sortedBy { it.time }

/**
 * One point per date, minute-bucketed so continuous overnight monitoring does
 * not outvote the day's spot checks. A point without a time sits at midnight.
 */
fun dailyAverageLinePoints(points: List<MetricLinePoint>): List<MetricLinePoint> {
    val zone = ZoneId.systemDefault()
    return points
        .groupBy { it.date }
        .mapNotNull { (date, dayPoints) ->
            val dayStart = date.atStartOfDay(zone).toInstant()
            val value = dayPoints.timeBucketedAverageOrNull(
                time = { it.time ?: dayStart },
                value = { it.value },
            ) ?: return@mapNotNull null
            MetricLinePoint(date = date, value = value)
        }
        .sortedBy { it.date }
}
