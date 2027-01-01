package com.labcamera.android.ui

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class UploadSelectionTest {
    private val folder = "https://nas.example:8443/dav"
    private val hook = "https://qyapi.weixin.qq.com/cgi-bin/webhook/send?key=abc-123"
    private val both = setOf("dav", "robot")
    private val original = listOf(folder, "alice", "password", hook)

    @Test fun onlyConfiguredDestinationsAreOffered() {
        assertTrue(uploadChannels(" ", "").isEmpty())
        assertEquals(setOf("dav"), initialSelection(uploadChannels(folder, ""), setOf("robot")))
        assertEquals(setOf("robot"), initialSelection(uploadChannels("", hook), null))
        assertEquals(setOf("robot"), uploadChannels("bad-url", hook))
        assertEquals(setOf("dav"), uploadChannels(folder, "https://invalid.example/test"))
    }

    @Test fun dualSelectionRequiresConsentAndRemembersChoices() {
        assertEquals(both, uploadChannels(folder, hook))
        assertTrue(initialSelection(both, null).isEmpty())
        assertEquals(both, initialSelection(both, both))
        assertEquals(setOf("robot"), initialSelection(both, setOf("robot", "old")))
    }

    @Test fun malformedAddressesAreRejected() {
        for (bad in listOf("http://nas.example", "https:///dir", "https://u:p@nas.example",
                "https://nas.example:99999", "$folder?query", "$folder#id", "dav")) {
            assertNull(davDirectory(bad))
            assertNotNull(invalidDestination(bad, ""))
        }
        assertNull(robotEndpoint("invalid key"))
        assertNull(robotEndpoint(hook + "&other=value"))
        assertEquals(hook, robotEndpoint(" abc-123 "))
        assertNull(invalidDestination(" ", ""))
        assertEquals("$folder/%E6%A0%B7%E5%93%81%20A/", davDirectory("$folder/样品 A/"))
        assertEquals("$folder/a%20b/", davDirectory("$folder/a%20b"))
    }

    @Test fun editingDestinationsInvalidatesOnlyChangedSelections() {
        fun edit(index: Int, value: String) = retainedSelection(both, original,
            original.toMutableList().apply { set(index, value) })
        assertEquals(setOf("dav"), edit(3, "new-group"))
        assertEquals(setOf("robot"), edit(0, "$folder/other"))
        assertEquals(setOf("robot"), edit(1, "bob"))
        assertEquals(setOf("robot"), edit(0, ""))
        assertEquals(both, edit(0, "$folder/"))
        assertEquals(both, edit(3, "abc-123"))
        assertEquals(both, edit(2, "new-password"))
    }

    @Test fun checkPhotoAgainstNameAndSizeIncludingLegacyRecords() {
        val source = UploadSource("content://media/images/1", "sample.jpg", 700)
        assertTrue(source.matches("sample.jpg", 700))
        assertFalse(source.matches("other.jpg", 700))
        assertFalse(source.matches("sample.jpg", 699))
        assertFalse(source.matches(null, 0))
        assertFalse(source.copy(uri = "").matches("sample.jpg", 700))
        assertTrue(source.copy(bytes = -1).matches("sample.jpg", 700))
        assertFalse(source.copy(bytes = -1).matches("sample.jpg", 0))
    }

    @Test fun failedChannelDoesNotBlockNextOrCauseResend() = runBlocking {
        val calls = mutableListOf<String>()
        val messages = mutableMapOf<String, String>()
        deliverUploads(both, { key ->
            calls.add(key)
            if (key == "dav") throw java.net.SocketTimeoutException()
            "ok"
        }) { key, result -> messages[key] = result }
        assertEquals(listOf("dav", "robot"), calls)
        assertTrue(messages.getValue("dav").contains("超时"))
        assertEquals("ok", messages["robot"])
    }

    @Test fun cancellationStopsRemainingSends() = runBlocking {
        var count = 0
        try {
            deliverUploads(both, { count++; throw CancellationException() }) { _, _ -> fail() }
            fail("Cancellation was swallowed")
        } catch (_: CancellationException) { assertEquals(1, count) }
    }
}
