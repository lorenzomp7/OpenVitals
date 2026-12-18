package tech.mmarca.openvitals.features.activity

import android.util.Log
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkStatic
import io.mockk.unmockkStatic
import java.io.File
import java.time.LocalDate
import java.time.ZoneId
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import tech.mmarca.openvitals.data.repository.contract.ActivityRepository
import tech.mmarca.openvitals.data.repository.contract.HeartRepository
import tech.mmarca.openvitals.domain.insights.CardioLoadDiscipline
import tech.mmarca.openvitals.domain.insights.DisciplineLoadDay
import tech.mmarca.openvitals.domain.preferences.BodyProfile
import tech.mmarca.openvitals.healthconnect.HealthConnectManager
import tech.mmarca.openvitals.util.MainDispatcherRule

class CardioLoadHistoryLoaderTest {
    @get:Rule
    val folder = TemporaryFolder()

    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private val end = LocalDate.of(2026, 8, 31)
    private val freshStart = end.minusDays(29)
    private val rangeStart = end.minusDays(89)
    private val profile = BodyProfile()

    private val activityRepository = mockk<ActivityRepository>()
    private val heartRepository = mockk<HeartRepository>()
    private val healthConnectManager = mockk<HealthConnectManager>()
    private val file by lazy { File(folder.root, "cardio_load_history/daily.txt") }
    private val store by lazy { CardioLoadHistoryStore(file, mainDispatcherRule.dispatcherProvider) }
    private val loader by lazy {
        CardioLoadHistoryLoader(activityRepository, heartRepository, store, healthConnectManager)
    }

    private val fingerprint: String
        get() = "${ZoneId.systemDefault().id}|${Integer.toHexString(profile.signature(end).hashCode())}"

    @Before
    fun setUp() {
        mockkStatic(Log::class)
        every { Log.w(any(), any<String>()) } returns 0
        coEvery { healthConnectManager.readsOtherAppsDataNow() } returns true
        coEvery { heartRepository.hasHeartRateReadAccess() } returns true
        coEvery { heartRepository.loadDailyRestingHR(any(), any()) } returns emptyList()
        coEvery { heartRepository.loadMaxHeartRate(any(), any()) } returns null
        coEvery { heartRepository.loadHeartRateSamples(any<LocalDate>(), any<LocalDate>()) } returns emptyList()
        coEvery { activityRepository.loadDailySteps(any(), any()) } returns emptyList()
        coEvery { activityRepository.loadWorkouts(any(), any()) } returns emptyList()
    }

    @After
    fun tearDown() {
        unmockkStatic(Log::class)
    }

    private fun daysFrom(first: LocalDate, count: Int) = (0 until count).map {
        DisciplineLoadDay(first.plusDays(it.toLong()), mapOf(CardioLoadDiscipline.RUNNING to 10.0))
    }

    @Test
    fun `a covered range is answered from the cache without reading`() = runTest {
        store.write(fingerprint, daysFrom(rangeStart, 60))

        val result = loader.olderDays(end, freshStart, profile)

        assertEquals(60, result.size)
        coVerify(exactly = 0) { heartRepository.loadHeartRateSamples(any<LocalDate>(), any<LocalDate>()) }
        coVerify(exactly = 0) { activityRepository.loadWorkouts(any(), any()) }
    }

    @Test
    fun `missing days are read from the first one and saved`() = runTest {
        store.write(fingerprint, daysFrom(rangeStart, 40))
        val firstMissing = rangeStart.plusDays(40)

        val result = loader.olderDays(end, freshStart, profile)

        assertEquals(60, result.size)
        assertEquals(rangeStart, result.first().date)
        assertEquals(freshStart.minusDays(1), result.last().date)
        // The days already kept keep their numbers.
        assertEquals(10.0, result.first().total, 1e-9)
        coVerify { heartRepository.loadHeartRateSamples(firstMissing, firstMissing.plusDays(14)) }
        coVerify(exactly = 0) { heartRepository.loadHeartRateSamples(rangeStart, any<LocalDate>()) }
        assertEquals(60, store.read(fingerprint)!!.size)
    }

    @Test
    fun `without a read of other apps' data nothing is read or written`() = runTest {
        coEvery { healthConnectManager.readsOtherAppsDataNow() } returns false

        val result = loader.olderDays(end, freshStart, profile)

        assertTrue(result.isEmpty())
        coVerify(exactly = 0) { heartRepository.loadHeartRateSamples(any<LocalDate>(), any<LocalDate>()) }
        assertFalse(file.exists())
    }

    @Test
    fun `a failed read leaves the cache as it was`() = runTest {
        store.write(fingerprint, daysFrom(rangeStart, 40))
        val before = file.readText()
        coEvery {
            heartRepository.loadHeartRateSamples(any<LocalDate>(), any<LocalDate>())
        } throws IllegalStateException("refused")

        val result = loader.olderDays(end, freshStart, profile)

        assertEquals(40, result.size)
        assertEquals(before, file.readText())
    }

    @Test
    fun `a failed read with an empty cache writes nothing`() = runTest {
        coEvery {
            heartRepository.loadHeartRateSamples(any<LocalDate>(), any<LocalDate>())
        } throws IllegalStateException("refused")

        val result = loader.olderDays(end, freshStart, profile)

        assertTrue(result.isEmpty())
        assertFalse(file.exists())
    }

    @Test
    fun `a cache of another fingerprint is not used and the days are read again`() = runTest {
        store.write("another zone|ffff", daysFrom(rangeStart, 60))

        val result = loader.olderDays(end, freshStart, profile)

        assertEquals(60, result.size)
        coVerify { heartRepository.loadHeartRateSamples(rangeStart, rangeStart.plusDays(14)) }
        assertEquals(60, store.read(fingerprint)!!.size)
    }

    @Test
    fun `without heart rate access nothing is read or written`() = runTest {
        coEvery { heartRepository.hasHeartRateReadAccess() } returns false
        store.write(fingerprint, daysFrom(rangeStart, 40))
        val before = file.readText()

        val result = loader.olderDays(end, freshStart, profile)

        assertEquals(40, result.size)
        coVerify(exactly = 0) { activityRepository.loadWorkouts(any(), any()) }
        assertEquals(before, file.readText())
    }

    @Test
    fun `a freshly read range is read in blocks of fifteen days`() = runTest {
        loader.olderDays(end, freshStart, profile)

        coVerify(exactly = 4) { heartRepository.loadHeartRateSamples(any<LocalDate>(), any<LocalDate>()) }
        coVerify(exactly = 1) { heartRepository.loadDailyRestingHR(any(), any()) }
    }

    @Test
    fun `a fresh range shorter than the history window has no older days`() = runTest {
        val result = loader.olderDays(end, rangeStart, profile)

        assertTrue(result.isEmpty())
        coVerify(exactly = 0) { heartRepository.loadHeartRateSamples(any<LocalDate>(), any<LocalDate>()) }
    }
}
