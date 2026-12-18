package tech.mmarca.openvitals.features.readiness

import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import kotlin.math.abs
import tech.mmarca.openvitals.R
import tech.mmarca.openvitals.domain.insights.HrvStatus
import tech.mmarca.openvitals.domain.insights.HrvStatusInsight
import tech.mmarca.openvitals.domain.insights.IntensityMinutesConfidence
import tech.mmarca.openvitals.domain.insights.IntensityMinutesReadinessInsight
import tech.mmarca.openvitals.domain.insights.IntensityMinutesStatus

/**
 * Renders the HRV status and intensity-minutes rows of the readiness panel through the string
 * catalog. The insights hold a status and numbers; the status picks the sentence and the numbers
 * go into it.
 */

/** The status as a short phrase. */
@StringRes
fun hrvStatusLabelRes(status: HrvStatus): Int = when (status) {
    HrvStatus.BALANCED -> R.string.readiness_hrv_label_within
    HrvStatus.LOW -> R.string.readiness_hrv_label_below
    HrvStatus.HIGH -> R.string.readiness_hrv_label_above
    HrvStatus.NEEDS_MORE_HRV -> R.string.readiness_hrv_label_needs_more
}

/**
 * The sentence for the status. LOW and HIGH take the percent from the normal as `%1$d`; needing more
 * data reads differently with no night in the last 7 days than with too short a history.
 */
@StringRes
fun hrvStatusDetailRes(insight: HrvStatusInsight): Int = when (insight.status) {
    HrvStatus.BALANCED -> R.string.readiness_hrv_detail_within
    HrvStatus.LOW -> R.string.readiness_hrv_detail_below
    HrvStatus.HIGH -> R.string.readiness_hrv_detail_above
    HrvStatus.NEEDS_MORE_HRV ->
        if (insight.currentRmssdMs == null) {
            R.string.readiness_hrv_detail_unavailable
        } else {
            R.string.readiness_hrv_detail_building
        }
}

@StringRes
fun intensityStatusLabelRes(status: IntensityMinutesStatus): Int = when (status) {
    IntensityMinutesStatus.GOAL_MET -> R.string.readiness_intensity_label_goal_met
    IntensityMinutesStatus.ON_TRACK -> R.string.readiness_intensity_label_on_track
    IntensityMinutesStatus.BEHIND -> R.string.readiness_intensity_label_behind
    IntensityMinutesStatus.LOW -> R.string.readiness_intensity_label_low
    IntensityMinutesStatus.NEEDS_MORE_DATA -> R.string.readiness_intensity_label_needs_more
}

/**
 * The sentence for the status. GOAL_MET and LOW take the minutes and the target as `%1$d` and `%2$d`;
 * ON_TRACK adds the day of the week as `%3$d`, BEHIND the minutes expected by now as `%3$d`.
 */
@StringRes
fun intensityDetailRes(status: IntensityMinutesStatus): Int = when (status) {
    IntensityMinutesStatus.GOAL_MET -> R.string.readiness_intensity_detail_goal_met
    IntensityMinutesStatus.ON_TRACK -> R.string.readiness_intensity_detail_on_track
    IntensityMinutesStatus.BEHIND -> R.string.readiness_intensity_detail_behind
    IntensityMinutesStatus.LOW -> R.string.readiness_intensity_detail_low
    IntensityMinutesStatus.NEEDS_MORE_DATA -> R.string.readiness_intensity_detail_needs_more
}

@StringRes
fun intensityConfidenceRes(confidence: IntensityMinutesConfidence): Int = when (confidence) {
    IntensityMinutesConfidence.HIGH -> R.string.readiness_intensity_confidence_high
    IntensityMinutesConfidence.MEDIUM -> R.string.readiness_intensity_confidence_medium
    IntensityMinutesConfidence.LOW -> R.string.readiness_intensity_confidence_low
    IntensityMinutesConfidence.NO_DATA -> R.string.readiness_intensity_confidence_none
}

/** Resolves a string resource with its format arguments. */
internal typealias ReadinessStringSource = (id: Int, args: List<Any>) -> String

/** "Below normal · Your 7-night HRV is 12% below your normal, ..." */
@Composable
fun hrvStatusLine(insight: HrvStatusInsight): String = hrvStatusText(insight, readinessStringSource())

/** "On track · 70/150 moderate-equivalent min this week, on pace for day 3. high confidence." */
@Composable
fun intensityMinutesLine(insight: IntensityMinutesReadinessInsight): String =
    intensityMinutesText(insight, readinessStringSource())

@Composable
private fun readinessStringSource(): ReadinessStringSource {
    // Reading the configuration makes the line follow a language change, as stringResource does.
    LocalConfiguration.current
    val resources = LocalContext.current.resources
    return { id, args -> resources.getString(id, *args.toTypedArray()) }
}

/** The HRV line, the numbers in the places the sentences give them. [string] resolves a resource. */
internal fun hrvStatusText(insight: HrvStatusInsight, string: ReadinessStringSource): String {
    val label = string(hrvStatusLabelRes(insight.status), emptyList())
    val res = hrvStatusDetailRes(insight)
    val detail = when (insight.status) {
        HrvStatus.LOW,
        HrvStatus.HIGH,
        -> string(res, listOf(abs(insight.percentFromBaseline ?: 0)))
        HrvStatus.BALANCED,
        HrvStatus.NEEDS_MORE_HRV,
        -> string(res, emptyList())
    }
    return "$label · $detail"
}

/** The intensity-minutes line: minutes and target, then the day or the expected minutes, then the confidence. */
internal fun intensityMinutesText(insight: IntensityMinutesReadinessInsight, string: ReadinessStringSource): String {
    val label = string(intensityStatusLabelRes(insight.status), emptyList())
    val res = intensityDetailRes(insight.status)
    val minutes = insight.moderateEquivalentMinutes ?: 0
    val target = insight.targetMinutes
    val detail = when (insight.status) {
        IntensityMinutesStatus.NEEDS_MORE_DATA -> return "$label · ${string(res, emptyList())}"
        IntensityMinutesStatus.GOAL_MET -> {
            val today = insight.todayModerateEquivalentMinutes ?: 0
            val sentence = string(res, listOf(minutes, target))
            // Only a day that added minutes says so, and only once the goal is met.
            if (today > 0) "$sentence ${string(R.string.readiness_intensity_today_added, listOf(today))}" else sentence
        }
        IntensityMinutesStatus.ON_TRACK -> string(res, listOf(minutes, target, insight.daysElapsed))
        IntensityMinutesStatus.BEHIND -> string(res, listOf(minutes, target, insight.expectedByNowMinutes))
        IntensityMinutesStatus.LOW -> string(res, listOf(minutes, target))
    }
    val confidence = string(intensityConfidenceRes(insight.confidence), emptyList())
    return "$label · ${string(R.string.readiness_intensity_with_confidence, listOf(detail, confidence))}"
}
