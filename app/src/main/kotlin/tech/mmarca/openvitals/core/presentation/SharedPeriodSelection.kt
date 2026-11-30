package tech.mmarca.openvitals.core.presentation

import java.time.LocalDate
import javax.inject.Inject
import javax.inject.Singleton
import tech.mmarca.openvitals.core.period.PeriodSelection
import tech.mmarca.openvitals.core.period.TimeRange

/**
 * The period the app shows: the range and date last chosen on any screen, this session. The
 * dashboard and every detail screen open on it and publish each change to it, so a month
 * picked on one screen is the month the next one shows. Held in memory only: a new session
 * starts from the dashboard's saved range and today.
 */
@Singleton
class SharedPeriodSelection @Inject constructor() {
    @Volatile
    var current: PeriodSelection? = null
        private set

    fun publish(selection: PeriodSelection) {
        current = selection
    }

    /** The shared range, or [fallback] before any screen has chosen one. */
    fun rangeOr(fallback: TimeRange): TimeRange = current?.selectedRange ?: fallback

    /** The shared date, or [fallback] before any screen has chosen one. */
    fun dateOr(fallback: LocalDate): LocalDate = current?.selectedDate ?: fallback
}
