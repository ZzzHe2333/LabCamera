package com.labcamera.android.ui

import java.net.SocketTimeoutException
import java.net.UnknownHostException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class UpdateSourceTest {
    private val tag = "v1.4.0"
    private val file = "ZzzCamera-v1.4.0.apk"
    private val path = "$RELEASES/download/$tag/$file"
    private val hash = "8cca00051c1fc48431ae45f030d78f9e494973e38a804f06fc5e1badf0753dbc"
    private val fixture = """
        {"tag_name":"$tag","draft":false,"prerelease":false,"assets":[
          {"name":"$file.sha256","size":87},
          {"name":"$file","id":42,"browser_download_url":"$path","size":22237490,"digest":"sha256:$hash"}
        ]}
    """.trimIndent()

    @Test fun releaseApiPrefersNamedApkAndPreservesIntegrityMetadata() {
        val release = parseRelease(fixture)
        assertEquals(ApkAsset(path, 22237490L, hash, "$RELEASE_API/assets/42"), release.apk)
        assertTrue(release.message("1.4.2").contains("高于"))
        assertTrue(release.message("1.4.0").contains("已是最新"))
        assertTrue(release.message("1.3.1").contains("发现正式版"))
        assertFalse(newer("v1.4.0", "invalid"))
    }

    @Test fun fallbackResolvesOnlyOfficialStableTags() {
        for (location in listOf("/ZzzHe2333/LabCamera/releases/tag/$tag", "$RELEASES/tag/$tag")) {
            val release = releaseFromRedirect(location)
            assertTrue(release.fromPage)
            assertEquals(path, release.apk?.url)
        }
        for (location in listOf("", "$RELEASES/tag/v1.4.1-beta", "$RELEASES/tag/v1.4.1?bad",
            "https://example.com/tag/$tag", "/another/repo/releases/tag/$tag", "$RELEASES/tag/1.2.3/x")) {
            assertThrows(IllegalArgumentException::class.java) { releaseFromRedirect(location) }
        }
    }

    @Test fun rateLimitOrTimeoutCanUseReleasePage() = runBlocking {
        val result = latest({ throw SocketTimeoutException() }, { releaseFromRedirect("$RELEASES/tag/$tag") })
        assertEquals(path, result.apk?.url)
        assertTrue(result.fromPage)
        val primary = latest({ parseRelease(fixture) }, { error("Unexpected fallback") })
        assertFalse(primary.fromPage)
    }

    @Test fun cancellationAndNetworkFailuresAreNotReportedAsUpToDate() {
        assertThrows(CancellationException::class.java) {
            runBlocking { latest({ throw CancellationException() }, { error("Unexpected fallback") }) }
        }
        val e = assertThrows(UpdateError::class.java) {
            runBlocking { latest({ throw UnknownHostException() }, { throw SocketTimeoutException() }) }
        }
        assertTrue(reason(e).contains("域名"))
        assertTrue(reason(e).contains("超时"))
    }

    @Test fun rejectDraftPreviewMissingAndForeignAssets() {
        for (field in listOf("draft", "prerelease")) {
            assertThrows(IllegalArgumentException::class.java) {
                parseRelease(fixture.replace("\"$field\":false", "\"$field\":true"))
            }
        }
        val missing = parseRelease(fixture.replace(path, "https://example.com/$file"))
        assertNull(missing.apk)
        assertTrue(missing.message("1.3.0").contains("未找到"))
        assertNull(parseRelease(fixture.replace("22237490", "200000001")).apk)
    }

    @Test fun inconsistentOrOversizedFilesAreRejectedEvenOnFallback() {
        assertNull(expectedSize(null, -1))
        assertEquals(100L, expectedSize(null, 100))
        assertEquals(100L, expectedSize(100, -1))
        assertThrows(IllegalArgumentException::class.java) { expectedSize(100, 99) }
        assertThrows(IllegalArgumentException::class.java) { expectedSize(null, 0) }
        assertThrows(IllegalArgumentException::class.java) { expectedSize(null, APK_LIMIT + 1) }
    }
}
