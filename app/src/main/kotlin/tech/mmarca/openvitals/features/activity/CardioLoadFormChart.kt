package tech.mmarca.openvitals.features.activity

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import tech.mmarca.openvitals.R
import tech.mmarca.openvitals.domain.insights.CardioLoadDiscipline
import tech.mmarca.openvitals.domain.insights.WeeklyDisciplineBar
import tech.mmarca.openvitals.ui.components.ChartTokens
import tech.mmarca.openvitals.ui.components.chartSemantics
import tech.mmarca.openvitals.ui.theme.CaloriesColor
import tech.mmarca.openvitals.ui.theme.DistanceColor
import tech.mmarca.openvitals.ui.theme.HeartColor
import tech.mmarca.openvitals.ui.theme.StepsColor
import tech.mmarca.openvitals.ui.theme.Spacing
import tech.mmarca.openvitals.ui.theme.WeightColor
import tech.mmarca.openvitals.ui.theme.WorkoutColor

private const val BarWidthFraction = 0.6f
private const val ScaleHeadroom = 1.1
private val StackOrder = CardioLoadDiscipline.entries

/**
 * Weekly cardio load stacked by discipline, with the fitness line (solid) and the fatigue line
 * (dashed) of each week's last day. One column per week, oldest first.
 */
@Composable
internal fun CardioLoadFormChart(
    weeks: List<WeeklyDisciplineBar>,
    contentDescription: String,
    modifier: Modifier = Modifier,
) {
    val outline = MaterialTheme.colorScheme.outline
    val scaleMax = remember(weeks) {
        val tallest = weeks.maxOfOrNull { week ->
            maxOf(week.loads.values.sum(), week.fitness, week.fatigue)
        } ?: 0.0
        (tallest * ScaleHeadroom).takeIf { it > 0.0 } ?: 1.0
    }
    Column(modifier = modifier) {
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(ChartTokens.heightLine)
                .chartSemantics(contentDescription),
        ) {
            if (weeks.isEmpty()) return@Canvas
            val slot = size.width / weeks.size
            val barWidth = slot * BarWidthFraction
            fun yOf(value: Double): Float = size.height * (1f - (value / scaleMax).toFloat())
            weeks.forEachIndexed { index, week ->
                val left = slot * index + (slot - barWidth) / 2f
                var bottom = size.height
                StackOrder.forEach { discipline ->
                    val value = week.loads[discipline] ?: 0.0
                    if (value > 0.0) {
                        val height = size.height - yOf(value)
                        drawRect(
                            color = disciplineColor(discipline, outline),
                            topLeft = Offset(left, bottom - height),
                            size = Size(barWidth, height),
                        )
                        bottom -= height
                    }
                }
            }
            val strokeWidth = 2.dp.toPx()
            val fitness = Path()
            val fatigue = Path()
            weeks.forEachIndexed { index, week ->
                val x = slot * index + slot / 2f
                if (index == 0) {
                    fitness.moveTo(x, yOf(week.fitness))
                    fatigue.moveTo(x, yOf(week.fatigue))
                } else {
                    fitness.lineTo(x, yOf(week.fitness))
                    fatigue.lineTo(x, yOf(week.fatigue))
                }
            }
            drawPath(fitness, WorkoutColor, style = Stroke(width = strokeWidth))
            drawPath(
                fatigue,
                HeartColor,
                style = Stroke(
                    width = strokeWidth,
                    pathEffect = PathEffect.dashPathEffect(floatArrayOf(10.dp.toPx(), 6.dp.toPx())),
                ),
            )
        }
        FlowRow(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = Spacing.sm),
            horizontalArrangement = Arrangement.spacedBy(Spacing.md),
            verticalArrangement = Arrangement.spacedBy(Spacing.xs),
        ) {
            StackOrder.forEach { discipline ->
                LegendEntry(disciplineColor(discipline, outline), stringResource(disciplineLabel(discipline)))
            }
            LegendEntry(WorkoutColor, stringResource(R.string.cardio_form_fitness))
            LegendEntry(HeartColor, stringResource(R.string.cardio_form_fatigue), dashed = true)
        }
    }
}

@Composable
private fun LegendEntry(color: Color, label: String, dashed: Boolean = false) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        // The swatch is decoration: the label next to it says everything. A dashed one matches the dashed line.
        if (dashed) {
            Canvas(modifier = Modifier.size(width = 16.dp, height = 10.dp)) {
                drawLine(
                    color = color,
                    start = Offset(0f, size.height / 2f),
                    end = Offset(size.width, size.height / 2f),
                    strokeWidth = 2.dp.toPx(),
                    pathEffect = PathEffect.dashPathEffect(floatArrayOf(4.dp.toPx(), 3.dp.toPx())),
                )
            }
        } else {
            Box(
                modifier = Modifier
                    .size(10.dp)
                    .background(color),
            )
        }
        Spacer(Modifier.width(Spacing.xs))
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

private fun disciplineColor(discipline: CardioLoadDiscipline, outline: Color): Color = when (discipline) {
    CardioLoadDiscipline.RUNNING -> CaloriesColor
    CardioLoadDiscipline.CYCLING -> DistanceColor
    CardioLoadDiscipline.WALKING -> StepsColor
    CardioLoadDiscipline.STRENGTH -> WeightColor
    CardioLoadDiscipline.OTHER -> outline
}

private fun disciplineLabel(discipline: CardioLoadDiscipline): Int = when (discipline) {
    CardioLoadDiscipline.RUNNING -> R.string.cardio_form_discipline_running
    CardioLoadDiscipline.CYCLING -> R.string.cardio_form_discipline_cycling
    CardioLoadDiscipline.WALKING -> R.string.cardio_form_discipline_walking
    CardioLoadDiscipline.STRENGTH -> R.string.cardio_form_discipline_strength
    CardioLoadDiscipline.OTHER -> R.string.cardio_form_discipline_other
}
