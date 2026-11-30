package tech.mmarca.openvitals.healthconnect

import java.time.LocalDate
import java.time.ZoneId
import tech.mmarca.openvitals.domain.insights.basalMetabolicRateKcal
import tech.mmarca.openvitals.domain.model.BmrEntry
import tech.mmarca.openvitals.domain.preferences.BodyProfile

/**
 * The basal metabolic rate estimated from the body profile (Mifflin-St Jeor), for wherever
 * Health Connect holds no reading or OpenVitals may not read one: the app shows and counts the
 * estimate instead of nothing. It is never written to Health Connect.
 */
object EstimatedBmr {
    /** Today's estimate, or null while the profile lacks sex, birth year, weight or height. */
    @Volatile
    var kcalPerDay: Double? = null
        private set

    /** Kept in step with the profile each time it is read or saved. */
    fun update(profile: BodyProfile) {
        kcalPerDay = profile.basalMetabolicRateKcal()
    }

    /** One estimated entry a day from [start] to [end] (not past today), noon local time. */
    fun dailyEntries(start: LocalDate, end: LocalDate, zone: ZoneId = ZoneId.systemDefault()): List<BmrEntry> =
        estimatedBmrEntries(kcalPerDay, start, end, LocalDate.now(zone), zone)
}

/** The entries [EstimatedBmr.dailyEntries] draws, apart from the clock. */
internal fun estimatedBmrEntries(
    kcalPerDay: Double?,
    start: LocalDate,
    end: LocalDate,
    today: LocalDate,
    zone: ZoneId,
): List<BmrEntry> {
    val kcal = kcalPerDay ?: return emptyList()
    val last = minOf(end, today)
    if (last.isBefore(start)) return emptyList()
    return generateSequence(start) { it.plusDays(1) }
        .takeWhile { !it.isAfter(last) }
        .map { day ->
            BmrEntry(
                time = day.atTime(12, 0).atZone(zone).toInstant(),
                kcalPerDay = kcal,
                source = EstimatedBmrSource,
            )
        }
        .toList()
}

/** The source an estimated entry carries: the app itself, as for its own calculations. */
internal const val EstimatedBmrSource = "tech.mmarca.openvitals"

