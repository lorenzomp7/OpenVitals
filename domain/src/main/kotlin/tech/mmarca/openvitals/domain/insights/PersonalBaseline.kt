package tech.mmarca.openvitals.domain.insights

import java.time.LocalDate
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.pow
import kotlin.math.sqrt

/** Fewest days a window needs before above/below can be said. */
const val MinimumDirectionalSamples = 7

/** Days a window needs before "unusual" can be said; also the denominator of "building (n/14)". */
const val MinimumUnusualSamples = 14
private const val AnomalyZScoreThreshold = 2.0
private const val BaselineTolerance = 0.0001
val PersonalBaselineWindows = listOf(30, 60, 90)

data class BaselineValue(
    val date: LocalDate,
    val value: Double,
)

/**
 * A window's average and spread. [average] and [usualLow]/[usualHigh] are always in the
 * metric's own unit; [standardDeviation] is in the scale the window was computed in
 * (natural log when [logScale], so the range is exp(mean +- deviation)).
 */
data class BaselineSummary(
    val windowDays: Int,
    val average: Double,
    val standardDeviation: Double,
    val sampleCount: Int,
    val usualLow: Double = average - standardDeviation,
    val usualHigh: Double = average + standardDeviation,
    val logScale: Boolean = false,
)

enum class BaselineStatus {
    USUAL,
    ABOVE,
    BELOW,
    UNUSUAL_HIGH,
    UNUSUAL_LOW,

    /** Fewer than [MinimumDirectionalSamples] days: no direction is said yet. */
    BUILDING,
}

data class PersonalBaselineInsight(
    val currentValue: Double,
    val primarySummary: BaselineSummary,
    val summaries: List<BaselineSummary>,
    val status: BaselineStatus,
) {
    val deviation: Double get() = currentValue - primarySummary.average
    val absoluteDeviation: Double get() = abs(deviation)
    val percentDeviation: Double?
        get() = primarySummary.average.takeIf { abs(it) > BaselineTolerance }
            ?.let { deviation / it * 100.0 }
}

/**
 * A metric's mean and sample standard deviation over the 30, 60 or 90 days before
 * [referenceDate] (the reference day itself is left out, so a day never moves its own
 * average), and where [currentValue] sits. The main window is the shortest one with at
 * least [MinimumDirectionalSamples] days. From 7 days: above or below, past 1 SD. From
 * [MinimumUnusualSamples] days: unusual, at 2 SD or more. Under 7 days: building.
 * Cut-offs: app heuristic, not a clinical reference.
 */
fun personalBaselineInsight(
    currentValue: Double,
    values: List<BaselineValue>,
    referenceDate: LocalDate,
    windows: List<Int> = PersonalBaselineWindows,
    /**
     * Whether zero and negative days count. Off for a quantity where zero means
     * "nothing logged" (steps, hours); on for a signed one (a variation around 0),
     * where dropping the negative days would bias every average upward.
     */
    includeNonPositive: Boolean = false,
    /**
     * Compares in natural log, for a quantity that skews right (HRV): the average is
     * the geometric mean and the usual range is exp(mean +- SD). Only positive days count.
     */
    logScale: Boolean = false,
): PersonalBaselineInsight? {
    val all = windows
        .sorted()
        .mapNotNull { windowDays ->
            baselineSummary(
                windowDays = windowDays,
                values = values,
                referenceDate = referenceDate,
                includeNonPositive = includeNonPositive,
                logScale = logScale,
            )
        }
    val directional = all.filter { it.sampleCount >= MinimumDirectionalSamples }
    val primarySummary = directional.firstOrNull() ?: all.lastOrNull() ?: return null
    return PersonalBaselineInsight(
        currentValue = currentValue,
        primarySummary = primarySummary,
        summaries = directional.ifEmpty { listOf(primarySummary) },
        status = baselineStatus(currentValue, primarySummary),
    )
}

private fun baselineSummary(
    windowDays: Int,
    values: List<BaselineValue>,
    referenceDate: LocalDate,
    includeNonPositive: Boolean,
    logScale: Boolean,
): BaselineSummary? {
    val start = referenceDate.minusDays(windowDays.toLong())
    val end = referenceDate.minusDays(1)
    val windowValues = values
        .asSequence()
        .filter { it.date in start..end }
        .map { it.value }
        .filter { if (logScale) it > 0.0 else includeNonPositive || it > 0.0 }
        .map { if (logScale) ln(it) else it }
        .toList()

    if (windowValues.isEmpty()) return null

    val mean = windowValues.average()
    val standardDeviation = standardDeviation(windowValues, mean)
    return if (logScale) {
        BaselineSummary(
            windowDays = windowDays,
            average = exp(mean),
            standardDeviation = standardDeviation,
            sampleCount = windowValues.size,
            usualLow = exp(mean - standardDeviation),
            usualHigh = exp(mean + standardDeviation),
            logScale = true,
        )
    } else {
        BaselineSummary(
            windowDays = windowDays,
            average = mean,
            standardDeviation = standardDeviation,
            sampleCount = windowValues.size,
        )
    }
}

private fun baselineStatus(
    currentValue: Double,
    summary: BaselineSummary,
): BaselineStatus {
    if (summary.sampleCount < MinimumDirectionalSamples) return BaselineStatus.BUILDING
    if (summary.logScale && currentValue <= 0.0) return BaselineStatus.BELOW
    val current = if (summary.logScale) ln(currentValue) else currentValue
    val mean = if (summary.logScale) ln(summary.average) else summary.average
    val standardDeviation = summary.standardDeviation
    val canBeUnusual = summary.sampleCount >= MinimumUnusualSamples
    if (standardDeviation <= BaselineTolerance) {
        return when {
            current > mean + BaselineTolerance -> BaselineStatus.ABOVE
            current < mean - BaselineTolerance -> BaselineStatus.BELOW
            else -> BaselineStatus.USUAL
        }
    }

    val zScore = (current - mean) / standardDeviation
    return when {
        canBeUnusual && zScore >= AnomalyZScoreThreshold -> BaselineStatus.UNUSUAL_HIGH
        canBeUnusual && zScore <= -AnomalyZScoreThreshold -> BaselineStatus.UNUSUAL_LOW
        zScore > 1.0 -> BaselineStatus.ABOVE
        zScore < -1.0 -> BaselineStatus.BELOW
        else -> BaselineStatus.USUAL
    }
}

/** Sample standard deviation (n - 1); 0 for a single value. */
private fun standardDeviation(values: List<Double>, average: Double): Double {
    if (values.size < 2) return 0.0
    val variance = values.sumOf { (it - average).pow(2) } / (values.size - 1)
    return sqrt(variance)
}
