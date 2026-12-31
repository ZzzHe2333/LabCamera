package com.labcamera.android.ui

import org.junit.Assert.*
import org.junit.Test

class UploadSelectionTest {
    @Test fun onlyConfiguredDestinationsAreOffered() {
        assertTrue(uploadChannels(" ", "").isEmpty())
        assertEquals(setOf("dav"), initialSelection(uploadChannels("folder", ""), setOf("robot")))
        assertEquals(setOf("robot"), initialSelection(uploadChannels("", "hook"), null))
    }
    @Test fun dualSelectionRequiresConsentAndRemembersChoices() {
        val both = uploadChannels("folder", "hook")
        assertTrue(initialSelection(both, null).isEmpty())
        assertEquals(both, initialSelection(both, both))
        assertEquals(setOf("robot"), initialSelection(both, setOf("robot", "old")))
    }
}
