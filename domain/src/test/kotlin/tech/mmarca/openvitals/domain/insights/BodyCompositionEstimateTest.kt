package tech.mmarca.openvitals.domain.insights

import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import tech.mmarca.openvitals.domain.preferences.BiologicalSex
import tech.mmarca.openvitals.domain.preferences.BodyProfile

class BodyCompositionEstimateTest {
    private val today = LocalDate.of(2026, 12, 2)
    private val profile = BodyProfile(birthYear = 1998, heightCm = 178.0, sex = BiologicalSex.MALE)

    @Test fun `a body fat reading gives lean mass as weight less fat`() {
        val estimate = estimateBodyComposition(69.1, 6.0, profile, today)!!
        assertEquals(64.954, estimate.leanMassKg, 0.001)
        assertEquals(64.954 * 0.05, estimate.boneMassKg, 0.001)
        assertEquals(64.954 * 0.73, estimate.bodyWaterKg, 0.001)
    }

    @Test fun `without body fat the formulas take over`() {
        val estimate = estimateBodyComposition(69.1, null, profile, today)!!
        assertEquals(0.407 * 69.1 + 0.267 * 178.0 - 19.2, estimate.leanMassKg, 0.001)
        assertEquals(2.447 - 0.09516 * 28 + 0.1074 * 178.0 + 0.3362 * 69.1, estimate.bodyWaterKg, 0.001)
    }

    @Test fun `no weight, no estimate`() {
        assertNull(estimateBodyComposition(null, 6.0, profile, today))
    }

    @Test fun `no fat and no sex, no estimate`() {
        assertNull(estimateBodyComposition(69.1, null, profile.copy(sex = null), today))
    }
}
