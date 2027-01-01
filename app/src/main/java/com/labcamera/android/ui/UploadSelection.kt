package com.labcamera.android.ui

import java.net.URI
import kotlinx.coroutines.CancellationException

private const val ROBOT_PREFIX = "https://qyapi.weixin.qq.com/cgi-bin/webhook/send?key="

internal fun robotEndpoint(raw: String): String? {
    val key = raw.trim().removePrefix(ROBOT_PREFIX)
    return if (key.matches(Regex("[A-Za-z0-9_-]+"))) ROBOT_PREFIX + key else null
}

// Keep already escaped path segments intact and encode literal spaces and Unicode.
internal fun davDirectory(raw: String): String? {
    val uri = runCatching { URI(raw.trim().replace(" ", "%20")) }.getOrNull() ?: return null
    if (!uri.scheme.equals("https", true) || uri.host.isNullOrBlank() || uri.rawUserInfo != null ||
        uri.rawQuery != null || uri.rawFragment != null || (uri.port != -1 && uri.port !in 1..65535)) return null
    return uri.toASCIIString().trimEnd('/') + "/"
}

internal fun uploadChannels(folder: String, hook: String) = buildSet {
    if (davDirectory(folder) != null) add("dav")
    if (robotEndpoint(hook) != null) add("robot")
}

internal fun invalidDestination(folder: String, hook: String): String? = when {
    folder.isNotBlank() && davDirectory(folder) == null -> "请填写有效的 WebDAV HTTPS 目录，账号和密码单独填写"
    hook.isNotBlank() && robotEndpoint(hook) == null -> "请填写企业微信机器人 Key 或完整的群机器人链接"
    else -> null
}

internal fun initialSelection(available: Set<String>, saved: Set<String>?): Set<String> =
    if (available.size <= 1) available else available.intersect(saved.orEmpty())

// The remembered choice belongs to a destination, not just its type.
internal fun retainedSelection(saved: Set<String>?, old: List<String>, new: List<String>): Set<String> =
    saved.orEmpty().intersect(uploadChannels(new[0], new[3])).filterTo(mutableSetOf()) {
        when (it) {
            "dav" -> davDirectory(old[0]) == davDirectory(new[0]) && old[1] == new[1]
            "robot" -> robotEndpoint(old[3]) == robotEndpoint(new[3])
            else -> false
        }
    }

internal data class UploadSource(val uri: String, val name: String, val bytes: Long = -1) {
    fun matches(displayName: String?, size: Long): Boolean =
        uri.isNotBlank() && name.isNotBlank() && name == displayName && size > 0 &&
            (bytes == -1L || bytes == size)
}

// An exception on one channel must not suppress the other. Never retry automatically.
internal suspend fun deliverUploads(
    targets: Set<String>,
    sendOne: suspend (String) -> String,
    report: (String, String) -> Unit
) {
    for (target in targets) {
        val message = try { sendOne(target) }
        catch (e: CancellationException) { throw e }
        catch (_: java.net.SocketTimeoutException) { "网络超时，请先核对接收端再重试" }
        catch (_: java.io.FileNotFoundException) { "照片已不可读，请重新拍摄" }
        catch (_: OutOfMemoryError) { "内存不足，请释放内存后重试" }
        catch (_: Exception) { "上传失败，请检查照片、配置和网络" }
        report(target, message)
    }
}
