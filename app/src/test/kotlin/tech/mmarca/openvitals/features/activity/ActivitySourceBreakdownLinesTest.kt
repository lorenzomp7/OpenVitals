package tech.mmarca.openvitals.features.activity

import org.junit.Assert.assertEquals
import org.junit.Test
import tech.mmarca.openvitals.domain.model.ActivitySourceBreakdown
import tech.mmarca.openvitals.domain.model.SourceTotal

/** The lines of the data-confidence card: one with the apps and the total, one for what was dropped. */
class ActivitySourceBreakdownLinesTest {

    private val item = "%1\$s %2\$s"
    private val join = "%1\$s · %2\$s"
    private val total = "total without duplicates %1\$s"
    private val duplicates = "Discarded as duplicates: %1\$s"

    private fun lines(breakdown: ActivitySourceBreakdown, totalFormat: String = total) =
        sourceBreakdownLines(
            breakdown = breakdown,
            labels = breakdown.perSource.map { it.packageName.substringAfterLast('.') },
            valueText = { "%.0f".format(it) },
            itemFormat = item,
            joinFormat = join,
            totalFormat = totalFormat,
            duplicatesFormat = duplicates,
        )

    @Test fun `the apps and the total share one line, and the dropped part is a second`() {
        val result = lines(
            ActivitySourceBreakdown(
                dedupedTotal = 8_600.0,
                perSource = listOf(SourceTotal("com.zepp", 8_412.0), SourceTotal("com.fit", 7_905.0)),
            ),
        )

        assertEquals(
            listOf(
                "zepp 8412 · fit 7905 · total without duplicates 8600",
                "Discarded as duplicates: 7717",
            ),
            result,
        )
    }

    @Test fun `without a dropped part there is one line`() {
        val result = lines(ActivitySourceBreakdown(900.0, listOf(SourceTotal("com.zepp", 900.0))))

        assertEquals(listOf("zepp 900 · total without duplicates 900"), result)
    }

    @Test fun `the total wording is the caller's`() {
        val result = lines(
            ActivitySourceBreakdown(300.0, listOf(SourceTotal("com.zepp", 300.0))),
            totalFormat = "Health Connect total without duplicates %1\$s",
        )

        assertEquals(listOf("zepp 300 · Health Connect total without duplicates 300"), result)
    }
}
