package com.labcamera.android.storage

import com.labcamera.android.camera.cropSize
import org.junit.Assert.assertEquals
import org.junit.Test

class CropTest {
    @Test fun ratiosAndOrientation() {
        assertEquals(4000 to 3000, cropSize(4000,3000,0))
        assertEquals(2250 to 4000, cropSize(3000,4000,1))
        assertEquals(3000 to 3000, cropSize(4000,3000,2))
    }
}
