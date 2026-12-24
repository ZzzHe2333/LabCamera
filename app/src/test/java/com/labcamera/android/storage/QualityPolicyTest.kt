package com.labcamera.android.storage

import com.labcamera.android.camera.canKeepJpeg
import com.labcamera.android.camera.initialSample
import org.junit.Assert.*
import org.junit.Test

class QualityPolicyTest {
    @Test fun memoryBudgetAllowsFullResolutionWhenSafe() {
        assertEquals(1, initialSample(8000, 6000, 600L * 1024 * 1024, true))
        assertEquals(1, initialSample(4000, 3000, 180L * 1024 * 1024, true))
        assertEquals(2, initialSample(8000, 6000, 180L * 1024 * 1024, true))
        assertEquals(2, initialSample(4000, 3000, 45L * 1024 * 1024, false))
    }
    @Test fun passthroughRequiresNoPixelEdits() {
        assertTrue(canKeepJpeg(4000, 3000, 0, false, false, 98))
        assertTrue(canKeepJpeg(3000, 4000, 0, false, false, 100))
        assertFalse(canKeepJpeg(4000, 3000, 1, false, false, 98))
        assertFalse(canKeepJpeg(4000, 3000, 0, true, false, 98))
        assertFalse(canKeepJpeg(4000, 3000, 0, false, true, 98))
        assertFalse(canKeepJpeg(4000, 3000, 0, false, false, 90))
    }
}
