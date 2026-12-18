package tech.mmarca.openvitals.features.heart

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import tech.mmarca.openvitals.R
import tech.mmarca.openvitals.core.period.DatePeriod
import tech.mmarca.openvitals.core.period.TimeRange
import tech.mmarca.openvitals.core.presentation.DateTimeFormatterProvider
import tech.mmarca.openvitals.core.presentation.UnitFormatter
import tech.mmarca.openvitals.domain.insights.hrvTrendSeries
import tech.mmarca.openvitals.domain.model.DailyHrv
import tech.mmarca.openvitals.ui.components.ChartBandSpan
import tech.mmarca.openvitals.ui.components.ChartMarker
import tech.mmarca.openvitals.ui.components.MetricLineChart
import tech.mmarca.openvitals.ui.components.MetricLinePoint
import tech.mmarca.openvitals.ui.components.MetricLineSeries
import tech.mmarca.openvitals.ui.theme.HeartColor

/**
 * What the HRV period chart draws, in plot terms: the night values, the 7-day mean, the
 * normal band as of each day, and where a day has no reading. Days after [today] are left
 * out of all four.
 */
internal data class HrvTrendChartData(
    val nightly: List<MetricLinePoint>,
    val sevenDay: List<MetricLinePoint>,
    val band: List<ChartBandSpan>,
    /** Where, along the period, a day inside it has no value: 0..1, the middle of the day's slot. */
    val missingXFractions: List<Float>,
)

/**
 * [nightly] must reach back 66 days before the period for the first days to have a band. A
 * day's slot is its place in the whole [period], as the line chart lays it out, so a period
 * that runs past [today] keeps its empty tail.
 */
internal fun hrvTrendChartData(
    nightly: List<DailyHrv>,
    period: DatePeriod,
    today: LocalDate,
): HrvTrendChartData {
    val end = minOf(period.end, today)
    if (end.isBefore(period.start)) return HrvTrendChartData(emptyList(), emptyList(), emptyList(), emptyList())
    val dayCount = ChronoUnit.DAYS.between(period.start, period.end).toInt() + 1
    fun xFraction(date: LocalDate): Float = (ChronoUnit.DAYS.between(period.start, date) + 0.5f) / dayCount

    val shown = DatePeriod(period.start, end)
    val byDate = nightly.associateBy { it.date }
    val trend = hrvTrendSeries(nightly, shown)
    return HrvTrendChartData(
        nightly = trend.mapNotNull { point ->
            byDate[point.date]?.let { MetricLinePoint(date = point.date, value = it.rmssdMs) }
        },
        sevenDay = trend.mapNotNull { point ->
            point.sevenDayMeanMs?.let { MetricLinePoint(date = point.date, value = it) }
        },
        band = trend.mapNotNull { point ->
            val low = point.normalLowMs ?: return@mapNotNull null
            val high = point.normalHighMs ?: return@mapNotNull null
            ChartBandSpan(xFraction = xFraction(point.date), low = low, high = high)
        },
        missingXFractions = trend.filter { it.date !in byDate }.map { xFraction(it.date) },
    )
}

/** HRV over a week, a month or a year: the night values, their 7-day mean and the normal band. */
@Composable
internal fun HrvTrendChart(
    nightly: List<DailyHrv>,
    selectedRange: TimeRange,
    period: DatePeriod,
    unitFormatter: UnitFormatter,
    dateTimeFormatterProvider: DateTimeFormatterProvider,
    summaryText: String,
    modifier: Modifier = Modifier,
    selectedDate: LocalDate? = null,
    onDateSelected: ((LocalDate) -> Unit)? = null,
) {
    val data = remember(nightly, period) { hrvTrendChartData(nightly, period, LocalDate.now()) }
    val markerColor = MaterialTheme.colorScheme.outline
    val title = stringResource(R.string.metric_hrv)
    val legend = stringResource(
        R.string.hrv_trend_legend,
        stringResource(R.string.hrv_trend_normal),
        stringResource(R.string.hrv_trend_no_reading),
    )
    val sevenDayLabel = stringResource(R.string.hrv_trend_seven_day)
    MetricLineChart(
        title = title,
        series = listOfNotNull(
            MetricLineSeries(
                points = data.nightly,
                color = HeartColor.copy(alpha = 0.45f),
                label = title,
                drawLine = false,
            ),
            data.sevenDay.takeIf { it.isNotEmpty() }?.let {
                MetricLineSeries(points = it, color = HeartColor, label = sevenDayLabel, drawDots = false)
            },
        ),
        selectedRange = selectedRange,
        period = period,
        accentColor = HeartColor,
        summaryText = "$summaryText\n$legend",
        dateTimeFormatterProvider = dateTimeFormatterProvider,
        modifier = modifier,
        selectedDate = selectedDate,
        onDateSelected = onDateSelected,
        valueFormatter = { unitFormatter.hrv(it).text },
        band = data.band,
        markers = data.missingXFractions.map { ChartMarker(it, markerColor) },
    )
}
