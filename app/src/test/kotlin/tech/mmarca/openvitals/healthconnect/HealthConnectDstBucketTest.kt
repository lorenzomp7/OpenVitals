package tech.mmarca.openvitals.healthconnect

import android.util.Log
import androidx.health.connect.client.HealthConnectClient
import androidx.health.connect.client.records.HeartRateRecord
import androidx.health.connect.client.records.HydrationRecord
import androidx.health.connect.client.records.Record
import androidx.health.connect.client.records.RestingHeartRateRecord
import androidx.health.connect.client.records.StepsRecord
import androidx.health.connect.client.records.TotalCaloriesBurnedRecord
import androidx.health.connect.client.records.metadata.Device
import androidx.health.connect.client.records.metadata.Metadata
import androidx.health.connect.client.testing.FakeHealthConnectClient
import androidx.health.connect.client.units.Energy
import androidx.health.connect.client.units.Volume
import com.google.common.truth.Truth.assertThat
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkStatic
import io.mockk.unmockkStatic
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.util.TimeZone
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Before
import org.junit.Test
import tech.mmarca.openvitals.core.performance.DispatcherProvider

/**
 * A daily read over a range crossing a DST fall-back. `Duration.ofDays(1)` slicing is
 * instant-aligned, so a 25-hour local day leaves a clipped final bucket whose midpoint
 * lands on the same date as the bucket before it. The zone is pinned, because on a UTC
 * box there is no transition to cross.
 */
class HealthConnectDstBucketTest {

    private lateinit var systemZone: TimeZone

    @Before
    fun setUp() {
        systemZone = TimeZone.getDefault()
        TimeZone.setDefault(TimeZone.getTimeZone(ZONE))
        HealthConnectRateLimitBackoff.resetForTest()
        mockkStatic(Log::class)
        every { Log.d(any(), any<String>()) } returns 0
        every { Log.w(any(), any<String>()) } returns 0
        every { Log.w(any(), any<String>(), any()) } returns 0
        every { Log.e(any(), any<String>(), any()) } returns 0
    }

    @After
    fun tearDown() {
        TimeZone.setDefault(systemZone)
        unmockkStatic(Log::class)
    }

    @Test
    fun `the range really does hand back a clipped tail bucket`() = onTheTestClock {
        // The premise every other case rests on: Health Connect clips.
        val client = seeded(
            steps(500, at(LAST, 12), at(LAST, 13)),
            steps(120, at(LAST, 23), at(LAST, 23, minutes = 45)),
        )
        val buckets = client.aggregateGroupByDuration(
            androidx.health.connect.client.request.AggregateGroupByDurationRequest(
                metrics = setOf(StepsRecord.COUNT_TOTAL),
                timeRangeFilter = androidx.health.connect.client.time.TimeRangeFilter.between(
                    FIRST.atStartOfDay(zone).toInstant(),
                    LAST.plusDays(1).atStartOfDay(zone).toInstant(),
                ),
                timeRangeSlicer = java.time.Duration.ofDays(1),
            ),
        )
        val tail = buckets.last()
        assertThat(java.time.Duration.between(tail.startTime, tail.endTime))
            .isLessThan(java.time.Duration.ofDays(1))
        assertThat(dayBucketDate(tail.startTime, tail.endTime, zone)).isEqualTo(LAST)
        assertThat(buckets.count { dayBucketDate(it.startTime, it.endTime, zone) == LAST })
            .isEqualTo(2)
    }

    @Test
    fun `readDailySteps sums a clipped tail bucket onto its date instead of duplicating it`() =
        onTheTestClock {
            val client = seeded(
                steps(1_000, at(FIRST, 10), at(FIRST, 11)),
                steps(500, at(LAST, 12), at(LAST, 13)),
                // Inside the leftover hour that becomes its own bucket.
                steps(120, at(LAST, 23), at(LAST, 23, minutes = 45)),
            )

            val days = activity(client).readDailySteps(FIRST, LAST)

            assertThat(days.map { it.date }).containsNoDuplicates()
            assertThat(days.single { it.date == LAST }.steps).isEqualTo(620)
            assertThat(days.single { it.date == FIRST }.steps).isEqualTo(1_000)
        }

    @Test
    fun `readDailyHydration sums same-date buckets instead of keeping the last`() = onTheTestClock {
        val client = seeded(
            hydration(1.5, at(LAST, 12), at(LAST, 13)),
            hydration(0.2, at(LAST, 23), at(LAST, 23, minutes = 45)),
        )

        val days = hydration(client).readDailyHydration(FIRST, LAST)

        assertThat(days.map { it.date }).containsNoDuplicates()
        assertThat(days.single { it.date == LAST }.liters).isWithin(1e-9).of(1.7)
    }

