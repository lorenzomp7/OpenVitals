package tech.mmarca.openvitals.domain.insights

import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class CardioLoadHistoryCodecTest {
    private val days = listOf(
        DisciplineLoadDay(
            LocalDate.of(2026, 6, 1),
            mapOf(CardioLoadDiscipline.RUNNING to 41.25, CardioLoadDiscipline.OTHER to 3.5),
        ),
        DisciplineLoadDay(LocalDate.of(2026, 6, 2), emptyMap()),
        DisciplineLoadDay(
            LocalDate.of(2026, 6, 3),
            mapOf(
                CardioLoadDiscipline.CYCLING to 12.125,
                CardioLoadDiscipline.WALKING to 0.0625,
                CardioLoadDiscipline.STRENGTH to 20.0,
            ),
        ),
    )

    @Test
    fun `a history survives the round trip`() {
        val text = CardioLoadHistoryCodec.encode("Europe/Rome|abc", days)

        assertEquals(days, CardioLoadHistoryCodec.decode(text, "Europe/Rome|abc"))
    }

    @Test
    fun `another fingerprint is not this history`() {
        val text = CardioLoadHistoryCodec.encode("one", days)

        assertNull(CardioLoadHistoryCodec.decode(text, "two"))
    }

    @Test
    fun `another format version is not read`() {
        val text = CardioLoadHistoryCodec.encode("one", days)
            .replaceFirst("openvitals-cardio-load-history 1", "openvitals-cardio-load-history 2")

        assertNull(CardioLoadHistoryCodec.decode(text, "one"))
    }

    @Test
    fun `a malformed row spoils the whole text`() {
        val text = CardioLoadHistoryCodec.encode("one", days) + "2026-06-04;1.0;2.0\n"
        val notANumber = CardioLoadHistoryCodec.encode("one", days) + "2026-06-04;a;0;0;0;0\n"
        val notADate = CardioLoadHistoryCodec.encode("one", days) + "yesterday;0;0;0;0;0\n"

        assertNull(CardioLoadHistoryCodec.decode(text, "one"))
        assertNull(CardioLoadHistoryCodec.decode(notANumber, "one"))
        assertNull(CardioLoadHistoryCodec.decode(notADate, "one"))
    }

    @Test
    fun `empty text is not a history`() {
        assertNull(CardioLoadHistoryCodec.decode("", "one"))
    }
}
