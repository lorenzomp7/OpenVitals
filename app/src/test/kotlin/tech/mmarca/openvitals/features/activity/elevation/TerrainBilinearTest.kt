package tech.mmarca.openvitals.features.activity.elevation

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** A point's height between the four pixels around it, read tile by tile. */
class TerrainBilinearTest {

    @Test fun `the centre of four pixels is their mean`() {
        assertEquals(15.0, bilinearFromCorners(0.5, 0.5, listOf(10.0, 20.0, 10.0, 20.0))!!, 1e-9)
    }

    @Test fun `on a pixel the height is that pixel's`() {
        assertEquals(10.0, bilinearFromCorners(0.0, 0.0, listOf(10.0, 20.0, 30.0, 40.0))!!, 1e-9)
    }

    @Test fun `a corner from a tile that did not come is left out, not read as zero`() {
        assertEquals(20.0, bilinearFromCorners(0.5, 0.5, listOf(20.0, null, 20.0, 20.0))!!, 1e-9)
    }

    @Test fun `no corner, no height`() {
        assertNull(bilinearFromCorners(0.3, 0.7, listOf(null, null, null, null)))
    }
}
