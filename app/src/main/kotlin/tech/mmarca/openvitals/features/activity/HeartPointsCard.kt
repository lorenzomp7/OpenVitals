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
import androidx.compose.ui.text.style.TextAlign
import java.time.format.TextStyle
import kotlin.math.roundToInt
import tech.mmarca.openvitals.R
import tech.mmarca.openvitals.core.presentation.UnitFormatter
import tech.mmarca.openvitals.domain.insights.HeartPointsWeek
import tech.mmarca.openvitals.ui.components.OpenVitalsCard
import tech.mmarca.openvitals.ui.components.OpenVitalsCardHorizontalPadding
import tech.mmarca.openvitals.ui.theme.Spacing

/** The last seven days' heart points against the goal, with what expires and what the next days hold. */
@Composable
internal fun HeartPointsCard(
    week: HeartPointsWeek?,
    unitFormatter: UnitFormatter,
    modifier: Modifier = Modifier,
) {
    OpenVitalsCard(modifier = modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(OpenVitalsCardHorizontalPadding)) {
            if (week == null) {
                Text(
                    text = stringResource(R.string.cardio_heart_points_insufficient),
                    style = MaterialTheme.typography.bodyMedium,
                )
            } else {
                HeartPointsWeekContent(week, unitFormatter)
            }
            Spacer(Modifier.height(Spacing.md))
            Text(
                text = stringResource(R.string.cardio_heart_points_note),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun HeartPointsWeekContent(week: HeartPointsWeek, unitFormatter: UnitFormatter) {
    val locale = LocalConfiguration.current.locales[0]
    val projection = remember(week, locale) {
        week.projection.map { it.date.dayOfWeek.getDisplayName(TextStyle.SHORT, locale) to it.total.roundToInt() }
    }
    Text(
        text = stringResource(
            R.string.cardio_heart_points_total,
            week.total.roundToInt(),
            week.goal.roundToInt(),
        ),
        style = MaterialTheme.typography.headlineLarge,
        fontWeight = FontWeight.Bold,
    )
    Spacer(Modifier.height(Spacing.sm))
    Text(
        text = stringResource(R.string.cardio_heart_points_expiring, week.expiringTomorrow.roundToInt()),
        style = MaterialTheme.typography.bodyMedium,
    )
    Text(
        text = if (week.remainingToGoalToday <= 0.0) {
            stringResource(R.string.cardio_heart_points_goal_reached)
        } else {
            stringResource(R.string.cardio_heart_points_remaining, week.remainingToGoalToday.roundToInt())
        },
        style = MaterialTheme.typography.bodyMedium,
    )
    Spacer(Modifier.height(Spacing.md))
    Text(
        text = stringResource(R.string.cardio_heart_points_projection),
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    Spacer(Modifier.height(Spacing.sm))
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(Spacing.xs),
    ) {
        projection.forEach { (label, total) ->
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth(),
                )
                Text(
                    text = unitFormatter.count(total),
                    style = MaterialTheme.typography.bodySmall,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }
}
