package tech.mmarca.openvitals.healthconnect

import android.util.Log
import androidx.health.connect.client.HealthConnectClient
import androidx.health.connect.client.aggregate.AggregationResultGroupedByDuration
import androidx.health.connect.client.records.DistanceRecord
import androidx.health.connect.client.records.Record
import androidx.health.connect.client.records.StepsRecord
import androidx.health.connect.client.records.metadata.Metadata
import androidx.health.connect.client.request.AggregateGroupByDurationRequest
import androidx.health.connect.client.request.ReadRecordsRequest
import androidx.health.connect.client.testing.FakeHealthConnectClient
import androidx.health.connect.client.time.TimeRangeFilter
import androidx.health.connect.client.units.Length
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
 * The step-derived distance on a fake client: a run another app recorded keeps its own hour, and
 * the steps around it are turned into distance by hour, not by day.
 */
class StepDistanceHealthReaderTest {

    private val fake = FakeHealthConnectClient().apply { setPackageName(APP_PACKAGE) }
    private val client = AggregatingFakeHealthConnectClient(fake, platformTimeRange = true)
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
    fun `a run another app recorded keeps its hour and the day adds up to its distance plus the other steps`() =
        onTheTestClock {
            insertAs(ZEPP, steps(8_000, at(8), at(12)), steps(2_000, at(18), at(19)), distance(5_000.0, at(18), at(19)))

            reader().reconcileStepDerivedDistance(DAY..DAY, strideMeters = 0.7)

            assertThat(dailyDistance()).isWithin(1e-3).of(5_000.0 + 0.7 * 8_000)
            val own = ownDistances().single()
            assertThat(own.startTime).isEqualTo(at(8))
            assertThat(own.endTime).isEqualTo(at(12))
        }

    @Test
    fun `moving the run to another hour moves the estimate and leaves no stale block`() = onTheTestClock {
        insertAs(ZEPP, steps(8_000, at(8), at(12)), steps(2_000, at(18), at(19)), distance(5_000.0, at(18), at(19)))
        reader().reconcileStepDerivedDistance(DAY..DAY, strideMeters = 0.7)

        val run = allDistances().single { it.metadata.dataOrigin.packageName == ZEPP }
        // A record can be deleted only by the app that wrote it, in the fake as in Health Connect.
        fake.setPackageName(ZEPP)
        fake.deleteRecords(DistanceRecord::class, listOf(run.metadata.id), emptyList())
        fake.setPackageName(APP_PACKAGE)
        assertThat(allDistances().filter { it.metadata.dataOrigin.packageName == ZEPP }).isEmpty()
        insertAs(ZEPP, distance(5_000.0, at(8), at(9)))
        reader().reconcileStepDerivedDistance(DAY..DAY, strideMeters = 0.7)

        // 08-09 is the run's now; 09-12 and 18-19 are ours. 6,000 + 2,000 steps.
        assertThat(ownDistances().map { it.startTime to it.endTime })
            .containsExactly(at(9) to at(12), at(18) to at(19))
        assertThat(dailyDistance()).isWithin(1e-3).of(5_000.0 + 0.7 * 8_000)
    }

    @Test
    fun `a second pass changes nothing`() = onTheTestClock {
        insertAs(ZEPP, steps(3_000, at(8), at(10)))
        reader().reconcileStepDerivedDistance(DAY..DAY, strideMeters = 0.7)
        val first = ownDistances().map { it.metadata.id to it.metadata.clientRecordId }

        reader().reconcileStepDerivedDistance(DAY..DAY, strideMeters = 0.7)

        assertThat(ownDistances().map { it.metadata.id to it.metadata.clientRecordId }).isEqualTo(first)
    }

    @Test
    fun `a daily record from an older version is replaced by hourly blocks`() = onTheTestClock {
        insertAs(ZEPP, steps(4_000, at(9), at(11)))
        val legacyId = "${StepDistanceClientRecordIdPrefix}$DAY"
        fake.insertRecords(
            listOf(
                DistanceRecord(
                    startTime = at(0),
                    startZoneOffset = null,
                    endTime = at(23),
                    endZoneOffset = null,
                    distance = Length.meters(2_800.0),
                    metadata = Metadata.manualEntry(clientRecordId = legacyId, clientRecordVersion = 1L),
                ),
            ),
        )

        reader().reconcileStepDerivedDistance(DAY..DAY, strideMeters = 0.7)

        val own = ownDistances()
        assertThat(own.map { it.metadata.clientRecordId }).doesNotContain(legacyId)
        assertThat(own).hasSize(1)
        assertThat(own.single().distance.inMeters).isWithin(1e-3).of(2_800.0)
        assertThat(own.single().startTime).isEqualTo(at(9))
        assertThat(dailyDistance()).isWithin(1e-3).of(2_800.0)
    }

