package com.labcamera.android.ui

import java.net.URI

internal const val RELEASES = "https://github.com/ZzzHe2333/LabCamera/releases"
internal const val RELEASE_API = "https://api.github.com/repos/ZzzHe2333/LabCamera/releases"
internal const val APK_LIMIT = 200_000_000L

private val stable = Regex("""v?[0-9]{1,9}\.[0-9]{1,9}\.[0-9]{1,9}""")
private val fileName = Regex("""[a-zA-Z0-9._+-]+\.apk""", RegexOption.IGNORE_CASE)
private val sha256 = Regex("""sha256:[a-fA-F0-9]{64}""")

internal fun newer(tag: String, current: String): Boolean {
    if (!stable.matches(tag) || !stable.matches(current)) return false
    fun parts(version: String) = version.removePrefix("v").split(".").map(String::toInt)
    val a = parts(tag)
    val b = parts(current)
    val index = a.indices.firstOrNull { a[it] != b[it] } ?: return false
    return a[index] > b[index]
}

internal data class ApkAsset(
    val url: String,
    val bytes: Long? = null,
    val digest: String? = null,
    val alternate: String? = null
)

internal data class Release(val tag: String, val apk: ApkAsset?, val fromPage: Boolean = false) {
    init { require(stable.matches(tag)) }
    val version get() = tag.removePrefix("v")

    fun message(current: String) = when {
        newer(current, tag) -> "当前版本高于 GitHub 正式版 v$version，无需降级。"
        !newer(tag, current) -> "已是最新正式版 v$version。"
        apk == null -> "发现正式版 v$version，暂未找到可用的 APK，请查看发行页。"
        else -> "发现正式版 v$version。下载后将核对包名、版本和签名。"
    }
}

internal data class AssetInfo(val name: String, val url: String, val size: Long, val id: Long, val digest: String)

internal fun officialRelease(tag: String, assets: List<AssetInfo>): Release {
    require(stable.matches(tag))
    val apps = assets.filter { fileName.matches(it.name) && it.url == "$RELEASES/download/$tag/${it.name}" &&
        it.size in 1..APK_LIMIT }
    val version = tag.removePrefix("v")
    val chosen = apps.firstOrNull { it.name == "ZzzCamera-v$version.apk" }
        ?: apps.firstOrNull { it.name == "LabCamera-v$version.apk" }
        ?: apps.singleOrNull()
    return Release(tag, chosen?.let {
        ApkAsset(it.url, it.size, it.digest.takeIf(sha256::matches)?.substringAfter(':'),
            if (it.id > 0) "$RELEASE_API/assets/${it.id}" else null)
    })
}

// /latest redirects to the latest stable tag. Never derive a download host from Location.
internal fun releaseFromRedirect(location: String): Release {
    val target = URI("$RELEASES/latest").resolve(location).toString()
    val prefix = "$RELEASES/tag/"
    require(target.startsWith(prefix))
    val tag = target.removePrefix(prefix)
    require(stable.matches(tag))
    val base = "$RELEASES/download/$tag"
    val version = tag.removePrefix("v")
    return Release(tag, ApkAsset("$base/ZzzCamera-v$version.apk",
        alternate = "$base/LabCamera-v$version.apk"), fromPage = true)
}

internal fun expectedSize(declared: Long?, contentLength: Long): Long? {
    val actual = contentLength.takeIf { it >= 0 }
    require(actual == null || actual in 1..APK_LIMIT)
    require(declared == null || declared in 1..APK_LIMIT)
    require(declared == null || actual == null || declared == actual)
    return declared ?: actual
}