    @Test
    fun `a daily heart summary spans its buckets rather than reporting the last sliver`() =
        onTheTestClock {
            val client = seeded(
                heartRate(at(LAST, 12), 60),
                heartRate(at(LAST, 13), 80),
                // A single high sample in the tail hour must raise the maximum without becoming the average.
                heartRate(at(LAST, 23), 150),
            )

            val days = heart(client).readDailyHeartRateAggregates(FIRST, LAST).map { it.summary }

            val day = days.single { it.date == LAST }
            assertThat(day.maxBpm).isEqualTo(150)
            assertThat(day.minBpm).isEqualTo(60)
            // Hour-sliced and duration-weighted: three recorded hours count once each.
            assertThat(day.avgBpm).isIn(96L..97L)
        }

    @Test
    fun `readDailySteps files late evening steps on the fall-back range under their own day`() =
        onTheTestClock {
            val client = seeded(
                steps(300, at(FALL_BACK_DAY, 23, 30), at(FALL_BACK_DAY, 23, 45)),
                steps(200, at(FALL_BACK_DAY.plusDays(1), 23, 30), at(FALL_BACK_DAY.plusDays(1), 23, 45)),
            )

            val days = activity(client).readDailySteps(FIRST, FALL_BACK_DAY.plusDays(3))

            assertThat(days.single { it.date == FALL_BACK_DAY }.steps).isEqualTo(300)
            assertThat(days.single { it.date == FALL_BACK_DAY.plusDays(1) }.steps).isEqualTo(200)
        }

    @Test
    fun `readDailySteps files just-after-midnight steps on the spring-forward range under their own day`() =
        onTheTestClock {
            val client = seeded(
                steps(150, at(SPRING_DAY, 0, 30), at(SPRING_DAY, 0, 45)),
            )

            val days = activity(client).readDailySteps(SPRING_DAY.minusDays(5), SPRING_DAY.plusDays(1))

            assertThat(days.map { it.date }).containsExactly(SPRING_DAY)
            assertThat(days.single().steps).isEqualTo(150)
        }

    @Test
    fun `readDailyHydration files evening and early morning drinks under their own day`() = onTheTestClock {
        val client = seeded(
            hydration(0.4, at(FALL_BACK_DAY, 23, 30), at(FALL_BACK_DAY, 23, 40)),
            hydration(0.3, at(FALL_BACK_DAY.plusDays(1), 23, 30), at(FALL_BACK_DAY.plusDays(1), 23, 40)),
            hydration(0.2, at(SPRING_DAY, 0, 30), at(SPRING_DAY, 0, 40)),
        )

        val fall = hydration(client).readDailyHydration(FIRST, FALL_BACK_DAY.plusDays(3))
        val spring = hydration(client).readDailyHydration(SPRING_DAY.minusDays(5), SPRING_DAY.plusDays(1))

        assertThat(fall.single { it.date == FALL_BACK_DAY }.liters).isWithin(1e-9).of(0.4)
        assertThat(fall.single { it.date == FALL_BACK_DAY.plusDays(1) }.liters).isWithin(1e-9).of(0.3)
        assertThat(spring.single { it.date == SPRING_DAY }.liters).isWithin(1e-9).of(0.2)
    }

    @Test
    fun `readDailyNutrition files recorded calories under their own day around a clock change`() =
        onTheTestClock {
            val client = seeded(
                calories(120.0, at(FALL_BACK_DAY, 23, 30), at(FALL_BACK_DAY, 23, 45)),
                calories(80.0, at(SPRING_DAY, 0, 30), at(SPRING_DAY, 0, 45)),
            )
            val reader = NutritionHealthReader(support(client), APP_PACKAGE)

            val fall = reader.readDailyNutrition(FIRST, FALL_BACK_DAY.plusDays(3), includeHydration = false)
            val spring = reader.readDailyNutrition(
                SPRING_DAY.minusDays(5), SPRING_DAY.plusDays(1), includeHydration = false,
            )

            assertThat(fall.single { it.date == FALL_BACK_DAY }.caloriesBurnedKcal).isWithin(1e-6).of(120.0)
            assertThat(spring.single { it.date == SPRING_DAY }.caloriesBurnedKcal).isWithin(1e-6).of(80.0)
        }

