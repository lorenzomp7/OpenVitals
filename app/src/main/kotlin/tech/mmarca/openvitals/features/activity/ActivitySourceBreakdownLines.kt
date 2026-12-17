package tech.mmarca.openvitals.features.activity

import tech.mmarca.openvitals.domain.model.ActivitySourceBreakdown

/**
 * The lines the data-confidence card adds for a per-app split: one with every app and its figure
 * and then the total without duplicates, and, only when the apps together wrote more, one with
 * the part dropped as duplicates. The wording and the separator come in as the locale's
 * format strings (`%1$s`, `%2$s`).
 */
internal fun sourceBreakdownLines(
    breakdown: ActivitySourceBreakdown,
    labels: List<String>,
    valueText: (Double) -> String,
    itemFormat: String,
    joinFormat: String,
    totalFormat: String,
    duplicatesFormat: String,
): List<String> {
    val parts = breakdown.perSource.mapIndexed { index, source ->
        itemFormat.format(labels[index], valueText(source.value))
    } + totalFormat.format(valueText(breakdown.dedupedTotal))
    val line = parts.reduce { joined, part -> joinFormat.format(joined, part) }
    val excess = breakdown.duplicateExcess
    return if (excess > 0.0) listOf(line, duplicatesFormat.format(valueText(excess))) else listOf(line)
}
