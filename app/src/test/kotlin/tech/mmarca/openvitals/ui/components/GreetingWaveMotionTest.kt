package tech.mmarca.openvitals.ui.components

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The greeting comes in and goes out as the toggle's wave comes in. */
class GreetingWaveMotionTest {

    @Test fun `nothing before it comes in or after it has gone`() {
        assertNull(greetingWaveAt(0f))
        assertNull(greetingWaveAt(GreetingOutEnd + 0.1f))
    }

    @Test fun `it opens from the centre, widening and rising together`() {
        val early = greetingWaveAt(GreetingInStart + 0.1f)!!
        val later = greetingWaveAt(GreetingInStart + 0.5f)!!
        assertTrue(early.scaleX in 0.4f..1f && early.scaleY < later.scaleY)
        assertTrue(early.scaleX < later.scaleX)
        assertEquals(early.presence, early.scaleY, 1e-6f)
    }

    @Test fun `it holds full and still`() {
        val held = greetingWaveAt(2f)!!
        assertEquals(1f, held.scaleX, 1e-6f)
        assertEquals(1f, held.scaleY, 1e-6f)
        assertEquals(1f, held.alpha, 1e-6f)
    }

    @Test fun `it leaves on the same motion played backwards`() {
        val inAt = 0.3f
        val entering = greetingWaveAt(GreetingInStart + inAt * (GreetingInEnd - GreetingInStart))!!
        val leaving = greetingWaveAt(GreetingOutEnd - inAt * (GreetingOutEnd - GreetingOutStart))!!
        assertEquals(entering.scaleY, leaving.scaleY, 1e-4f)
        assertTrue(greetingWaveAt(GreetingOutEnd - 0.01f)!!.presence < 0.1f)
    }

    @Test fun `the wave's own curve starts at nothing and ends full`() {
        assertEquals(0f, waveOpen(0f), 1e-6f)
        assertEquals(1f, waveOpen(1f), 1e-4f)
    }

    @Test fun `the wave stays out while the greeting holds the pill and enters once it has gone`() {
        assertEquals(0f, wavesAfterGreeting(0f), 1e-6f)
        assertEquals(0f, wavesAfterGreeting(GreetingOutEnd), 1e-6f)
        assertTrue(wavesAfterGreeting(GreetingOutEnd + 1f) in 0.01f..0.99f)
        assertEquals(1f, wavesAfterGreeting(GreetingOutEnd + WaveFillSeconds), 1e-6f)
    }
}
