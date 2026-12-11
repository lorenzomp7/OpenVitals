package tech.mmarca.openvitals.features.dashboard.components

import androidx.compose.ui.Alignment
import androidx.compose.ui.text.style.TextAlign
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** A ring's name too long for its side wraps under the number instead of ending in dots. */
class HeroTitleLayoutTest {
    @Test fun `a side name may take a second line`() {
        assertTrue(HeroTitleMaxLines >= 2)
    }

    @Test fun `the lines of a wrapped name line up with the number above them`() {
        assertEquals(TextAlign.End, heroTitleAlign(Alignment.End))
        assertEquals(TextAlign.Start, heroTitleAlign(Alignment.Start))
        assertEquals(TextAlign.Center, heroTitleAlign(Alignment.CenterHorizontally))
    }
}
