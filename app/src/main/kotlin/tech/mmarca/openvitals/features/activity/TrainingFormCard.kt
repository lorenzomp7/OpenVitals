package tech.mmarca.openvitals.features.activity

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import kotlin.math.roundToInt
import tech.mmarca.openvitals.R
import tech.mmarca.openvitals.core.presentation.DisplayValue
import tech.mmarca.openvitals.core.presentation.UnitFormatter
import tech.mmarca.openvitals.domain.insights.TrainingFormState
import tech.mmarca.openvitals.domain.insights.TrainingFormSummary
import tech.mmarca.openvitals.ui.components.OpenVitalsCard
import tech.mmarca.openvitals.ui.components.OpenVitalsCardHorizontalPadding
import tech.mmarca.openvitals.ui.components.SharedMetricTile
import tech.mmarca.openvitals.ui.theme.Spacing

/** Fitness, fatigue and form of the latest day, and the 13 weeks behind them. */
@Composable
internal fun TrainingFormCard(
    summary: TrainingFormSummary,
    unitFormatter: UnitFormatter,
    modifier: Modifier = Modifier,
) {
    val locale = LocalConfiguration.current.locales[0]
    val fitness = unitFormatter.count(summary.latest.fitness.roundToInt())
    val fatigue = unitFormatter.count(summary.latest.fatigue.roundToInt())
    val latestWeek = remember(summary, locale) {
        val formatter = DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withLocale(locale)
        val week = summary.weeks.last()
        "${formatter.format(week.start)} - ${formatter.format(week.end)}"
    }
    OpenVitalsCard(modifier = modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(OpenVitalsCardHorizontalPadding)) {
            summary.state?.let { state ->
                Text(
                    text = stringResource(trainingFormStateLabel(state)),
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold,
                )
                Spacer(Modifier.height(Spacing.md))
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
            ) {
                SharedMetricTile(
                    title = stringResource(R.string.cardio_form_fitness),
                    value = DisplayValue(fitness, ""),
                    modifier = Modifier.weight(1f),
                )
                SharedMetricTile(
                    title = stringResource(R.string.cardio_form_fatigue),
                    value = DisplayValue(fatigue, ""),
                    modifier = Modifier.weight(1f),
                )
                SharedMetricTile(
                    title = stringResource(R.string.cardio_form_form),
                    value = DisplayValue(unitFormatter.count(summary.latest.form.roundToInt()), ""),
                    modifier = Modifier.weight(1f),
                )
            }
            Spacer(Modifier.height(Spacing.lg))
            CardioLoadFormChart(
                weeks = summary.weeks,
                contentDescription = stringResource(R.string.cardio_form_chart_cd, latestWeek, fitness, fatigue),
            )
            Spacer(Modifier.height(Spacing.md))
            Text(
                text = stringResource(R.string.cardio_form_note),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

private fun trainingFormStateLabel(state: TrainingFormState): Int = when (state) {
    TrainingFormState.LOADING -> R.string.cardio_form_state_loading
    TrainingFormState.RECOVERING -> R.string.cardio_form_state_recovering
    TrainingFormState.FRESH -> R.string.cardio_form_state_fresh
}
