package tech.mmarca.openvitals.ui.components

import androidx.compose.animation.core.CubicBezierEasing

/**
 * The opening greeting comes and goes the way the toggle's wave comes in: drawn out from the
 * centre, widening and rising together on the same smooth start and M3 emphasized easing. It
 * leaves on the same motion played backwards. The pill is empty until it comes, and the wave
 * makes its one entrance only once it has gone ([wavesAfterGreeting]).
 *
 * [scaleX] and [scaleY] grow the lettering about its centre, [alpha] is its opacity and
 * [presence] how much of the pill the greeting holds: the wave shows through by `1 - presence`.
 */
internal data class GreetingWaveFrame(
    val scaleX: Float,
    val scaleY: Float,
    val alpha: Float,
    val presence: Float,
)

internal const val GreetingInStart = 0.1f
internal const val GreetingInEnd = 1.5f
internal const val GreetingOutStart = 2.6f
internal const val GreetingOutEnd = 3.5f

/** The greeting at [seconds] after it began; null while it is not on the screen. */
internal fun greetingWaveAt(seconds: Float): GreetingWaveFrame? = when {
    seconds < GreetingInStart -> null
    seconds < GreetingInEnd -> waveFrame(waveOpen((seconds - GreetingInStart) / (GreetingInEnd - GreetingInStart)))
    seconds < GreetingOutStart -> waveFrame(1f)
    seconds < GreetingOutEnd -> waveFrame(waveOpen(1f - (seconds - GreetingOutStart) / (GreetingOutEnd - GreetingOutStart)))
    else -> null
}

/**
 * How far open the wave is at [progress] (0 to 1) of its entrance: the toggle's own curve, a
 * smooth start ([FluidBrandTimeline.fillAt]) through the M3 emphasized easing.
 */
internal fun waveOpen(progress: Float): Float {
    val t = progress.coerceIn(0f, 1f)
    return WaveEasing.transform(t * t * (3f - 2f * t))
}

/** As a lobe of the wave: wide from the start (two fifths), its height and light growing with it. */
private fun waveFrame(open: Float) = GreetingWaveFrame(
    scaleX = 0.4f + 0.6f * open,
    scaleY = open,
    alpha = open,
    presence = open,
)

/** M3 emphasized easing, cubic-bezier(0.2, 0, 0, 1), as the toggle's wave uses. */
private val WaveEasing = CubicBezierEasing(0.2f, 0f, 0f, 1f)

/**
 * How far the wave has come in, [seconds] after the greeting began: nothing while the greeting
 * holds the pill, then the toggle's own entrance (a smooth start over [fillSeconds]) from the
 * moment the greeting has gone.
 */
internal fun wavesAfterGreeting(seconds: Float, fillSeconds: Float = WaveFillSeconds): Float {
    val fraction = ((seconds - GreetingOutEnd) / fillSeconds).coerceIn(0f, 1f)
    return fraction * fraction * (3f - 2f * fraction)
}

/** The toggle's entrance, as [FluidBrandTimeline.fillAt] draws it. */
internal const val WaveFillSeconds = 2.8f
