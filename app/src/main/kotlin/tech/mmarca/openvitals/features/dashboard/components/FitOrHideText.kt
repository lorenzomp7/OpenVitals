package tech.mmarca.openvitals.features.dashboard.components

import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.sp
import tech.mmarca.openvitals.features.dashboard.ToggleTextFloor

/**
 * One line of a toggle, at the largest size up to [style]'s that fits the width, never below
 * [minSize]. A line that does not fit even then is not drawn: a toggle's line never wraps,
 * is never cut and never ends in an ellipsis.
 */
@Composable
internal fun FitOrHideText(
    text: String,
    style: TextStyle,
    color: Color,
    modifier: Modifier = Modifier,
    minSize: TextUnit = ToggleTextFloor,
    textAlign: TextAlign? = null,
) {
    FitOrHideLines(listOf(text), count = 1, style = style, color = color, modifier = modifier, minSize = minSize, textAlign = textAlign)
}

/**
 * Up to [count] lines of a toggle, one under the other, taken in order from [candidates]:
 * each at the largest size up to [style]'s that fits the width. A candidate that does not fit
 * at [minSize] is skipped and the next one takes its place, so the toggle shows as many
 * lines as it was set to whenever enough of them fit.
 */
@Composable
internal fun FitOrHideLines(
    candidates: List<String>,
    count: Int,
    style: TextStyle,
    color: Color,
    modifier: Modifier = Modifier,
    minSize: TextUnit = ToggleTextFloor,
    textAlign: TextAlign? = null,
) {
    if (count <= 0 || candidates.isEmpty()) return
    val measurer = rememberTextMeasurer()
    BoxWithConstraints(modifier) {
        val width = constraints.maxWidth
        val lines = remember(candidates, count, style, width, minSize) {
            pickFittingLines(candidates, count) { fittingSize(measurer, it, style, width, minSize) }
        }
        Column {
            lines.forEach { (text, size) ->
                Text(
                    text = text,
                    style = style.copy(fontSize = size),
                    color = color,
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Clip,
                    textAlign = textAlign,
                )
            }
        }
    }
}

/** The first [count] of [candidates] that [fit] gives a size, each with its size, in order. */
internal fun <T : Any> pickFittingLines(candidates: List<String>, count: Int, fit: (String) -> T?): List<Pair<String, T>> =
    candidates.asSequence()
        .filter { it.isNotBlank() }
        .mapNotNull { text -> fit(text)?.let { text to it } }
        .take(count.coerceAtLeast(0))
        .toList()

/** The largest size, in half-sp steps from [style]'s down to [minSize], at which [text] fits [width]; null if none. */
private fun fittingSize(measurer: TextMeasurer, text: String, style: TextStyle, width: Int, minSize: TextUnit): TextUnit? {
    var candidate = style.fontSize.value
    while (candidate >= minSize.value) {
        val measured = measurer.measure(text, style.copy(fontSize = candidate.sp), softWrap = false, maxLines = 1)
        if (measured.size.width <= width - SparePx) return candidate.sp
        candidate -= StepSp
    }
    return null
}

private const val StepSp = 0.5f
private const val SparePx = 2
