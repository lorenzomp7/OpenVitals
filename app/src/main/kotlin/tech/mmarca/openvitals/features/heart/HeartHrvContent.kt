package tech.mmarca.openvitals.features.heart

import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.res.stringResource
import kotlin.math.exp
import kotlin.math.ln
import tech.mmarca.openvitals.R
import tech.mmarca.openvitals.core.period.DatePeriod
import tech.mmarca.openvitals.core.presentation.DateTimeFormatterProvider
import tech.mmarca.openvitals.core.presentation.MetricDetailSectionContext
import tech.mmarca.openvitals.core.presentation.UnitFormatter
import tech.mmarca.openvitals.domain.model.DailyHrv
import tech.mmarca.openvitals.domain.model.VitalsMeasurementType
import tech.mmarca.openvitals.ui.components.ChartDaySelection
import tech.mmarca.openvitals.ui.components.localizedPeriodTitle
import tech.mmarca.openvitals.ui.theme.HeartColor

internal fun LazyListScope.hrvContent(
    state: HeartUiState,
    period: DatePeriod,
    unitFormatter: UnitFormatter,
    dateTimeFormatterProvider: DateTimeFormatterProvider,
    chartDaySelection: ChartDaySelection,
    sectionContext: MetricDetailSectionContext,
    onEditVitalsMeasurement: (VitalsMeasurementType, String) -> Unit,
    onDeleteVitalsMeasurement: (VitalsMeasurementType, String) -> Unit,
) {
    val display = state.display.metric
    when {
        display.hasDayHrv -> hrvDayContent(
            state = state,
            period = period,
            unitFormatter = unitFormatter,
            dateTimeFormatterProvider = dateTimeFormatterProvider,
            sectionContext = sectionContext,
            onEditVitalsMeasurement = onEditVitalsMeasurement,
            onDeleteVitalsMeasurement = onDeleteVitalsMeasurement,
        )
        display.hasPeriodHrv -> hrvPeriodContent(
            state = state,
            period = period,
            unitFormatter = unitFormatter,
            dateTimeFormatterProvider = dateTimeFormatterProvider,
            chartDaySelection = chartDaySelection,
            sectionContext = sectionContext,
        )
        !state.isLoading -> noHeartMetricData(
            titleRes = R.string.metric_hrv,
            messageRes = R.string.message_no_readings_period,
            icon = Icons.Outlined.FavoriteBorder,
            accentColor = HeartColor,
        )
    }
}

/**
 * The period's figure for the normal-range comparison: the geometric mean (the mean in ln)
 * of the nights only, the same scale the range is drawn on. A daytime stand-in is not a night.
 */
internal fun hrvBaselineCurrentValue(entries: List<DailyHrv>): Double? =
    entries.filterNot { it.isDaytime }
        .map { it.rmssdMs }
        .filter { it > 0.0 }
        .takeIf { it.isNotEmpty() }
        ?.let { values -> exp(values.map { ln(it) }.average()) }

/**
 * What the day card and its statistics show: the night's value and the readings it was taken
 * from, so the average always falls between the low and the high.
 */
internal data class HrvDayFigures(
    val valueMs: Double,
    val lowMs: Double,
    val highMs: Double,
    val readings: Int,
    val isDaytime: Boolean,
)

/** The figures of [night]; a day with no night and no morning reading has none, and shows no value. */
internal fun hrvDayFigures(night: DailyHrv?): HrvDayFigures? = night?.let {
    HrvDayFigures(
        valueMs = it.rmssdMs,
        lowMs = it.lowMs ?: it.rmssdMs,
        highMs = it.highMs ?: it.rmssdMs,
        readings = it.readingCount.coerceAtLeast(1),
        isDaytime = it.isDaytime,
    )
}

/**
 * The day's HRV is the night that ended on it, the figure the dashboard and the readiness
 * use. With no night, the first reading of the morning stands in and the card says daytime;
 * with neither the day has no value, only its readings (timeline and list) if there are any.
 */
