package tech.mmarca.openvitals.features.activity

import java.io.File
import java.time.LocalDate
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import tech.mmarca.openvitals.domain.insights.CardioLoadDiscipline
import tech.mmarca.openvitals.domain.insights.DisciplineLoadDay
import tech.mmarca.openvitals.util.MainDispatcherRule

class CardioLoadHistoryStoreTest {
    @get:Rule
    val folder = TemporaryFolder()

    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private val days = listOf(
        DisciplineLoadDay(LocalDate.of(2026, 6, 1), mapOf(CardioLoadDiscipline.RUNNING to 31.5)),
        DisciplineLoadDay(LocalDate.of(2026, 6, 2), emptyMap()),
    )

    private fun file() = File(folder.root, "cardio_load_history/daily.txt")

    private fun store() = CardioLoadHistoryStore(file(), mainDispatcherRule.dispatcherProvider)

    @Test
    fun `what is written reads back`() = runTest {
        val store = store()

        store.write("fingerprint", days)

        assertEquals(days, store.read("fingerprint"))
    }

    @Test
    fun `a second write replaces the first`() = runTest {
        val store = store()
        store.write("fingerprint", days)

        store.write("fingerprint", days.take(1))

        assertEquals(days.take(1), store.read("fingerprint"))
    }

    @Test
    fun `another fingerprint reads as nothing`() = runTest {
        val store = store()
        store.write("fingerprint", days)

        assertNull(store.read("another"))
    }

    @Test
    fun `no file reads as nothing`() = runTest {
        assertNull(store().read("fingerprint"))
    }

    @Test
    fun `a corrupt file reads as nothing`() = runTest {
        file().parentFile!!.mkdirs()
        file().writeText("not a history at all\n\u0000\u0001")

        assertNull(store().read("fingerprint"))
    }
}
