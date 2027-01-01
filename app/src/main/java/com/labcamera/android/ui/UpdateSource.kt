package com.labcamera.android.ui

import com.labcamera.android.BuildConfig
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.SocketTimeoutException
import java.net.URL
import java.net.UnknownHostException
import java.security.MessageDigest
import javax.net.ssl.HttpsURLConnection
import javax.net.ssl.SSLException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import org.json.JSONObject

internal class UpdateError(message: String) : Exception(message)
private class HttpFailure(val code: Int) : IOException()

internal fun reason(e: Exception): String = when (e) {
    is UpdateError -> e.message.orEmpty()
    is HttpFailure -> when (e.code) {
        403, 429 -> "访问受限或请求过于频繁（HTTP ${e.code}）"
        404 -> "未找到正式版或安装包（HTTP 404）"
        else -> "服务器返回 HTTP ${e.code}"
    }
    is UnknownHostException -> "无法解析 GitHub 域名"
    is SocketTimeoutException -> "连接超时"
    is SSLException -> "安全连接失败，请检查网络和系统时间"
    is IOException -> "网络连接中断或文件读写失败"
    else -> "返回的数据无效"
}

private inline fun <T> request(url: String, binary: Boolean = false, redirectOnly: Boolean = false,
    read: (HttpsURLConnection) -> T): T {
    val http = URL(url).openConnection() as HttpsURLConnection
    try {
        http.useCaches = false
        http.instanceFollowRedirects = !redirectOnly
        http.connectTimeout = if (binary) 12000 else 6000
        http.readTimeout = if (binary) 30000 else 8000
        http.setRequestProperty("User-Agent", "ZzzCamera/" + BuildConfig.VERSION_NAME)
        http.setRequestProperty("Cache-Control", "no-cache")
        if (binary) {
            http.setRequestProperty("Accept", "application/octet-stream")
            http.setRequestProperty("Accept-Encoding", "identity")
        } else if (!redirectOnly) {
            http.setRequestProperty("Accept", "application/vnd.github+json")
        }
        val code = http.responseCode
        if (redirectOnly) {
            if (code !in listOf(301, 302, 303, 307, 308)) {
                if (code == 200) throw UpdateError("未收到正式版跳转地址")
                throw HttpFailure(code)
            }
        } else if (code != HttpURLConnection.HTTP_OK) throw HttpFailure(code)
        return read(http)
    } finally {
        http.disconnect()
    }
}

internal fun parseRelease(body: String): Release {
    val json = JSONObject(body)
    require(!json.optBoolean("prerelease") && !json.optBoolean("draft"))
    val assets = json.getJSONArray("assets")
    val items = List(assets.length()) { index ->
        val item = assets.getJSONObject(index)
        AssetInfo(item.optString("name"), item.optString("browser_download_url"),
            item.optLong("size"), item.optLong("id"), item.optString("digest"))
    }
    return officialRelease(json.getString("tag_name"), items)
}

internal suspend fun latest(
    api: () -> Release = {
        request("$RELEASE_API/latest") { http -> http.inputStream.bufferedReader().use { parseRelease(it.readText()) } }
    },
    page: () -> Release = {
        request("$RELEASES/latest", redirectOnly = true) {
            releaseFromRedirect(it.getHeaderField("Location").orEmpty())
        }
    }
): Release {
    try {
        return api()
    } catch (e: CancellationException) {
        throw e
    } catch (primary: Exception) {
        currentCoroutineContext().ensureActive()
        try {
            return page()
        } catch (e: CancellationException) {
            throw e
        } catch (secondary: Exception) {
            throw UpdateError("版本接口${reason(primary)}。\n发行页${reason(secondary)}。")
        }
    }
}

internal suspend fun fetchApk(asset: ApkAsset, file: File, progress: (Int?) -> Unit) {
    val context = currentCoroutineContext()
    fun transfer(url: String) {
        context.ensureActive()
        request(url, binary = true) { http ->
            val expected = try { expectedSize(asset.bytes, http.contentLengthLong) }
                catch (_: IllegalArgumentException) { throw UpdateError("安装包大小异常，已停止下载") }
            val digest = asset.digest?.let { MessageDigest.getInstance("SHA-256") }
            progress(null)
            var total = 0L
            var previous = -1
            http.inputStream.use { input ->
                file.outputStream().use { output ->
                    val buffer = ByteArray(65536)
                    while (true) {
                        context.ensureActive()
                        val n = input.read(buffer)
                        if (n == -1) break
                        total += n
                        if (total > (expected ?: APK_LIMIT)) throw UpdateError("安装包超出预期大小")
                        output.write(buffer, 0, n)
                        digest?.update(buffer, 0, n)
                        if (expected != null) {
                            val percent = (total * 100 / expected).toInt()
                            if (percent != previous) {
                                previous = percent
                                progress(percent)
                            }
                        }
                    }
                }
            }
            if (total == 0L || (expected != null && total != expected)) throw UpdateError("下载不完整，请重试")
            if (digest != null) {
                val actual = digest.digest().joinToString("") { "%02x".format(it) }
                if (!actual.equals(asset.digest, ignoreCase = true)) throw UpdateError("安装包 SHA-256 校验失败")
            }
        }
    }
    try {
        transfer(asset.url)
    } catch (e: IOException) {
        val alternate = asset.alternate ?: throw e
        // Only try the old filename after a confirmed 404. An API asset has its own route.
        if (alternate.startsWith(RELEASES) && (e !is HttpFailure || e.code != 404)) throw e
        transfer(alternate)
    }
}
