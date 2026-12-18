package tech.mmarca.openvitals.features.activity

import android.util.Log
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.withContext
import tech.mmarca.openvitals.core.performance.DispatcherProvider
import tech.mmarca.openvitals.data.repository.contract.ActivityRepository
import tech.mmarca.openvitals.data.repository.contract.HeartRepository
import tech.mmarca.openvitals.domain.insights.DisciplineLoadDay
import tech.mmarca.openvitals.domain.insights.cardioLoadRestingBaseline
import tech.mmarca.openvitals.domain.model.DailySteps
import tech.mmarca.openvitals.domain.model.ExerciseData
import tech.mmarca.openvitals.domain.model.HeartRateSample
import tech.mmarca.openvitals.domain.preferences.BodyProfile
import tech.mmarca.openvitals.healthconnect.HealthConnectManager
import tech.mmarca.openvitals.healthconnect.withStrictHealthConnectReads

private const val TAG = "CardioLoadHistoryLoader"
private const val HistoryDays = 90L
private const val RestingLookbackDays = 29L
private const val ReadBlockDays = 15L
private const val KeptDays = 120L

/**
 * The cache key of the days kept: the time zone and the only profile fields that enter a day's
 * load (birth, sex, maximum heart rate). The resting heart rate is read from Health Connect, not
 * from the profile, and weight and height do not enter either, so changing them keeps the days.
 */
internal fun cardioLoadHistoryFingerprint(
    profile: BodyProfile,
    zone: ZoneId,
    today: LocalDate = LocalDate.now(zone),
): String {
    val normalized = profile.normalized(today)
    val inputs = listOf(
        normalized.birthYear ?: "auto",
        normalized.birthDate ?: "auto",
        normalized.maxHeartRateBpm ?: "auto",
        normalized.sex ?: "auto",
    ).joinToString("|")
    return "${zone.id}|${Integer.toHexString(inputs.hashCode())}"
}

/**
 * The daily cardio load by discipline of the days before the thirty the screen reads, so the
 * 42-day fitness curve has its 90 days. A day is read once and kept in [CardioLoadHistoryStore];
 * the next visit reads only the days it lacks. Reads are strict (a refused read throws instead of
 * answering empty), only run where Health Connect answers with other apps' data and only for a
 * range ending today; otherwise the cached days are used when they cover the range, and the
 * answer is null when they do not: a day that is not known is not a day of rest. Uses the
 * existing readers, so the one backoff, pacer and tally of Health Connect apply.
 */
