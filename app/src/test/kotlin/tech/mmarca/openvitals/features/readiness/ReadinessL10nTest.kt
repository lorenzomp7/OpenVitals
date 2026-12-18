package tech.mmarca.openvitals.features.readiness

import java.io.File
import java.lang.reflect.Modifier
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import tech.mmarca.openvitals.R
import tech.mmarca.openvitals.TranslationResources
import tech.mmarca.openvitals.domain.insights.HrvStatus
import tech.mmarca.openvitals.domain.insights.HrvStatusInsight
import tech.mmarca.openvitals.domain.insights.IntensityMinutesConfidence
import tech.mmarca.openvitals.domain.insights.IntensityMinutesReadinessInsight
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

    /** Resolves resources from the real strings.xml of [dir], the way the platform formats them. */
    private fun sourceOf(dir: String): ReadinessStringSource {
        val strings = TranslationResources.read(File("src/main/res/$dir"))
        return { id, args ->
            val text = strings.getValue(nameOf(id)).getValue(TranslationResources.PLAIN).replace("\\'", "'")
            String.format(Locale.ROOT, text, *args.toTypedArray())
        }
    }

    private fun intensity(
        status: IntensityMinutesStatus,
        minutes: Int? = 70,
        today: Int? = 20,
    ) = IntensityMinutesReadinessInsight(
        status = status,
        moderateEquivalentMinutes = minutes,
        targetMinutes = 150,
        todayModerateEquivalentMinutes = today,
        progressPercent = 47,
        daysElapsed = 3,
        expectedByNowMinutes = 64,
        confidence = IntensityMinutesConfidence.HIGH,
    )

    @Test
    fun `the HRV line gives the percent without its sign, below and above`() {
        val english = sourceOf("values")

        assertEquals(
            "Below normal · Your 7-night HRV is 12% below your normal, which can point to incomplete recovery.",
            hrvStatusText(insight(HrvStatus.LOW).copy(percentFromBaseline = -12), english),
        )
        assertEquals(
            "Above normal · Your 7-night HRV is 15% above your normal. Higher HRV can be positive when other signals agree.",
            hrvStatusText(insight(HrvStatus.HIGH).copy(percentFromBaseline = 15), english),
        )
        assertEquals(
            "Within normal · Your 7-night HRV is within your normal range.",
            hrvStatusText(insight(HrvStatus.BALANCED), english),
        )
        assertEquals(
            "Needs more HRV · HRV was not available for the last 7 nights.",
            hrvStatusText(insight(HrvStatus.NEEDS_MORE_HRV, current = null), english),
        )
    }

    @Test
    fun `the intensity line puts minutes, target, day and expected minutes in their places`() {
        val english = sourceOf("values")

        assertEquals(
            "On track · 70/150 moderate-equivalent min this week, on pace for day 3. high confidence.",
            intensityMinutesText(intensity(IntensityMinutesStatus.ON_TRACK), english),
        )
        assertEquals(
            "Behind pace · 70/150 moderate-equivalent min this week; expected about 64 by now. high confidence.",
            intensityMinutesText(intensity(IntensityMinutesStatus.BEHIND), english),
        )
        assertEquals(
            "Low · 70/150 moderate-equivalent min this week; add easy aerobic work if recovery allows. high confidence.",
            intensityMinutesText(intensity(IntensityMinutesStatus.LOW), english),
        )
        assertEquals(
            "Needs more data · Intensity minutes need workouts, heart rate, active calories, or activity load history.",
            intensityMinutesText(intensity(IntensityMinutesStatus.NEEDS_MORE_DATA, minutes = null), english),
        )
    }

    @Test
    fun `a met goal says what today added only when it added something`() {
        val english = sourceOf("values")

        assertEquals(
            "Goal met · 160/150 moderate-equivalent min this week; vigorous minutes count double. Today added 20. high confidence.",
            intensityMinutesText(intensity(IntensityMinutesStatus.GOAL_MET, minutes = 160), english),
        )
        assertEquals(
            "Goal met · 160/150 moderate-equivalent min this week; vigorous minutes count double. high confidence.",
            intensityMinutesText(intensity(IntensityMinutesStatus.GOAL_MET, minutes = 160, today = 0), english),
        )
    }

    @Test
    fun `the Italian lines carry the same numbers in the same slots`() {
        val italian = sourceOf("values-it")

        val below = hrvStatusText(insight(HrvStatus.LOW).copy(percentFromBaseline = -12), italian)
        assertTrue(below, below.startsWith("Sotto la norma · ") && "12%" in below && "-12" !in below)

        val behind = intensityMinutesText(intensity(IntensityMinutesStatus.BEHIND), italian)
        assertTrue(behind, behind.startsWith("In ritardo · ") && "70/150" in behind && "64" in behind && "20" !in behind)

        val onTrack = intensityMinutesText(intensity(IntensityMinutesStatus.ON_TRACK), italian)
        assertTrue(onTrack, "70/150" in onTrack && "giorno 3" in onTrack && "64" !in onTrack)
        assertTrue(onTrack, onTrack.endsWith("alta affidabilità."))
    }

    /** The name of a string resource, from the generated R class. */
    private fun nameOf(id: Int): String =
        R.string::class.java.fields
            .filter { Modifier.isStatic(it.modifiers) && it.type == Int::class.javaPrimitiveType }
            .first { it.getInt(null) == id }
            .name
}
