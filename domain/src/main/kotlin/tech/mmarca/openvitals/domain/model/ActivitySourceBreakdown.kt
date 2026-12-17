package tech.mmarca.openvitals.domain.model

/** A daily total Health Connect can split by the app that wrote it. */
enum class ActivitySourceMetric {
    STEPS,
    DISTANCE,
    ACTIVE_CALORIES,
}

/** What one app wrote in the period, in the metric's unit (steps, meters, kilocalories). */
data class SourceTotal(
    val packageName: String,
    val value: Double,
)

/**
 * A period's total as Health Connect gives it, with what each app wrote.
 *
 * [dedupedTotal] is Health Connect's own total, raw: it keeps one app's data where two recorded
 * the same minutes. For steps and distance that is the figure the screen shows; the active
 * calories on screen may add what OpenVitals estimates from steps, so they can differ.
 * [perSource] is each app read on its own, so the sum can be larger.
 */
data class ActivitySourceBreakdown(
    val dedupedTotal: Double,
    val perSource: List<SourceTotal>,
) {
    /** How much more the apps wrote together than the total counts: the overlap dropped as duplicates. */
    val duplicateExcess: Double
        get() = (perSource.sumOf { it.value } - dedupedTotal).coerceAtLeast(0.0)
}
