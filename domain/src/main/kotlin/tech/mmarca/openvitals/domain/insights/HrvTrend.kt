package tech.mmarca.openvitals.domain.insights

import java.time.LocalDate
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sqrt
import tech.mmarca.openvitals.core.period.DatePeriod
import tech.mmarca.openvitals.domain.model.DailyHrv

/** Days the recent mean covers, the reference day included. */
private const val RecentDays = 7L

/** The normal range reads the 60 nights that end the day before the recent week starts. */
private const val NormalFirstOffsetDays = 66L
private const val NormalLastOffsetDays = 7L

/** Nights the normal range needs before it says anything; under that the status is COLLECTING. */
const val MinimumHrvBaselineNights = 14

enum class HrvTrendStatus {
    WITHIN_NORMAL,
    BELOW_NORMAL,
    ABOVE_NORMAL,
    COLLECTING,
}

/**
 * Where the last 7 nights sit against the person's own normal.
 * [sevenDayMeanMs]: the geometric mean of the nights in [reference-6, reference].
 * [normalLowMs]/[normalHighMs]: exp(mean +- sample SD) of the natural logs of the nights in
 * [reference-66, reference-7]; null while [baselineNights] is under 14.
 * [percentFromNormal]: the recent mean against the normal's centre, in percent.
 */
data class HrvTrend(
    val status: HrvTrendStatus,
    val sevenDayMeanMs: Double?,
    val normalLowMs: Double?,
    val normalHighMs: Double?,
    val baselineNights: Int,
    val percentFromNormal: Int?,
)

/** One day of the trend as a chart draws it: the recent mean and the normal band as of that day. */
data class HrvTrendPoint(
    val date: LocalDate,
    val sevenDayMeanMs: Double?,
    val normalLowMs: Double?,
    val normalHighMs: Double?,
)

/**
 * HRV against its own 60-night normal, compared in ln because HRV skews right. A
 * single day cannot move the status: the recent mean spans 7 nights, and the normal
 * leaves those 7 out so a fall in progress does not lower the line it is measured by.
 * Daytime values never count. The 1 SD band and the 14-night minimum: app heuristic,
 * not a clinical reference.
 */
fun hrvTrend(nightly: List<DailyHrv>, referenceDate: LocalDate): HrvTrend =
    trendFor(nightsInLn(nightly), referenceDate)

/** [hrvTrend] as of each day of [period], for a chart. */
fun hrvTrendSeries(nightly: List<DailyHrv>, period: DatePeriod): List<HrvTrendPoint> {
    if (period.end.isBefore(period.start)) return emptyList()
    val nights = nightsInLn(nightly)
    return generateSequence(period.start) { it.plusDays(1).takeUnless { next -> next.isAfter(period.end) } }
        .map { date ->
            val trend = trendFor(nights, date)
            HrvTrendPoint(
                date = date,
                sevenDayMeanMs = trend.sevenDayMeanMs,
                normalLowMs = trend.normalLowMs,
                normalHighMs = trend.normalHighMs,
            )
        }
        .toList()
}

/** The night values, in ln, by day. A daytime value is not a night. */
private fun nightsInLn(nightly: List<DailyHrv>): Map<LocalDate, Double> =
    nightly
        .filter { !it.isDaytime && it.rmssdMs > 0.0 }
        .associate { it.date to ln(it.rmssdMs) }

private fun trendFor(nights: Map<LocalDate, Double>, referenceDate: LocalDate): HrvTrend {
    val recent = nights.valuesBetween(referenceDate.minusDays(RecentDays - 1), referenceDate)
    val normal = nights.valuesBetween(
        referenceDate.minusDays(NormalFirstOffsetDays),
        referenceDate.minusDays(NormalLastOffsetDays),
    )
    val sevenDayMean = recent.takeIf { it.isNotEmpty() }?.let { exp(it.average()) }
    if (normal.size < MinimumHrvBaselineNights) {
        return HrvTrend(
            status = HrvTrendStatus.COLLECTING,
            sevenDayMeanMs = sevenDayMean,
            normalLowMs = null,
            normalHighMs = null,
            baselineNights = normal.size,
            percentFromNormal = null,
        )
    }
    val mean = normal.average()
    val sd = sqrt(normal.sumOf { (it - mean).pow(2) } / (normal.size - 1))
    val low = exp(mean - sd)
    val high = exp(mean + sd)
    val status = when {
        sevenDayMean == null -> HrvTrendStatus.COLLECTING
        sevenDayMean < low -> HrvTrendStatus.BELOW_NORMAL
        sevenDayMean > high -> HrvTrendStatus.ABOVE_NORMAL
        else -> HrvTrendStatus.WITHIN_NORMAL
    }
    return HrvTrend(
        status = status,
        sevenDayMeanMs = sevenDayMean,
        normalLowMs = low,
        normalHighMs = high,
        baselineNights = normal.size,
        percentFromNormal = sevenDayMean?.let { ((it / exp(mean) - 1.0) * 100.0).roundToInt() },
    )
}

private fun Map<LocalDate, Double>.valuesBetween(from: LocalDate, to: LocalDate): List<Double> =
    asSequence().filter { (date, _) -> !date.isBefore(from) && !date.isAfter(to) }.map { it.value }.toList()
