package tech.mmarca.openvitals.features.activity

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import kotlin.math.roundToInt
import tech.mmarca.openvitals.R
import tech.mmarca.openvitals.core.presentation.UnitFormatter
import tech.mmarca.openvitals.domain.insights.TrainingLoadStatus
import tech.mmarca.openvitals.domain.insights.WeeklyLoadTarget
import tech.mmarca.openvitals.ui.components.OpenVitalsCard
import tech.mmarca.openvitals.ui.components.OpenVitalsCardHorizontalPadding
import tech.mmarca.openvitals.ui.theme.Spacing

/** The last seven days' load against the 28-day weekly average, with the range to stay in. */
@Composable
internal fun TrainingStatusCard(
    target: WeeklyLoadTarget,
    unitFormatter: UnitFormatter,
    modifier: Modifier = Modifier,
) {
    OpenVitalsCard(modifier = modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(OpenVitalsCardHorizontalPadding)) {
            val status = target.status
            val ratio = target.ratio
            val min = target.recommendedMin
            val max = target.recommendedMax
            if (status == null || ratio == null || min == null || max == null) {
                Text(
                    text = stringResource(R.string.cardio_load_status_insufficient, target.daysWithData),
                    style = MaterialTheme.typography.bodyMedium,
                )
            } else {
                Text(
                    text = stringResource(trainingLoadStatusLabel(status)),
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold,
                )
                Spacer(Modifier.height(Spacing.sm))
                Text(
                    text = stringResource(
                        R.string.cardio_load_status_numbers,
                        unitFormatter.count(target.lastSevenDaysLoad.roundToInt()),
                        unitFormatter.count(target.weeklyAverageLoad.roundToInt()),
                        unitFormatter.decimal(ratio, 2),
                    ),
                    style = MaterialTheme.typography.bodyMedium,
                )
                Text(
                    text = stringResource(
                        R.string.cardio_load_status_range,
                        unitFormatter.count(min.roundToInt()),
                        unitFormatter.count(max.roundToInt()),
                    ),
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
            Spacer(Modifier.height(Spacing.md))
            Text(
                text = stringResource(R.string.cardio_load_status_note),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

private fun trainingLoadStatusLabel(status: TrainingLoadStatus): Int = when (status) {
    TrainingLoadStatus.UNDERTRAINING -> R.string.cardio_load_status_undertraining
    TrainingLoadStatus.MAINTAINING -> R.string.cardio_load_status_maintaining
    TrainingLoadStatus.IMPROVING -> R.string.cardio_load_status_improving
    TrainingLoadStatus.OVERREACHING_RISK -> R.string.cardio_load_status_overreaching
}
