package tech.mmarca.openvitals.features.dashboard.components

import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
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
    val measurer = rememberTextMeasurer()
    BoxWithConstraints(modifier) {
        val width = constraints.maxWidth
        val size = remember(text, style, width, minSize) {
            var candidate = style.fontSize.value
            var fitting: TextUnit? = null
            while (candidate >= minSize.value) {
                val measured = measurer.measure(text, style.copy(fontSize = candidate.sp), softWrap = false, maxLines = 1)
                if (measured.size.width <= width - SparePx) {
                    fitting = candidate.sp
                    break
                }
                candidate -= StepSp
            }
            fitting
        }
        if (size != null) {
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

private const val StepSp = 0.5f
private const val SparePx = 2
