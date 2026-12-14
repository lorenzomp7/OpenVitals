package tech.mmarca.openvitals.features.dashboard

import org.junit.Assert.assertEquals
import org.junit.Test

/** "Activities" sits at the foot of the first screen, whatever the screen's height. */
class ActivitiesFootTest {
    @Test fun `a tall screen gets the room it lacks`() {
        // The bar's item ends at 1800 px on a 2200 px screen with 16 px of foot room.
        assertEquals(384, activitiesFootExtraPx(viewportEndPx = 2200, itemBottomPx = 1800, currentExtraPx = 0, footRoomPx = 16))
    }

    @Test fun `the answer settles once the room is in place`() {
        // Same screen after the 384 px went in: the item now ends at 2184, the answer stays.
        assertEquals(384, activitiesFootExtraPx(viewportEndPx = 2200, itemBottomPx = 2184, currentExtraPx = 384, footRoomPx = 16))
    }

    @Test fun `a short screen adds nothing`() {
        assertEquals(0, activitiesFootExtraPx(viewportEndPx = 1600, itemBottomPx = 1800, currentExtraPx = 0, footRoomPx = 16))
    }

    @Test fun `a pixel of rounding does not move the bar back and forth`() {
        // 2.17.39-2.17.41: the room swung by a pixel on every frame and the dashboard never stopped laying out.
        assertEquals(384, nextActivitiesFootExtraPx(currentPx = 384, computedPx = 385))
        assertEquals(384, nextActivitiesFootExtraPx(currentPx = 384, computedPx = 383))
        assertEquals(384, nextActivitiesFootExtraPx(currentPx = 384, computedPx = 386))
    }

    @Test fun `a real change still moves the bar`() {
        assertEquals(420, nextActivitiesFootExtraPx(currentPx = 384, computedPx = 420))
        assertEquals(0, nextActivitiesFootExtraPx(currentPx = 384, computedPx = 0))
    }
}