    @Test
    fun `a failed hourly steps read deletes nothing`() = onTheTestClock {
        insertAs(ZEPP, steps(8_000, at(8), at(12)), steps(2_000, at(18), at(19)))
        reader().reconcileStepDerivedDistance(DAY..DAY, strideMeters = 0.7)
        val before = ownDistances().map { Triple(it.metadata.id, it.metadata.clientRecordId, it.distance.inMeters) }
        assertThat(before).hasSize(2)

        // Without the steps the reconcile would see "none" and delete every block it wrote.
        flaky.failAggregates = true
        reader().reconcileStepDerivedDistance(DAY..DAY, strideMeters = 0.7)
        flaky.failAggregates = false

        assertThat(ownDistances().map { Triple(it.metadata.id, it.metadata.clientRecordId, it.distance.inMeters) })
            .containsExactlyElementsIn(before)
    }

    // Plumbing.

    /** The aggregating fake, whose duration aggregates can be made to fail. */
    private class FlakyClient(private val inner: HealthConnectClient) : HealthConnectClient by inner {
        var failAggregates = false

        override suspend fun aggregateGroupByDuration(
            request: AggregateGroupByDurationRequest,
        ): List<AggregationResultGroupedByDuration> {
            if (failAggregates) throw IllegalStateException("Health Connect unavailable")
            return inner.aggregateGroupByDuration(request)
        }
    }

    private val flaky = FlakyClient(client)

    private fun reader() = StepDistanceHealthReader(support(), APP_PACKAGE)

    private suspend fun dailyDistance(): Double =
        ActivityHealthReader(support(), APP_PACKAGE)
            .readDailySteps(DAY, DAY, includeSteps = true, includeDistance = true)
            .single { it.date == DAY }.distanceMeters

    private suspend fun allDistances(): List<DistanceRecord> =
        client.readRecords(
            ReadRecordsRequest(DistanceRecord::class, TimeRangeFilter.between(at(-24), at(48))),
        ).records

    private suspend fun ownDistances(): List<DistanceRecord> =
        allDistances().filter { it.metadata.dataOrigin.packageName == APP_PACKAGE }

    /** The fake stamps the origin from its package name at insert. */
    private suspend fun insertAs(packageName: String, vararg records: Record) {
        fake.setPackageName(packageName)
        fake.insertRecords(records.toList())
        fake.setPackageName(APP_PACKAGE)
    }

    private val zone: ZoneId get() = ZoneId.of(ZONE)

    private fun at(hour: Long): Instant = DAY.atStartOfDay(zone).toInstant().plusSeconds(hour * 3_600)

    private fun steps(count: Long, start: Instant, end: Instant) = StepsRecord(
        startTime = start,
        startZoneOffset = null,
        endTime = end,
        endZoneOffset = null,
        count = count,
        metadata = Metadata.manualEntry(),
    )

    private fun distance(meters: Double, start: Instant, end: Instant) = DistanceRecord(
        startTime = start,
        startZoneOffset = null,
        endTime = end,
        endZoneOffset = null,
        distance = Length.meters(meters),
        metadata = Metadata.manualEntry(),
    )

    private val testDispatcher = StandardTestDispatcher()
    private val testDispatchers = object : DispatcherProvider {
        override val main = testDispatcher
        override val io = testDispatcher
        override val default = testDispatcher
    }

    /** Every read hops to the support's dispatcher, so on this one the whole read is test time. */
    private fun onTheTestClock(body: suspend CoroutineScope.() -> Unit) = runTest(testDispatcher) { body() }

    private fun support(): HealthConnectReaderSupport {
        val diagnostics = mockk<HealthConnectDiagnostics>()
        every { diagnostics.summary() } returns "test"
        return HealthConnectReaderSupport(
            clientProvider = { flaky },
            diagnostics = diagnostics,
            rateLimitMessage = { "rate limited" },
            dispatchers = testDispatchers,
        )
    }

    private companion object {
        const val APP_PACKAGE = "tech.mmarca.openvitals"
        const val ZEPP = "com.xiaomi.hm.health"
        const val ZONE = "Europe/Rome"
        val DAY: LocalDate = LocalDate.of(2026, 3, 10)
    }
}
