package com.labcamera.android.storage

import com.labcamera.android.ui.newer
import org.junit.Assert.*
import org.junit.Test

class VersionsTest {
    @Test fun compareVersions() {
        assertTrue(newer("v1.10.0","1.2.1"))
        assertTrue(newer("2.0.0","1.2.1"))
        listOf("v1.0.0","v1.2.1","v1.3.0-alpha","bad").forEach {
            assertFalse(newer(it,"1.2.1"))
        }
    }
}
