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
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertFalse
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import tech.mmarca.openvitals.data.repository.contract.ActivityRepository
import tech.mmarca.openvitals.data.repository.contract.HeartRepository
import tech.mmarca.openvitals.domain.insights.CardioLoadDiscipline
import tech.mmarca.openvitals.domain.insights.DisciplineLoadDay
import tech.mmarca.openvitals.domain.preferences.BiologicalSex
import tech.mmarca.openvitals.domain.preferences.BodyProfile
import tech.mmarca.openvitals.healthconnect.HealthConnectManager
import tech.mmarca.openvitals.util.MainDispatcherRule

class CardioLoadHistoryLoaderTest {
    @get:Rule
    val folder = TemporaryFolder()

    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    // The loader reads only for a range that ends today.
    private val end = LocalDate.now(ZoneId.systemDefault())
    private val freshStart = end.minusDays(29)
    private val rangeStart = end.minusDays(89)
    private val profile = BodyProfile()

    private val activityRepository = mockk<ActivityRepository>()
    private val heartRepository = mockk<HeartRepository>()
    private val healthConnectManager = mockk<HealthConnectManager>()
    private val file by lazy { File(folder.root, "cardio_load_history/daily.txt") }
    private val store by lazy { CardioLoadHistoryStore(file, mainDispatcherRule.dispatcherProvider) }
    private val loader by lazy {
        CardioLoadHistoryLoader(activityRepository, heartRepository, store, healthConnectManager, mainDispatcherRule.dispatcherProvider)
    }

    private val fingerprint: String
        get() = cardioLoadHistoryFingerprint(profile, ZoneId.systemDefault())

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

