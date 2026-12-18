package tech.mmarca.openvitals.domain.insights

import java.time.LocalDate
import java.time.format.DateTimeParseException

/**
 * The text form of the cached daily cardio load by discipline: a header with the format version,
 * a fingerprint line, then one `date;running;cycling;walking;strength;other` row per day.
 * Numbers use `Double.toString`, never a locale. A text that does not match in version, fingerprint
 * or any row decodes to null, and the caller reads the days again.
 */
object CardioLoadHistoryCodec {
    const val FormatVersion = 1

    private const val Header = "openvitals-cardio-load-history"
    private const val FingerprintPrefix = "fingerprint="
    private const val Separator = ";"
    private val columns = CardioLoadDiscipline.entries

    fun encode(fingerprint: String, days: List<DisciplineLoadDay>): String = buildString {
        append(Header).append(' ').append(FormatVersion).append('\n')
        append(FingerprintPrefix).append(fingerprint).append('\n')
        days.forEach { day ->
            append(day.date)
            columns.forEach { discipline ->
                append(Separator).append((day.loads[discipline] ?: 0.0).toString())
            }
            append('\n')
        }
    }

    fun decode(text: String, expectedFingerprint: String): List<DisciplineLoadDay>? {
        val lines = text.split('\n').dropLastWhile { it.isEmpty() }
        if (lines.size < 2) return null
        if (lines[0] != "$Header $FormatVersion") return null
        if (lines[1] != FingerprintPrefix + expectedFingerprint) return null
        return lines.drop(2).map { line -> decodeRow(line) ?: return null }
    }

    private fun decodeRow(line: String): DisciplineLoadDay? {
        val parts = line.split(Separator)
        if (parts.size != columns.size + 1) return null
        val date = try {
            LocalDate.parse(parts[0])
        } catch (_: DateTimeParseException) {
            return null
        }
        val loads = mutableMapOf<CardioLoadDiscipline, Double>()
        columns.forEachIndexed { index, discipline ->
            val value = parts[index + 1].toDoubleOrNull()?.takeIf { it.isFinite() && it >= 0.0 } ?: return null
            if (value > 0.0) loads[discipline] = value
        }
        return DisciplineLoadDay(date, loads)
    }
}
