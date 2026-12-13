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
}
