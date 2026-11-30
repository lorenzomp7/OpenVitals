package tech.mmarca.openvitals.features.dashboard

import tech.mmarca.openvitals.core.period.PeriodSelection

/**
 * Back on the dashboard after another screen chose a period: the dashboard takes it, so a
 * month picked on the Sleep screen is the month the tiles show. True when the dashboard moved.
 */
internal fun DashboardViewModel.adoptSharedPeriod(shared: PeriodSelection? = sharedPeriod.current): Boolean {
    val state = uiState.value
    if (!dashboardShouldAdopt(shared, state.selectedRange, state.selectedDate, state.customPeriod != null)) return false
    val target = shared ?: return false
    // The date first, so the range's reload reads the new period once more at most.
    if (target.selectedDate != state.selectedDate) selectDate(target.selectedDate)
    if (target.selectedRange != state.selectedRange) selectRange(target.selectedRange)
    return true
}

/**
 * Whether the dashboard should take [shared]: it differs from what the dashboard shows, and
 * the dashboard is not on a custom span, which only the dashboard can pick.
 */
internal fun dashboardShouldAdopt(
    shared: PeriodSelection?,
    range: tech.mmarca.openvitals.core.period.TimeRange,
    date: java.time.LocalDate,
    onCustomPeriod: Boolean,
): Boolean = shared != null && !onCustomPeriod && (shared.selectedRange != range || shared.selectedDate != date)
