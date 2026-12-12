package tech.mmarca.openvitals.domain.insights

import java.time.LocalDate

/**
 * The days up to a date whose peak heart rate and resting baseline its cardio load reads.
 * The dashboard and the cardio load page both read these, so one day has one number:
 * a two-week peak on one screen and a thirty-day peak on the other gave 179 and 79.
 */
const val CardioLoadReferenceDays = 30L

/** The [CardioLoadReferenceDays] days ending on [date], both ends included. */
fun cardioLoadReferenceWindow(date: LocalDate): ClosedRange<LocalDate> =
    date.minusDays(CardioLoadReferenceDays - 1)..date

/** The middle resting heart rate of the window's days, the lower middle for an even count. */
fun cardioLoadRestingBaseline(restingByDate: Map<LocalDate, Long>, date: LocalDate): Long? {
    val window = cardioLoadReferenceWindow(date)
    val values = restingByDate.filterKeys { it in window }.values.sorted()
    return values.getOrNull(values.lastIndex / 2).takeIf { values.isNotEmpty() }
}
