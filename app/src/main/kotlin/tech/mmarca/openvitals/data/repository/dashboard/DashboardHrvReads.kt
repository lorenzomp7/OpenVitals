package tech.mmarca.openvitals.data.repository.dashboard

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import tech.mmarca.openvitals.domain.dashboard.DashboardAggregator.medianDoubleValuesOrNull
import tech.mmarca.openvitals.domain.insights.OvernightHrvInput
import tech.mmarca.openvitals.domain.insights.nightlyHrvForDate
import tech.mmarca.openvitals.domain.model.DailyHrv
import tech.mmarca.openvitals.domain.model.HrvSample
import tech.mmarca.openvitals.domain.model.SleepData
import tech.mmarca.openvitals.healthconnect.HealthConnectManager

/**
 * Days back from the dashboard day that its HRV history reads: the normal range takes the 60
 * nights that end a week before the day, so it begins 66 days back.
 */
internal const val DashboardHrvHistoryDays = 66L

/** Days of the stress and body-energy baseline: the median of the 28 nights before the day. */
private const val HrvBaselineDays = 28L

/**
 * The HRV of one dashboard day, from the three things the loader reads: the day's own
 * readings, its sleep sessions and the nightly history.
 * [day] is the night that ended on the day (a daytime stand-in when no night has a reading);
 * [baselineRmssdMs] the median of the 28 nights before it; [nightlyHistory] the nights up to
 * and including the day, for the 7-night trend.
 */
internal class DashboardHrv(
    val day: DailyHrv?,
    val baselineRmssdMs: Double?,
    val nightlyHistory: List<DailyHrv>,
) {
    /** The sleep score's overnight input: a night with a baseline, never a daytime stand-in. */
    val overnightInput: OvernightHrvInput?
        get() {
            val night = day?.takeUnless { it.isDaytime } ?: return null
            val baseline = baselineRmssdMs?.takeIf { it > 0.0 } ?: return null
            return OvernightHrvInput(rmssdMs = night.rmssdMs, baselineRmssdMs = baseline)
        }
}

/**
 * [history] is null when the baselines were not asked for: the day then stands alone and
 * has no baseline. The day's value comes from [daySamples] and [sessions], so it agrees with
 * the one the Heart screen shows; the history's own entry for the day gives way to it.
 */
internal fun dashboardHrv(
    date: LocalDate,
    daySamples: List<HrvSample>,
    sessions: List<SleepData>?,
    history: List<DailyHrv>?,
    zone: ZoneId = ZoneId.systemDefault(),
): DashboardHrv {
    val day = nightlyHrvForDate(date, daySamples, sessions.orEmpty(), zone)
    val earlier = history.orEmpty().filter { it.date.isBefore(date) }
    val baseline = earlier
        .filter { !it.isDaytime && it.rmssdMs > 0.0 && !it.date.isBefore(date.minusDays(HrvBaselineDays)) }
        .map { it.rmssdMs }
        .medianDoubleValuesOrNull()
    return DashboardHrv(
        day = day,
        baselineRmssdMs = baseline,
        nightlyHistory = earlier + listOfNotNull(day),
    )
}

/**
 * Where the day's HRV readings begin: midnight of the day before, the same start the Heart
 * screen reads from, so one night gives one value on both.
 */
internal fun dashboardHrvReadStart(date: LocalDate, zone: ZoneId): Instant =
    date.minusDays(1).atStartOfDay(zone).toInstant()

/** The sleep sessions that can hold the night ending on [date], for a load that does not read the Sleep tile. */
internal suspend fun readDashboardHrvSessions(
    hc: HealthConnectManager,
    date: LocalDate,
    zone: ZoneId,
): List<SleepData> = hc.readSleepSessions(dashboardHrvReadStart(date, zone), date.plusDays(1).atStartOfDay(zone).toInstant())