    @Test
    fun `readDailyRestingHR files a late evening reading under its own day`() = onTheTestClock {
        val client = seeded(resting(at(FALL_BACK_DAY, 23, 30), 58))

        val days = heart(client).readDailyRestingHR(FIRST, FALL_BACK_DAY.plusDays(3))

        assertThat(days.map { it.date }).containsExactly(FALL_BACK_DAY)
        assertThat(days.single().bpm).isEqualTo(58)
    }

    private val testDispatcher = StandardTestDispatcher()
    private val testDispatchers = object : DispatcherProvider {
        override val main = testDispatcher
        override val io = testDispatcher
        override val default = testDispatcher
    }

    /** Every read hops to the support's dispatcher, so on this one the whole read is test time. */
    private fun onTheTestClock(body: suspend CoroutineScope.() -> Unit) = runTest(testDispatcher) { body() }

    private val zone: ZoneId get() = ZoneId.of(ZONE)
    private val watch = Device(type = Device.TYPE_WATCH)

    private fun at(date: LocalDate, hour: Long, minutes: Long = 0): Instant =
        date.atStartOfDay(zone).toInstant().plusSeconds(hour * 3_600 + minutes * 60)

    private fun steps(count: Long, start: Instant, end: Instant) = StepsRecord(
        startTime = start,
        startZoneOffset = null,
        endTime = end,
        endZoneOffset = null,
        count = count,
        metadata = Metadata.autoRecorded(watch),
    )

    private fun hydration(liters: Double, start: Instant, end: Instant) = HydrationRecord(
        startTime = start,
        startZoneOffset = null,
        endTime = end,
        endZoneOffset = null,
        volume = Volume.liters(liters),
        metadata = Metadata.autoRecorded(watch),
    )

    private fun heartRate(time: Instant, bpm: Long) = HeartRateRecord(
        startTime = time,
        startZoneOffset = null,
        endTime = time.plusSeconds(60),
        endZoneOffset = null,
        samples = listOf(HeartRateRecord.Sample(time = time, beatsPerMinute = bpm)),
        metadata = Metadata.autoRecorded(watch),
    )

    private fun calories(kcal: Double, start: Instant, end: Instant) = TotalCaloriesBurnedRecord(
        startTime = start,
        startZoneOffset = null,
        endTime = end,
        endZoneOffset = null,
        energy = Energy.kilocalories(kcal),
        metadata = Metadata.autoRecorded(watch),
    )

    private fun resting(time: Instant, bpm: Long) = RestingHeartRateRecord(
        time = time,
        zoneOffset = null,
        beatsPerMinute = bpm,
        metadata = Metadata.autoRecorded(watch),
    )

    private suspend fun seeded(vararg records: Record): AggregatingFakeHealthConnectClient {
        val client = FakeHealthConnectClient()
        client.setPackageName(APP_PACKAGE)
        if (records.isNotEmpty()) client.insertRecords(records.toList())
        return AggregatingFakeHealthConnectClient(client)
    }

    private fun support(client: HealthConnectClient): HealthConnectReaderSupport {
        val diagnostics = mockk<HealthConnectDiagnostics>()
        every { diagnostics.summary() } returns "test"
        return HealthConnectReaderSupport(
            clientProvider = { client },
            diagnostics = diagnostics,
            rateLimitMessage = { "rate limited" },
            dispatchers = testDispatchers,
        )
    }

    private fun activity(client: HealthConnectClient) =
        ActivityHealthReader(support(client), APP_PACKAGE)

    private fun hydration(client: HealthConnectClient) =
        HydrationHealthReader(support(client), APP_PACKAGE)

    private fun heart(client: HealthConnectClient) = HeartHealthReader(support(client), "tech.mmarca.openvitals")

    private companion object {
        const val APP_PACKAGE = "tech.mmarca.openvitals"

        /** Madrid fell back on 2025-10-26, making that local day 25 hours long. */
        const val ZONE = "Europe/Madrid"
        val FIRST: LocalDate = LocalDate.of(2025, 10, 25)
        val LAST: LocalDate = LocalDate.of(2025, 10, 27)

        /** The 25-hour day. Its evening used to be filed under the next date. */
        val FALL_BACK_DAY: LocalDate = LocalDate.of(2025, 10, 26)

        /** Madrid sprang forward on 2025-03-30; the 24h slices after it start an hour into the day. */
        val SPRING_DAY: LocalDate = LocalDate.of(2025, 4, 2)
    }
}
