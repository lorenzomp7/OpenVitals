package tech.mmarca.openvitals.domain.insights

import java.time.LocalDate
import java.time.ZoneId
import kotlin.math.exp
import kotlin.math.ln
import tech.mmarca.openvitals.domain.model.DailyHrv
import tech.mmarca.openvitals.domain.model.HrvSample
import tech.mmarca.openvitals.domain.model.SleepData

/** The hour of the local morning up to which a reading outside a night still counts as the day's value. */
private const val MorningFallbackEndHour = 12

/**
 * The HRV of the night that ends on [date]: the geometric mean (the mean of the natural
 * logs, back to ms) of the readings inside the main sleep session that ends that day, so
 * the evening before belongs to the day the night ends. A daytime reading never enters it.
 * With no session, or no reading inside it, the day's first reading from 00:00 to 12:00 is
 * the value, marked [DailyHrv.isDaytime]; with none of those the day has no value.
 */
fun nightlyHrvForDate(
    date: LocalDate,
    samples: List<HrvSample>,
    sessions: List<SleepData>,
    zone: ZoneId = ZoneId.systemDefault(),
): DailyHrv? = nightlyHrvOf(
    date = date,
    samples = samples,
    mainSession = sessions
        .filter { it.endTime.atZone(zone).toLocalDate() == date }
        .mainSleepSession(),
    zone = zone,
)

/** [nightlyHrvForDate] for each day from [start] to [end]; a day with no value is left out. */
fun nightlyHrvSeries(
    start: LocalDate,
    end: LocalDate,
    samples: List<HrvSample>,
    sessions: List<SleepData>,
    zone: ZoneId = ZoneId.systemDefault(),
): List<DailyHrv> {
    if (end.isBefore(start)) return emptyList()
    val sessionsByDate = sessions.groupBy { it.endTime.atZone(zone).toLocalDate() }
    val sorted = samples.sortedBy { it.time }
    return generateSequence(start) { it.plusDays(1).takeUnless { next -> next.isAfter(end) } }
        .mapNotNull { date ->
            nightlyHrvOf(
                date = date,
                samples = sorted,
                mainSession = sessionsByDate[date].orEmpty().mainSleepSession(),
                zone = zone,
            )
        }
        .toList()
}

private fun nightlyHrvOf(
    date: LocalDate,
    samples: List<HrvSample>,
    mainSession: SleepData?,
    zone: ZoneId,
): DailyHrv? {
    if (mainSession != null) {
        val night = samples.filter { sample ->
            sample.rmssdMs > 0.0 &&
                !sample.time.isBefore(mainSession.startTime) &&
                !sample.time.isAfter(mainSession.endTime)
        }
        if (night.isNotEmpty()) {
            return DailyHrv(
                date = date,
                rmssdMs = night.geometricMeanMs(),
                lowMs = night.minOf { it.rmssdMs },
                highMs = night.maxOf { it.rmssdMs },
                readingCount = night.size,
            )
        }
    }
    val morningStart = date.atStartOfDay(zone).toInstant()
    val morningEnd = date.atTime(MorningFallbackEndHour, 0).atZone(zone).toInstant()
    val firstOfMorning = samples
        .filter { it.rmssdMs > 0.0 && !it.time.isBefore(morningStart) && it.time.isBefore(morningEnd) }
        .minByOrNull { it.time }
        ?: return null
    return DailyHrv(
        date = date,
        rmssdMs = firstOfMorning.rmssdMs,
        isDaytime = true,
        lowMs = firstOfMorning.rmssdMs,
        highMs = firstOfMorning.rmssdMs,
        readingCount = 1,
    )
}

private fun List<HrvSample>.geometricMeanMs(): Double = exp(map { ln(it.rmssdMs) }.average())
