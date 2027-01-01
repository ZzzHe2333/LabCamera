package com.labcamera.android.camera

import com.labcamera.android.data.CameraSettings
import org.junit.Assert.assertEquals
import org.junit.Test

class ShotOrientationTest {
    private val auto = ShotOrientation.SENSOR
    private val portrait = ShotOrientation.PORTRAIT
    private val landscape = ShotOrientation.LANDSCAPE

    @Test fun defaultAndTapCycle() {
        assertEquals(auto, CameraSettings().orientation)
        assertEquals(portrait, auto.next())
        assertEquals(landscape, portrait.next())
        assertEquals(auto, landscape.next())
    }

    @Test fun autoLeavesCameraXInControl() {
        assertEquals(0, auto.correctionAtShutter(1, 0, false))
        assertEquals(0, auto.outputRotation(4000, 3000, false, 90))
        assertEquals(0, auto.outputRotation(4000, 3000, true, 180))
    }

    @Test fun lockRespectsBothSidesAndUpsideDown() {
        assertEquals(90, portrait.correctionAtShutter(1, 0, false))
        assertEquals(270, portrait.correctionAtShutter(3, 0, false))
        assertEquals(180, portrait.outputRotation(4000, 3000, true,
            portrait.correctionAtShutter(2, 0, false)))
        assertEquals(270, landscape.correctionAtShutter(0, 1, true))
        assertEquals(90, landscape.correctionAtShutter(0, 3, true))
        assertEquals(270, landscape.correctionAtShutter(0, 0, false))
        assertEquals(90, portrait.correctionAtShutter(0, 0, true))
    }

    @Test fun uprightPixelsAndExifAreNotRotatedTwice() {
        assertEquals(0, portrait.outputRotation(4000, 3000, true, 90))
        assertEquals(0, portrait.outputRotation(3000, 4000, false, 270))
        assertEquals(270, portrait.outputRotation(4000, 3000, false, 270))
        assertEquals(270, landscape.outputRotation(4000, 3000, true, 270))
        assertEquals(90, portrait.outputRotation(4000, 4000, false, 90))
        assertEquals(90, portrait.outputRotation(4000, 3000, false,
            portrait.correctionAtShutter(null, 0, false)))
    }

    @Test fun allNonSquareInputsMatchLockedAspectBeforeCrop() {
        for (mode in listOf(portrait, landscape)) for (swapped in listOf(false, true)) {
            for (angle in listOf(0, 90, 180, 270)) for ((w, h) in listOf(4000 to 3000, 3000 to 4000)) {
                val turn = mode.outputRotation(w, h, swapped, angle)
                val swap = swapped != (turn % 180 != 0)
                val (x, y) = if (swap) h to w else w to h
                for (ratio in 0..1) {
                    val (outW, outH) = cropSize(x, y, ratio)
                    assertEquals(mode == portrait, outW < outH)
                }
                val square = cropSize(x, y, 2)
                assertEquals(square.first, square.second)
            }
        }
    }
}
