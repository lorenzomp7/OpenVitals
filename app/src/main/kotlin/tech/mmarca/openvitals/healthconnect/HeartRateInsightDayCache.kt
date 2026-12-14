package tech.mmarca.openvitals.healthconnect

import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import tech.mmarca.openvitals.domain.model.HeartRateSample

/**
 * The five-minute heart-rate buckets of days that are over, kept for the life of the process.
 *
 * A month or a year on the dashboard reads every day of it for the cardio load at each load:
 * a year is about three hundred Health Connect calls and a hundred thousand buckets. The
 * diagnostics report of 14 December 2026 counted 887 such calls in one session, four in five
 * of all the app made; the queue behind them slowed every screen. A settled day is read once;
 * today and the two days before it are read every time, since watches sync late. An entry
 * older than [MaxAgeMillis] is read again, so a late import shows up within hours.
 */
internal class HeartRateInsightDayCache(
    private val maxDays: Int = MaxCachedDays,
    private val maxAgeMillis: Long = MaxAgeMillis,
) {
    private class Entry(val samples: List<HeartRateSample>, val storedAtMillis: Long)

    private val days = HashMap<LocalDate, Entry>()

    fun get(day: LocalDate, nowMillis: Long): List<HeartRateSample>? = synchronized(days) {
        val entry = days[day] ?: return null
        if (nowMillis - entry.storedAtMillis > maxAgeMillis) {
            days.remove(day)
            null
        } else {
            entry.samples
        }
    }

    fun put(day: LocalDate, samples: List<HeartRateSample>, nowMillis: Long) = synchronized(days) {
        days[day] = Entry(samples, nowMillis)
        while (days.size > maxDays) days.remove(days.keys.min())
    }

    companion object {
        /** A year and a month: the dashboard's year view and the weeks before it. */
        const val MaxCachedDays = 400
        const val MaxAgeMillis = 6 * 60 * 60_000L

        /** A day is settled once it ended this long ago. */
        val SettleTime: Duration = Duration.ofDays(2)
    }
}

/** One local day of a read. */
internal data class InsightDaySpan(val day: LocalDate, val start: Instant, val end: Instant)

/**
 * The local days that lie whole inside [start]..[end], ended at least [HeartRateInsightDayCache.SettleTime]
 * before [now], and begin on the bucket grid of [start], so a cached day holds the very buckets a
 * single read of the range would.
 */
internal fun settledWholeDays(
    start: Instant,
    end: Instant,
    bucket: Duration,
    zone: ZoneId,
    now: Instant,
): List<InsightDaySpan> {
    val settledBefore = now.minus(HeartRateInsightDayCache.SettleTime)
    val spans = mutableListOf<InsightDaySpan>()
    var day = start.atZone(zone).toLocalDate()
    while (true) {
        val dayStart = day.atStartOfDay(zone).toInstant()
        val dayEnd = day.plusDays(1).atStartOfDay(zone).toInstant()
        // Past the range, or too recent: the days after are later still.
        if (!dayStart.isBefore(end) || dayEnd.isAfter(settledBefore)) break
        val onGrid = Duration.between(start, dayStart).toMillis() % bucket.toMillis() == 0L
        if (!dayStart.isBefore(start) && !dayEnd.isAfter(end) && onGrid) {
            spans += InsightDaySpan(day, dayStart, dayEnd)
        }
        day = day.plusDays(1)
    }
    return spans
}

/** The parts of [start]..[end] that no [covered] day holds, as few ranges as possible. */
internal fun uncoveredRanges(
    start: Instant,
    end: Instant,
    covered: List<InsightDaySpan>,
): List<Pair<Instant, Instant>> {
    val ranges = mutableListOf<Pair<Instant, Instant>>()
    var cursor = start
    covered.sortedBy { it.start }.forEach { span ->
        if (span.start.isAfter(cursor)) ranges += cursor to span.start
        if (span.end.isAfter(cursor)) cursor = span.end
    }
    if (end.isAfter(cursor)) ranges += cursor to end
    return ranges
}

/**
 * [end], or, when it lies in the future, the first bucket edge after [now]: the buckets past
 * it are empty, and a year view in January asked for eleven months of them.
 */
internal fun insightReadEnd(start: Instant, end: Instant, bucket: Duration, now: Instant): Instant {
    if (!end.isAfter(now)) return end
    if (!now.isAfter(start)) return start
    val buckets = (Duration.between(start, now).toMillis() + bucket.toMillis() - 1) / bucket.toMillis()
    return minOf(end, start.plus(bucket.multipliedBy(buckets)))
}
