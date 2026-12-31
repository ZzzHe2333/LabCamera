package com.labcamera.android.camera

import org.junit.Assert.*
import org.junit.Test

class LensChoiceTest {
    @Test fun selectionIncludesDirectionAndParent() {
        val a = LensChoice(false, "0", "3")
        val b = LensChoice(false, "2", "3")
        val lenses = listOf(LensChoice(false), a, b, LensChoice(true, "1"))
        assertEquals(b, lenses.findLens(false, "2", "3"))
        assertNull(lenses.findLens(true, "0", "3"))
        assertNull(lenses.findLens(false, "0", "9"))
        assertTrue(lenses.findLens(false, "", "")!!.automatic)
        assertFalse(lenses.findLens(true, "1", "")!!.automatic)
    }

    @Test fun focalLengthUsesDiagonalAndRejectsInvalidMetadata() {
        assertEquals(24, equivalentMm(6f, 9f, 6f))
        assertEquals(24, equivalentMm(6f, 6f, 9f))
        assertNull(equivalentMm(6f, 0f, 4f))
        assertNull(equivalentMm(Float.NaN, 6f, 4f))
        assertEquals("ID 5", LensChoice(false, "0", "5").shortName)
    }
}
