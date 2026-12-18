package tech.mmarca.openvitals.ui.components

import androidx.annotation.StringRes
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.TrendingDown
import androidx.compose.material.icons.automirrored.outlined.TrendingFlat
import androidx.compose.material.icons.automirrored.outlined.TrendingUp
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.Star
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import tech.mmarca.openvitals.R
import tech.mmarca.openvitals.domain.insights.BaselineStatus
import tech.mmarca.openvitals.domain.insights.MinimumUnusualSamples
import tech.mmarca.openvitals.domain.insights.PersonalBaselineInsight
import tech.mmarca.openvitals.core.presentation.DisplayValue
import tech.mmarca.openvitals.core.presentation.UnitFormatter
import kotlin.math.abs
import kotlin.math.roundToInt

@Composable
fun personalBaselineInsightStats(
    insight: PersonalBaselineInsight?,
    unitFormatter: UnitFormatter,
    valueFormatter: @Composable (Double) -> DisplayValue,
    accentColor: Color,
    style: ComparisonDisplayStyle = ComparisonDisplayStyle.PERCENT,
    /** The deviation tile's title. A metric whose source has its own "baseline" names it differently. */
    @StringRes deviationTitleRes: Int = R.string.stat_baseline_deviation,
): List<InsightStat> {
    if (insight == null) return emptyList()

    // Too few days to say a direction: one tile, no averages, no sign.
    if (insight.status == BaselineStatus.BUILDING) {
        return listOf(
            InsightStat(
                title = stringResource(R.string.stat_usual_range),
                value = baselineStatusLabel(insight.status, insight.primarySummary.sampleCount),
                unit = "",
                icon = Icons.Outlined.CalendarMonth,
                accentColor = accentColor,
            ),
        )
    }

    val baselineStats = insight.summaries.map { summary ->
        val average = valueFormatter(summary.average)
        InsightStat(
            title = stringResource(
                when (summary.windowDays) {
                    30 -> R.string.stat_30_day_baseline
                    60 -> R.string.stat_60_day_baseline
                    90 -> R.string.stat_90_day_baseline
                    else -> R.string.stat_baseline
                }
            ),
            value = average.value,
            unit = average.unit,
            icon = Icons.Outlined.CalendarMonth,
            accentColor = accentColor,
        )
    }

    // Signed style: the formatter writes the sign, so the value is not signed again here.
    val deviation = if (style == ComparisonDisplayStyle.SIGNED_VALUE) {
        valueFormatter(insight.deviation)
    } else {
        insight.percentDeviation
            ?.let { percent ->
                DisplayValue(
                    value = signedValue(
                        value = unitFormatter.count(abs(percent).roundToInt()),
                        status = insight.status,
                    ),
                    unit = stringResource(R.string.unit_percent_symbol),
                )
            }
            ?: valueFormatter(insight.absoluteDeviation).let { absolute ->
                DisplayValue(
                    value = signedValue(absolute.value, insight.status),
                    unit = absolute.unit,
                )
            }
    }

    return baselineStats + listOf(
        InsightStat(
            title = stringResource(R.string.stat_usual_range),
            value = baselineStatusLabel(insight.status, insight.primarySummary.sampleCount),
            unit = "",
            caption = insight.primarySummary.sampleCount.let { days ->
                pluralStringResource(R.plurals.stat_baseline_days, days, days)
            },
            icon = when (insight.status) {
                BaselineStatus.USUAL -> Icons.AutoMirrored.Outlined.TrendingFlat
                BaselineStatus.ABOVE,
                BaselineStatus.UNUSUAL_HIGH -> Icons.AutoMirrored.Outlined.TrendingUp
                BaselineStatus.BELOW,
                BaselineStatus.UNUSUAL_LOW -> Icons.AutoMirrored.Outlined.TrendingDown
                BaselineStatus.BUILDING -> Icons.Outlined.CalendarMonth
            },
            accentColor = accentColor,
        ),
        InsightStat(
            title = stringResource(deviationTitleRes),
            value = deviation.value,
            unit = deviation.unit,
            icon = Icons.Outlined.Star,
            accentColor = accentColor,
        ),
    )
}

@Composable
private fun baselineStatusLabel(status: BaselineStatus, sampleCount: Int): String =
    when (status) {
        BaselineStatus.USUAL -> stringResource(R.string.baseline_status_usual)
        BaselineStatus.ABOVE -> stringResource(R.string.baseline_status_above)
        BaselineStatus.BELOW -> stringResource(R.string.baseline_status_below)
        BaselineStatus.UNUSUAL_HIGH -> stringResource(R.string.baseline_status_unusual_high)
        BaselineStatus.UNUSUAL_LOW -> stringResource(R.string.baseline_status_unusual_low)
        BaselineStatus.BUILDING ->
            stringResource(R.string.baseline_status_building, sampleCount, MinimumUnusualSamples)
    }

private fun signedValue(value: String, status: BaselineStatus): String =
    when (status) {
        BaselineStatus.ABOVE,
        BaselineStatus.UNUSUAL_HIGH -> "+$value"
        BaselineStatus.BELOW,
        BaselineStatus.UNUSUAL_LOW -> "-$value"
        BaselineStatus.USUAL,
        BaselineStatus.BUILDING -> value
    }
