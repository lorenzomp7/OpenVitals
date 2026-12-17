package tech.mmarca.openvitals.healthconnect

import android.util.Log
import androidx.health.connect.client.HealthConnectClient
import androidx.health.connect.client.aggregate.AggregationResult
import androidx.health.connect.client.records.ActiveCaloriesBurnedRecord
import androidx.health.connect.client.records.DistanceRecord
import androidx.health.connect.client.records.Record
import androidx.health.connect.client.records.StepsRecord
import androidx.health.connect.client.records.metadata.Metadata
import androidx.health.connect.client.request.AggregateRequest
import androidx.health.connect.client.testing.FakeHealthConnectClient
import androidx.health.connect.client.units.Energy
import androidx.health.connect.client.units.Length
import com.google.common.truth.Truth.assertThat
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkStatic
import io.mockk.unmockkStatic
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Before
import org.junit.Test
import tech.mmarca.openvitals.core.performance.DispatcherProvider
import tech.mmarca.openvitals.domain.model.ActivitySourceMetric

/**
 * Two apps count the same walk. Health Connect shows one total, and this reader says what each
 * app wrote, so the screen can say how much was dropped as a duplicate.
 */
class ActivitySourceBreakdownHealthReaderTest {

    private val fake = FakeHealthConnectClient().apply { setPackageName(APP_PACKAGE) }
    private val client = AggregatingFakeHealthConnectClient(
        fake,
        // The watch outranks the phone where both counted the same minutes.
        originPriority = listOf(WATCH, PHONE),
    )

    @Before
    fun setUp() {
        HealthConnectRateLimitBackoff.resetForTest()
        HealthConnectCallCounters.resetForTest()
        mockkStatic(Log::class)
        every { Log.d(any(), any<String>()) } returns 0
        every { Log.w(any(), any<String>()) } returns 0
        every { Log.w(any(), any<String>(), any()) } returns 0
        every { Log.e(any(), any<String>(), any()) } returns 0
    }

    @After
    fun tearDown() {
        HealthConnectCallCounters.resetForTest()
        unmockkStatic(Log::class)
    }

    @Test
    fun `overlapping steps are counted once in the total and in full per app`() = onTheTestClock {
        insertAs(WATCH, steps(3_000, at(8), at(9)))
        insertAs(PHONE, steps(2_000, at(8), at(9)), steps(1_000, at(10), at(11)))

        val breakdown = reader().read(ActivitySourceMetric.STEPS, at(0), at(24))!!

        assertThat(breakdown.dedupedTotal).isEqualTo(4_000.0)
        assertThat(breakdown.perSource.associate { it.packageName to it.value })
            .containsExactly(WATCH, 3_000.0, PHONE, 3_000.0)
        assertThat(breakdown.duplicateExcess).isEqualTo(2_000.0)
    }

    @Test
    fun `the apps are listed largest first`() = onTheTestClock {
        insertAs(WATCH, steps(500, at(8), at(9)))
        insertAs(PHONE, steps(900, at(10), at(11)))

        val breakdown = reader().read(ActivitySourceMetric.STEPS, at(0), at(24))!!

        assertThat(breakdown.perSource.map { it.packageName }).containsExactly(PHONE, WATCH).inOrder()
        assertThat(breakdown.duplicateExcess).isEqualTo(0.0)
    }

    @Test
    fun `a read costs one call plus one per app, under its own name`() = onTheTestClock {
        insertAs(WATCH, steps(3_000, at(8), at(9)))
        insertAs(PHONE, steps(2_000, at(8), at(9)))

        reader().read(ActivitySourceMetric.STEPS, at(0), at(24))

        assertThat(started("readActivitySourceBreakdown")).isEqualTo(3)
    }

    @Test
    fun `the daily steps read does not count as a breakdown read`() = onTheTestClock {
        insertAs(WATCH, steps(3_000, at(8), at(9)))

        ActivityHealthReader(support(), APP_PACKAGE).readDailySteps(DAY, DAY)

        assertThat(started("readActivitySourceBreakdown")).isEqualTo(0)
        assertThat(started("readDailySteps")).isEqualTo(1)
    }