        assertEquals(60, result!!.size)
        coVerify(exactly = 0) { heartRepository.loadHeartRateSamples(any<LocalDate>(), any<LocalDate>()) }
        coVerify(exactly = 0) { activityRepository.loadWorkouts(any(), any()) }
    }

    @Test
    fun `missing days are read from the first one and saved`() = runTest {
        store.write(fingerprint, daysFrom(rangeStart, 40))
        val firstMissing = rangeStart.plusDays(40)

        val result = loader.olderDays(end, freshStart, profile)

        assertEquals(60, result!!.size)
        assertEquals(rangeStart, result.first().date)
        assertEquals(freshStart.minusDays(1), result.last().date)
        // The days already kept keep their numbers.
        assertEquals(10.0, result.first().total, 1e-9)
        coVerify { heartRepository.loadHeartRateSamples(firstMissing, firstMissing.plusDays(14)) }
        coVerify(exactly = 0) { heartRepository.loadHeartRateSamples(rangeStart, any<LocalDate>()) }
        assertEquals(60, store.read(fingerprint)!!.size)
    }

    @Test
    fun `without a read of other apps' data the answer is null and nothing is read or written`() = runTest {
        coEvery { healthConnectManager.readsOtherAppsDataNow() } returns false

        val result = loader.olderDays(end, freshStart, profile)

        assertNull(result)
        coVerify(exactly = 0) { heartRepository.loadHeartRateSamples(any<LocalDate>(), any<LocalDate>()) }
        assertFalse(file.exists())
    }

    @Test
    fun `a failed read answers null and leaves the cache as it was`() = runTest {
        store.write(fingerprint, daysFrom(rangeStart, 40))
        val before = file.readText()
        coEvery {
            heartRepository.loadHeartRateSamples(any<LocalDate>(), any<LocalDate>())
        } throws IllegalStateException("refused")

        val result = loader.olderDays(end, freshStart, profile)

        assertNull(result)
        assertEquals(before, file.readText())
    }

    @Test
    fun `a failed read with an empty cache writes nothing`() = runTest {
        coEvery {
            heartRepository.loadHeartRateSamples(any<LocalDate>(), any<LocalDate>())
        } throws IllegalStateException("refused")

        val result = loader.olderDays(end, freshStart, profile)

        assertNull(result)
        assertFalse(file.exists())
    }

    @Test
    fun `a cache of another fingerprint is not used and the days are read again`() = runTest {
        store.write("another zone|ffff", daysFrom(rangeStart, 60))

        val result = loader.olderDays(end, freshStart, profile)

        assertEquals(60, result!!.size)
        coVerify { heartRepository.loadHeartRateSamples(rangeStart, rangeStart.plusDays(14)) }
        assertEquals(60, store.read(fingerprint)!!.size)
    }

    @Test
    fun `without heart rate access the answer is null and nothing is read or written`() = runTest {
        coEvery { heartRepository.hasHeartRateReadAccess() } returns false
        store.write(fingerprint, daysFrom(rangeStart, 40))
        val before = file.readText()

        val result = loader.olderDays(end, freshStart, profile)

        assertNull(result)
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
    fun `a fresh range shorter than the history window has no older days to answer`() = runTest {
        val result = loader.olderDays(end, rangeStart, profile)

        assertNull(result)
        coVerify(exactly = 0) { heartRepository.loadHeartRateSamples(any<LocalDate>(), any<LocalDate>()) }
    }

    @Test
    fun `a past day with a covered cache is answered without reading`() = runTest {
        val pastEnd = end.minusDays(5)
        val pastStart = pastEnd.minusDays(89)
        store.write(fingerprint, daysFrom(pastStart, 60))

        val result = loader.olderDays(pastEnd, pastEnd.minusDays(29), profile)

        assertEquals(60, result!!.size)
        coVerify(exactly = 0) { heartRepository.loadHeartRateSamples(any<LocalDate>(), any<LocalDate>()) }
    }

    @Test
    fun `a past day with a partial cache answers null and neither reads nor writes`() = runTest {
        val pastEnd = end.minusDays(5)
        val pastStart = pastEnd.minusDays(89)
        store.write(fingerprint, daysFrom(pastStart, 40))
        val before = file.readText()

        val result = loader.olderDays(pastEnd, pastEnd.minusDays(29), profile)

        assertNull(result)
        coVerify(exactly = 0) { heartRepository.loadHeartRateSamples(any<LocalDate>(), any<LocalDate>()) }
        coVerify(exactly = 0) { healthConnectManager.readsOtherAppsDataNow() }
        assertEquals(before, file.readText())
    }

    @Test
    fun `a block of fifteen days already in the cache is not read`() = runTest {
        // The first fifteen days are missing, the next fifteen cached, the last thirty missing.
        store.write(fingerprint, daysFrom(rangeStart.plusDays(15), 15))

        val result = loader.olderDays(end, freshStart, profile)

        assertEquals(60, result!!.size)
        coVerify(exactly = 3) { heartRepository.loadHeartRateSamples(any<LocalDate>(), any<LocalDate>()) }
        coVerify(exactly = 0) { heartRepository.loadHeartRateSamples(rangeStart.plusDays(15), any<LocalDate>()) }
        coVerify { heartRepository.loadHeartRateSamples(rangeStart.plusDays(30), rangeStart.plusDays(44)) }
    }

    @Test
    fun `a write keeps the cached days outside the range up to the last hundred and twenty`() = runTest {
        // end - 139 .. end - 90: twenty days past the limit, thirty kept before the range, forty cached inside it.
        store.write(fingerprint, daysFrom(end.minusDays(139), 50) + daysFrom(rangeStart, 40))

        val result = loader.olderDays(end, freshStart, profile)

        assertEquals(60, result!!.size)
        assertEquals(rangeStart, result.first().date)
        val written = store.read(fingerprint)!!
        assertEquals(90, written.size)
        assertEquals(end.minusDays(119), written.first().date)
        assertEquals(freshStart.minusDays(1), written.last().date)
    }

    @Test
    fun `the fingerprint ignores weight, height and resting heart rate and follows sex`() {
        val zone = ZoneId.of("Europe/Rome")
        val base = BodyProfile(weightKg = 70.0, heightCm = 175.0, sex = BiologicalSex.MALE)

        assertEquals(
            cardioLoadHistoryFingerprint(base, zone),
            cardioLoadHistoryFingerprint(base.copy(weightKg = 82.0, heightCm = 180.0), zone),
        )
        assertEquals(
            cardioLoadHistoryFingerprint(base, zone),
            cardioLoadHistoryFingerprint(base.copy(restingHeartRateBpm = 48), zone),
        )
        assertNotEquals(
            cardioLoadHistoryFingerprint(base, zone),
            cardioLoadHistoryFingerprint(base.copy(sex = BiologicalSex.FEMALE), zone),
        )
        assertNotEquals(
            cardioLoadHistoryFingerprint(base, zone),
            cardioLoadHistoryFingerprint(base.copy(maxHeartRateBpm = 190), zone),
        )
        assertNotEquals(
            cardioLoadHistoryFingerprint(base, zone),
            cardioLoadHistoryFingerprint(base, ZoneId.of("Asia/Tokyo")),
        )
    }
}
