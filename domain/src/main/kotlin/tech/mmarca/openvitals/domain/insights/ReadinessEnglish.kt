package tech.mmarca.openvitals.domain.insights

import kotlin.math.abs

/**
 * The English the readiness score's own factors carry for the HRV and intensity-minutes rows.
 * The panel's two rows use the string catalog instead ([HrvStatusInsight] and
 * [IntensityMinutesReadinessInsight] hold numbers only); these stay for the factor list.
 */
internal fun HrvStatusInsight.englishLabel(): String = when (status) {
    HrvStatus.BALANCED -> "Within normal"
    HrvStatus.LOW -> "Below normal"
    HrvStatus.HIGH -> "Above normal"
    HrvStatus.NEEDS_MORE_HRV -> "Needs more HRV"
}

internal fun HrvStatusInsight.englishDetail(): String {
    val percent = abs(percentFromBaseline ?: 0)
    return when (status) {
        HrvStatus.BALANCED -> "Your 7-night HRV is within your normal range."
        HrvStatus.LOW ->
            "Your 7-night HRV is $percent% below your normal, which can point to incomplete recovery."
        HrvStatus.HIGH ->
            "Your 7-night HRV is $percent% above your normal. Higher HRV can be positive when other signals agree."
        HrvStatus.NEEDS_MORE_HRV -> if (currentRmssdMs == null) {
            "HRV was not available for the last 7 nights."
        } else {
            "HRV is recorded, but there is not enough history yet for a personal baseline."
        }
    }
}

internal fun IntensityMinutesReadinessInsight.englishDetail(): String {
    val minutes = moderateEquivalentMinutes ?: 0
    val todayText = if ((todayModerateEquivalentMinutes ?: 0) > 0) {
        " Today added $todayModerateEquivalentMinutes."
    } else {
        ""
    }
    val detail = when (status) {
        IntensityMinutesStatus.GOAL_MET ->
            "$minutes/$targetMinutes moderate-equivalent min this week; vigorous minutes count double.$todayText"
        IntensityMinutesStatus.ON_TRACK ->
            "$minutes/$targetMinutes moderate-equivalent min this week, on pace for day $daysElapsed."
        IntensityMinutesStatus.BEHIND ->
            "$minutes/$targetMinutes moderate-equivalent min this week; expected about $expectedByNowMinutes by now."
        IntensityMinutesStatus.LOW ->
            "$minutes/$targetMinutes moderate-equivalent min this week; add easy aerobic work if recovery allows."
        IntensityMinutesStatus.NEEDS_MORE_DATA ->
            return "Intensity minutes need workouts, heart rate, active calories, or activity load history."
    }
    val confidenceText = when (confidence) {
        IntensityMinutesConfidence.HIGH -> "high confidence"
        IntensityMinutesConfidence.MEDIUM -> "medium confidence"
        IntensityMinutesConfidence.LOW -> "low confidence estimate"
        IntensityMinutesConfidence.NO_DATA -> "no data"
    }
    return "$detail $confidenceText."
}