private fun LazyListScope.hrvDayContent(
    state: HeartUiState,
    period: DatePeriod,
    unitFormatter: UnitFormatter,
    dateTimeFormatterProvider: DateTimeFormatterProvider,
    sectionContext: MetricDetailSectionContext,
    onEditVitalsMeasurement: (VitalsMeasurementType, String) -> Unit,
    onDeleteVitalsMeasurement: (VitalsMeasurementType, String) -> Unit,
) {
    val display = state.display.metric
    val dayHrvSamples = state.dayHrvSamples.sortedBy { it.time }
    val figures = hrvDayFigures(state.dayHrv)
    renderChartMetricSections(
        sectionContext = sectionContext,
        selectedRange = state.selectedRange,
        period = period,
        selectedDate = null,
        intradayChart = if (dayHrvSamples.size > 1) {
            {
                HrvTimelineCard(
                    date = state.selectedDate,
                    samples = dayHrvSamples,
                    unitFormatter = unitFormatter,
                    dateTimeFormatterProvider = dateTimeFormatterProvider,
                    modifier = metricModifier(),
                )
            }
        } else {
            null
        },
        highlightCard = figures?.let { day ->
            @Composable {
                HRVDayCard(
                    rmssdMs = day.valueMs,
                    isDaytime = day.isDaytime,
                    unitFormatter = unitFormatter,
                    modifier = metricModifier(),
                )
            }
        },
        dataConfidence = {
            if (dayHrvSamples.isNotEmpty()) {
                HeartRawDataConfidenceContent(
                    period = period,
                    entries = dayHrvSamples,
                    source = { it.source },
                    time = { it.time },
                    accentColor = HeartColor,
                )
            } else {
                HeartAggregateDataConfidenceContent(
                    period = period,
                    trackedDates = display.vitalsTrackedDates,
                    sampleCount = display.vitalsSampleCount,
                    accentColor = HeartColor,
                )
            }
        },
        statistics = figures?.let { day ->
            @Composable {
                HeartNumericStatisticsContent(
                    unitFormatter = unitFormatter,
                    average = unitFormatter.hrv(day.valueMs),
                    low = unitFormatter.hrv(day.lowMs),
                    high = unitFormatter.hrv(day.highMs),
                    readings = day.readings,
                    comparison = display.hrvDayComparison,
                    selectedRange = state.selectedRange,
                    comparisonValueFormatter = { value -> unitFormatter.hrv(value) },
                    icon = Icons.Outlined.FavoriteBorder,
                    accentColor = HeartColor,
                    period = period,
                    // A daytime figure is not a night: the normal range is not offered against it.
                    baselineCurrentValue = day.valueMs.takeUnless { day.isDaytime },
                    baselineValues = display.hrvBaselineValues,
                    baselineLogScale = true,
                )
            }
        },
        entries = {
            if (dayHrvSamples.isNotEmpty()) {
                HeartEntryListContent(
                    entries = dayHrvSamples,
                    value = { unitFormatter.hrv(it.rmssdMs).text },
                    source = { it.source },
                    time = { it.time },
                    dateTimeFormatterProvider = dateTimeFormatterProvider,
                    editable = { it.isOpenVitalsEntry && it.id.isNotBlank() },
                    onEdit = { onEditVitalsMeasurement(VitalsMeasurementType.HRV, it.id) },
                    onDelete = { onDeleteVitalsMeasurement(VitalsMeasurementType.HRV, it.id) },
                )
            } else if (figures != null) {
                HeartDailyEntryListContent(
                    entries = listOf(DailyHrv(state.selectedDate, figures.valueMs, figures.isDaytime)),
                    date = { it.date },
                    value = { unitFormatter.hrv(it.rmssdMs).text },
                    dateTimeFormatterProvider = dateTimeFormatterProvider,
                    accentColor = HeartColor,
                )
            }
        },
    )
}

private fun LazyListScope.hrvPeriodContent(
    state: HeartUiState,
    period: DatePeriod,
    unitFormatter: UnitFormatter,
    dateTimeFormatterProvider: DateTimeFormatterProvider,
    chartDaySelection: ChartDaySelection,
    sectionContext: MetricDetailSectionContext,
) {
    val display = state.display.metric
    val sorted = state.dailyHrv.sortedBy { it.date }
    val rangeSummary = display.hrvRangeSummary!!
    renderChartMetricSections(
        sectionContext = sectionContext,
        selectedRange = state.selectedRange,
        period = period,
        selectedDate = chartDaySelection.selectedDate,
        periodChart = {
            // The 90 days before the period carry the normal range for its first days.
            val nightly = remember(state.dailyHrv, state.baselineDailyHrv) {
                state.baselineDailyHrv + state.dailyHrv
            }
            HrvTrendChart(
                nightly = nightly,
                selectedRange = state.selectedRange,
                period = period,
                unitFormatter = unitFormatter,
                dateTimeFormatterProvider = dateTimeFormatterProvider,
                summaryText = "${localizedPeriodTitle(state.selectedRange, period)} · ${
                    stringResource(
                        R.string.summary_avg_value_range,
                        unitFormatter.hrv(rangeSummary.average).text,
                        unitFormatter.hrv(rangeSummary.min).text,
                        unitFormatter.hrv(rangeSummary.max).text,
                    )
                }",
                modifier = metricModifier(),
                selectedDate = chartDaySelection.selectedDate,
                onDateSelected = chartDaySelection.onDateSelected,
            )
        },
        selectedDayEntries = chartDaySelection.selectedDate?.let { selectedDate ->
            {
                HeartDailyEntryListContent(
                    entries = sorted.filter { it.date == selectedDate },
                    date = { it.date },
                    value = { unitFormatter.hrv(it.rmssdMs).text },
                    dateTimeFormatterProvider = dateTimeFormatterProvider,
                    accentColor = HeartColor,
                    titleDate = selectedDate,
                )
            }
        },
        dataConfidence = {
            HeartAggregateDataConfidenceContent(
                period = period,
                trackedDates = display.vitalsTrackedDates,
                sampleCount = display.vitalsSampleCount,
                accentColor = HeartColor,
            )
        },
        statistics = {
            HrvStatisticsContent(
                entries = sorted,
                previousEntries = state.previousDailyHrv,
                baselineEntries = state.baselineDailyHrv,
                period = period,
                selectedRange = state.selectedRange,
                unitFormatter = unitFormatter,
            )
        },
        entries = {
            HeartDailyEntryListContent(
                entries = sorted,
                date = { it.date },
                value = { unitFormatter.hrv(it.rmssdMs).text },
                dateTimeFormatterProvider = dateTimeFormatterProvider,
                accentColor = HeartColor,
            )
        },
    )
}
