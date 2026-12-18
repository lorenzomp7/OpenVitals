package tech.mmarca.openvitals.features.readiness

import java.io.File
import java.lang.reflect.Modifier
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import tech.mmarca.openvitals.R
import tech.mmarca.openvitals.TranslationResources
import tech.mmarca.openvitals.domain.insights.HrvStatus
import tech.mmarca.openvitals.domain.insights.HrvStatusInsight
import tech.mmarca.openvitals.domain.insights.IntensityMinutesConfidence
import tech.mmarca.openvitals.domain.insights.IntensityMinutesStatus

/**
 * The HRV status and intensity-minutes rows of the readiness panel: every value maps to its own string
 * resource, and that resource exists in every locale, translated in Italian.
 */
class ReadinessL10nTest {

    private fun insight(status: HrvStatus, current: Double? = 50.0) = HrvStatusInsight(
        status = status,
        currentRmssdMs = current,
        baselineRmssdMs = 50.0,
        percentFromBaseline = 10,
    )

    @Test
    fun `every HRV status has a distinct label`() {
        val labels = HrvStatus.entries.associateWith { hrvStatusLabelRes(it) }

        labels.forEach { (status, id) -> assertNotEquals("$status has no label", 0, id) }
        assertEquals("labels collide: $labels", labels.size, labels.values.toSet().size)
    }

    @Test
    fun `every HRV status has a detail, and the two ways to need more data differ`() {
        val details = HrvStatus.entries.associateWith { hrvStatusDetailRes(insight(it)) }

        details.forEach { (status, id) -> assertNotEquals("$status has no detail", 0, id) }
        assertEquals("details collide: $details", details.size, details.values.toSet().size)
        // No reading in the last 7 nights is not the same as too short a history.
        assertNotEquals(
            hrvStatusDetailRes(insight(HrvStatus.NEEDS_MORE_HRV, current = null)),
            hrvStatusDetailRes(insight(HrvStatus.NEEDS_MORE_HRV, current = 50.0)),
        )
    }

    @Test
    fun `every intensity status has a distinct label and a distinct detail`() {
        val labels = IntensityMinutesStatus.entries.associateWith { intensityStatusLabelRes(it) }
        val details = IntensityMinutesStatus.entries.associateWith { intensityDetailRes(it) }

        (labels + details).forEach { (status, id) -> assertNotEquals("$status has no resource", 0, id) }
        assertEquals("labels collide: $labels", labels.size, labels.values.toSet().size)
        assertEquals("details collide: $details", details.size, details.values.toSet().size)
    }

    @Test
    fun `every intensity confidence has a distinct label`() {
        val ids = IntensityMinutesConfidence.entries.associateWith { intensityConfidenceRes(it) }

        ids.forEach { (confidence, id) -> assertNotEquals("$confidence has no label", 0, id) }
        assertEquals("confidences collide: $ids", ids.size, ids.values.toSet().size)
    }

    @Test
    fun `every resource the two rows use exists in every locale and reads differently in Italian`() {
        val ids = buildSet {
            HrvStatus.entries.forEach {
                add(hrvStatusLabelRes(it))
                add(hrvStatusDetailRes(insight(it)))
            }
            add(hrvStatusDetailRes(insight(HrvStatus.NEEDS_MORE_HRV, current = null)))
            IntensityMinutesStatus.entries.forEach {
                add(intensityStatusLabelRes(it))
                add(intensityDetailRes(it))
            }
            IntensityMinutesConfidence.entries.forEach { add(intensityConfidenceRes(it)) }
            add(R.string.readiness_intensity_today_added)
        }
        // Only punctuation and placeholders: it reads the same in every language, so it is not held to differ.
        val names = ids.map { nameOf(it) } + nameOf(R.string.readiness_intensity_with_confidence)
        val base = TranslationResources.read(TranslationResources.baseDirectory)
        val locales = TranslationResources.localeDirectories().filter { it.name != "values" }

        names.forEach { name ->
            assertTrue("$name is missing from values/strings.xml", name in base)
        }
        locales.forEach { dir ->
            val strings = TranslationResources.read(dir)
            val missing = names.filter { it !in strings }
            assertTrue("${dir.name} lacks $missing", missing.isEmpty())
        }
        val italian = TranslationResources.read(File("src/main/res/values-it"))
        (names - nameOf(R.string.readiness_intensity_with_confidence)).forEach { name ->
            assertNotEquals(
                "$name reads like the English in values-it",
                base.getValue(name).getValue(TranslationResources.PLAIN),
                italian.getValue(name).getValue(TranslationResources.PLAIN),
            )
        }
    }

    /** The name of a string resource, from the generated R class. */
    private fun nameOf(id: Int): String =
        R.string::class.java.fields
            .filter { Modifier.isStatic(it.modifiers) && it.type == Int::class.javaPrimitiveType }
            .first { it.getInt(null) == id }
            .name
}
