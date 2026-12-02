package tech.mmarca.openvitals.features.dashboard

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import android.graphics.Bitmap
import tech.mmarca.openvitals.ui.components.AmbientFluidBrand
import tech.mmarca.openvitals.ui.components.rememberFluidBrandTimeline
import tech.mmarca.openvitals.ui.theme.LocalReducedMotion
import tech.mmarca.openvitals.ui.theme.OpenVitalsTheme

class AmbientFluidBrandTest {
    @get:Rule val compose = createComposeRule()

    @Test fun brandMatchesTheActualStartWorkoutButton() {
        // The toggle's wave never stops moving, so the clock is driven by hand: left to run,
        // the test would wait for an idle that never comes and the capture would time out.
        compose.mainClock.autoAdvance = false
        compose.setContent {
            OpenVitalsTheme {
                CompositionLocalProvider(LocalReducedMotion provides true) {
                    val timeline = rememberFluidBrandTimeline()
                    Column(Modifier.width(393.dp)) {
                        AmbientFluidBrand(timeline, 393.dp)
                        DashboardQuickActions({}, {}, Modifier.padding(horizontal = DashboardScreenPadding))
                    }
                }
            }
        }
        compose.mainClock.advanceTimeBy(FrameMillis * 4)
        val brand = compose.onNodeWithTag("ambient_fluid_brand").getUnclippedBoundsInRoot()
        val action = compose.onNodeWithTag("start_workout_action").getUnclippedBoundsInRoot()
        assertEquals((action.right - action.left).value, (brand.right - brand.left).value, 0.5f)
        assertEquals((action.bottom - action.top).value, (brand.bottom - brand.top).value, 0.5f)
        // The window capture waits for a redraw that a toggle with a paused clock never
        // signals; the device's own screenshot does not wait on Compose.
        val image = checkNotNull(InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot())
        val directory = checkNotNull(InstrumentationRegistry.getInstrumentation().targetContext.getExternalFilesDir(null))
        File(directory, "ambient-fluid-brand.png").outputStream().use {
            check(image.compress(Bitmap.CompressFormat.PNG, 100, it))
        }
    }
}

private const val FrameMillis = 16L