class CardioLoadHistoryLoader @Inject constructor(
    private val activityRepository: ActivityRepository,
    private val heartRepository: HeartRepository,
    private val store: CardioLoadHistoryStore,
    private val healthConnectManager: HealthConnectManager,
    private val dispatchers: DispatcherProvider,
) {
    /**
     * The days from 89 days before [end] to the day before [freshStart], oldest first, or null
     * when any of them is neither cached nor readable.
     */
    suspend fun olderDays(end: LocalDate, freshStart: LocalDate, profile: BodyProfile): List<DisciplineLoadDay>? {
        val rangeStart = end.minusDays(HistoryDays - 1)
        val rangeEnd = freshStart.minusDays(1)
        if (rangeEnd.isBefore(rangeStart)) return null
        val zone = ZoneId.systemDefault()
        val fingerprint = cardioLoadHistoryFingerprint(profile, zone)
        val stored = store.read(fingerprint).orEmpty()
        val inRange = stored
            .filter { !it.date.isBefore(rangeStart) && !it.date.isAfter(rangeEnd) }
            .sortedBy { it.date }
        val covered = inRange.map { it.date }.toSet()
        val missing = generateSequence(rangeStart) { it.plusDays(1).takeUnless { next -> next.isAfter(rangeEnd) } }
            .filter { it !in covered }
            .toList()
        if (missing.isEmpty()) return inRange
        // A past day is not read: the cache is built from today and kept as it is.
        if (end != LocalDate.now(zone)) return null
        val read = try {
            if (!healthConnectManager.readsOtherAppsDataNow() || !heartRepository.hasHeartRateReadAccess()) {
                return null
            }
            withStrictHealthConnectReads { readDays(missing, rangeStart, rangeEnd, profile, zone) }
        } catch (error: CancellationException) {
            throw error
        } catch (_: Exception) {
            Log.w(TAG, "Could not read ${missing.size} older days of cardio load")
            return null
        }
        val keepFrom = end.minusDays(KeptDays - 1)
        val merged = (stored + read)
            .filter { !it.date.isBefore(keepFrom) && !it.date.isAfter(end) }
            .associateBy { it.date }
            .values
            .sortedBy { it.date }
        store.write(fingerprint, merged)
        return merged.filter { !it.date.isBefore(rangeStart) && !it.date.isAfter(rangeEnd) }
    }

    private suspend fun readDays(
        missing: List<LocalDate>,
        rangeStart: LocalDate,
        rangeEnd: LocalDate,
        profile: BodyProfile,
        zone: ZoneId,
    ): List<DisciplineLoadDay> {
        val first = missing.first()
        val restingByDate = heartRepository
            .loadDailyRestingHR(first.minusDays(RestingLookbackDays), rangeEnd)
            .associate { it.date to it.bpm }
        val observedMax = profile.maxHeartRateBpm?.toLong()
            ?: heartRepository.loadMaxHeartRate(startOf(rangeStart, zone), startOf(rangeEnd.plusDays(1), zone))
        val missingSet = missing.toSet()
        val result = mutableListOf<DisciplineLoadDay>()
        var blockStart = first
        while (!blockStart.isAfter(rangeEnd)) {
            val blockEnd = minOf(blockStart.plusDays(ReadBlockDays - 1), rangeEnd)
            val dates = generateSequence(blockStart) { it.plusDays(1).takeUnless { next -> next.isAfter(blockEnd) } }
                .filter { it in missingSet }
                .toList()
            if (dates.isEmpty()) {
                // The whole block is in the cache already.
                blockStart = blockEnd.plusDays(1)
                continue
            }
            val steps = activityRepository.loadDailySteps(blockStart, blockEnd).associateBy { it.date }
            val workouts = activityRepository.loadWorkouts(blockStart, blockEnd)
            val samples = heartRepository.loadHeartRateSamples(blockStart, blockEnd)
            result += withContext(dispatchers.default) {
                computeBlock(dates, steps, workouts, samples, restingByDate, observedMax, profile, zone)
            }
            blockStart = blockEnd.plusDays(1)
        }
        return result
    }

    private fun computeBlock(
        dates: List<LocalDate>,
        steps: Map<LocalDate, DailySteps>,
        workouts: List<ExerciseData>,
        samples: List<HeartRateSample>,
        restingByDate: Map<LocalDate, Long>,
        observedMax: Long?,
        profile: BodyProfile,
        zone: ZoneId,
    ): List<DisciplineLoadDay> {
        val samplesByDate = samples.sortedBy { it.time }.groupBy { it.time.atZone(zone).toLocalDate() }
        val blockMax = observedMax ?: samples.maxOfOrNull { it.beatsPerMinute }
        return dates.map { date ->
            val day = computeCardioLoadDay(
                date = date,
                steps = steps[date],
                samples = samplesByDate[date].orEmpty(),
                workouts = workouts.overlappingDay(date, zone),
                restingHeartRate = restingByDate[date],
                baselineRestingHeartRate = cardioLoadRestingBaseline(restingByDate, date),
                observedMaxHeartRate = blockMax,
                profile = profile,
                zone = zone,
            )
            DisciplineLoadDay(date, day.disciplineLoads)
        }
    }

    private fun startOf(date: LocalDate, zone: ZoneId): Instant = date.atStartOfDay(zone).toInstant()
}