    @Test
    fun `distance is in meters and active calories in kilocalories`() = onTheTestClock {
        insertAs(
            WATCH,
            DistanceRecord(at(8), null, at(9), null, Length.meters(5_000.0), Metadata.manualEntry()),
            ActiveCaloriesBurnedRecord(at(8), null, at(9), null, Energy.kilocalories(300.0), Metadata.manualEntry()),
        )

        val distance = reader().read(ActivitySourceMetric.DISTANCE, at(0), at(24))!!
        val calories = reader().read(ActivitySourceMetric.ACTIVE_CALORIES, at(0), at(24))!!

        assertThat(distance.dedupedTotal).isWithin(1e-6).of(5_000.0)
        assertThat(calories.perSource.single().value).isWithin(1e-6).of(300.0)
    }

    @Test
    fun `no app wrote the metric means no breakdown and no per-app call`() = onTheTestClock {
        assertThat(reader().read(ActivitySourceMetric.STEPS, at(0), at(24))).isNull()
        assertThat(started("readActivitySourceBreakdown")).isEqualTo(1)
    }

    @Test
    fun `a failed read gives no breakdown instead of a partial one`() = onTheTestClock {
        val failing = mockk<HealthConnectClient>()
        coEvery { failing.aggregate(any()) } throws IllegalStateException("Health Connect unavailable")
        val diagnostics = mockk<HealthConnectDiagnostics>()
        every { diagnostics.summary() } returns "test"
        val support = HealthConnectReaderSupport(
            clientProvider = { failing },
            diagnostics = diagnostics,
            rateLimitMessage = { "rate limited" },
            dispatchers = testDispatchers,
        )

        assertThat(ActivitySourceBreakdownHealthReader(support).read(ActivitySourceMetric.STEPS, at(0), at(24)))
            .isNull()
    }

    @Test
    fun `a per-app call that fails drops the whole breakdown`() = onTheTestClock {
        insertAs(WATCH, steps(3_000, at(8), at(9)))
        val partial = object : HealthConnectClient by client {
            override suspend fun aggregate(request: AggregateRequest): AggregationResult {
                // The unfiltered total answers; the per-app call does not.
                val filtered = request.javaClass.getMethod("getDataOriginFilter\$connect_client")
                    .invoke(request) as Set<*>
                if (filtered.isNotEmpty()) throw IllegalStateException("Health Connect unavailable")
                return client.aggregate(request)
            }
        }
        val diagnostics = mockk<HealthConnectDiagnostics>()
        every { diagnostics.summary() } returns "test"
        val support = HealthConnectReaderSupport(
            clientProvider = { partial },
            diagnostics = diagnostics,
            rateLimitMessage = { "rate limited" },
            dispatchers = testDispatchers,
        )

        assertThat(ActivitySourceBreakdownHealthReader(support).read(ActivitySourceMetric.STEPS, at(0), at(24)))
            .isNull()
    }

    // Plumbing.

    private fun reader() = ActivitySourceBreakdownHealthReader(support())

    private fun started(operation: String): Long =
        HealthConnectCallCounters.snapshot().counts[operation]?.started?.toLong() ?: 0L

    /** The fake stamps the origin from its package name at insert. */
    private suspend fun insertAs(packageName: String, vararg records: Record) {
        fake.setPackageName(packageName)
        fake.insertRecords(records.toList())
        fake.setPackageName(APP_PACKAGE)
    }

    private fun at(hour: Long): Instant = DAY.atStartOfDay(ZoneId.of("UTC")).toInstant().plusSeconds(hour * 3_600)

    private fun steps(count: Long, start: Instant, end: Instant) = StepsRecord(
        startTime = start,
        startZoneOffset = null,
        endTime = end,
        endZoneOffset = null,
        count = count,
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
            clientProvider = { client },
            diagnostics = diagnostics,
            rateLimitMessage = { "rate limited" },
            dispatchers = testDispatchers,
        )
    }

    private companion object {
        const val APP_PACKAGE = "tech.mmarca.openvitals"
        const val WATCH = "com.example.watch"
        const val PHONE = "com.example.phone"
        val DAY: LocalDate = LocalDate.of(2026, 3, 10)
    }
}
