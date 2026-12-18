package tech.mmarca.openvitals.features.heart

import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.runtime.remember
import androidx.compose.ui.res.stringResource
import tech.mmarca.openvitals.R
import tech.mmarca.openvitals.core.period.DatePeriod
import tech.mmarca.openvitals.core.presentation.DateTimeFormatterProvider
import tech.mmarca.openvitals.core.presentation.MetricDetailSectionContext
import tech.mmarca.openvitals.core.presentation.UnitFormatter
import tech.mmarca.openvitals.core.stats.timeBucketedAverageOrNull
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
 * The day's HRV is the night that ended on it, the figure the dashboard and the readiness
 * use. With no night, the day's readings averaged stand in and the card says daytime.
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
    val hrvValues = dayHrvSamples.map { it.rmssdMs }
    val night = state.dayHrv
    val hrvMs = night?.rmssdMs
        ?: dayHrvSamples.timeBucketedAverageOrNull(time = { it.time }, value = { it.rmssdMs })
        ?: state.dayHrvMs
        ?: return
    val isDaytime = night == null || night.isDaytime
    val lowHrvMs = hrvValues.minOrNull() ?: hrvMs
    val highHrvMs = hrvValues.maxOrNull() ?: hrvMs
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
        highlightCard = {
            HRVDayCard(
                rmssdMs = hrvMs,
                isDaytime = isDaytime,
                unitFormatter = unitFormatter,
                modifier = metricModifier(),
            )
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
        statistics = {
            HeartNumericStatisticsContent(
                unitFormatter = unitFormatter,
                average = unitFormatter.hrv(hrvMs),
                low = unitFormatter.hrv(lowHrvMs),
                high = unitFormatter.hrv(highHrvMs),
                readings = dayHrvSamples.size.coerceAtLeast(1),
                comparison = display.hrvDayComparison,
                selectedRange = state.selectedRange,
                comparisonValueFormatter = { unitFormatter.hrv(it) },
                icon = Icons.Outlined.FavoriteBorder,
                accentColor = HeartColor,
                period = period,
                // A daytime figure is not a night: the normal range is not offered against it.
                baselineCurrentValue = hrvMs.takeUnless { isDaytime },
                baselineValues = display.hrvBaselineValues,
                baselineLogScale = true,
            )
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
            } else {
                HeartDailyEntryListContent(
                    entries = listOf(DailyHrv(state.selectedDate, hrvMs, isDaytime)),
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
