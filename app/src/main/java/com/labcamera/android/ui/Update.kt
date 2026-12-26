package com.labcamera.android.ui

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.FileProvider
import com.labcamera.android.BuildConfig
import java.io.File
import java.net.URL
import javax.net.ssl.HttpsURLConnection
import kotlinx.coroutines.*
import org.json.JSONObject

private const val repo = "ZzzHe2333/LabCamera"
private data class Release(val tag: String, val url: String, val bytes: Long)

private fun <T> request(url: String, read: (java.io.InputStream) -> T): T {
    val http = URL(url).openConnection() as HttpsURLConnection
    try {
        http.connectTimeout = 15000
        http.readTimeout = 45000
        http.setRequestProperty("User-Agent","ZzzCamera/" + BuildConfig.VERSION_NAME)
        check(http.responseCode == 200)
        return http.inputStream.use(read)
    } finally { http.disconnect() }
}

private fun latest(): Release? {
    val json = request("https://api.github.com/repos/$repo/releases/latest") {
        JSONObject(it.bufferedReader().readText())
    }
    val tag = json.getString("tag_name")
    if (!newer(tag, BuildConfig.VERSION_NAME) || json.optBoolean("prerelease") || json.optBoolean("draft")) return null
    val assets = json.getJSONArray("assets")
    val apps = (0 until assets.length()).map { assets.getJSONObject(it) }
        .filter { it.getString("name").endsWith(".apk",true) }
    val apk = apps.singleOrNull() ?: apps.firstOrNull {
        it.getString("name") == "ZzzCamera-v${tag.removePrefix("v")}.apk"
    } ?: error("APK")
    val url = apk.getString("browser_download_url")
    check(url.startsWith("https://github.com/$repo/releases/download/$tag/"))
    return Release(tag,url,apk.getLong("size"))
}

private fun download(context: Context, release: Release): File {
    val folder = File(context.cacheDir,"updates").apply { mkdirs() }
    val file = File.createTempFile("ZzzCamera-", ".apk",folder)
    try {
        check(release.bytes in 1L..200_000_000L)
        request(release.url) { input ->
            file.outputStream().use { output ->
                val buffer = ByteArray(65536)
                var total = 0L
                while (true) {
                    val n = input.read(buffer)
                    if (n == -1) break
                    total += n
                    check(total <= release.bytes)
                    output.write(buffer,0,n)
                }
                check(total == release.bytes)
            }
        }
        val pm = context.packageManager
        val flags = PackageManager.GET_SIGNING_CERTIFICATES
        val installed = pm.getPackageInfo(context.packageName, flags)
        val apk = checkNotNull(pm.getPackageArchiveInfo(file.absolutePath,flags))
        check(apk.packageName == context.packageName && apk.longVersionCode > installed.longVersionCode)
        check(apk.versionName == release.tag.removePrefix("v"))
        val signatures = checkNotNull(installed.signingInfo).apkContentsSigners
        check(signatures.isNotEmpty() && signatures.contentEquals(checkNotNull(apk.signingInfo).apkContentsSigners))
        return file
    } catch (e: Exception) {
        file.delete()
        throw e
    }
}

@Composable
internal fun UpdateDialog(close: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var release by remember { mutableStateOf<Release?>(null) }
    var file by remember { mutableStateOf<File?>(null) }
    var busy by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf("") }
    fun checkLatest() {
        busy = true
        status = "正在检查 GitHub 正式版…"
        scope.launch {
            try {
                release = withContext(Dispatchers.IO) { latest() }
                status = release?.let { "发现 ${it.tag}，下载并验证安装包？" } ?: "暂无更高版本"
            } catch (_: Exception) { status = "检查失败，请确认网络及正式版 APK 附件" }
            finally { busy = false }
        }
    }
    LaunchedEffect(Unit) { checkLatest() }
    AlertDialog(onDismissRequest={if (!busy) close()},title={Text("更新 · v" + BuildConfig.VERSION_NAME)},
        text={Text(status)},confirmButton={
            TextButton(enabled=!busy,onClick={
                val next = release
                val local = file
                when {
                    next == null -> checkLatest()
                    local == null -> {
                        busy = true
                        status = "正在下载 ${next.tag} 并核对签名…"
                        scope.launch {
                            try {
                                file = withContext(Dispatchers.IO) { download(context,next) }
                                status = "安装包已验证，点击安装。"
                            } catch (_: Exception) { status = "下载或验证失败，未安装。请核对网络、版本、包名和签名。" }
                            finally { busy = false }
                        }
                    }
                    else -> runCatching {
                        if (!context.packageManager.canRequestPackageInstalls()) {
                            status = "允许此来源后，请返回再次点击安装。"
                            context.startActivity(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                                Uri.parse("package:" + context.packageName)))
                        } else {
                            val uri = FileProvider.getUriForFile(context,context.packageName+".updates",local)
                            context.startActivity(Intent(Intent.ACTION_VIEW)
                                .setDataAndType(uri,"application/vnd.android.package-archive")
                                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION))
                        }
                    }.onFailure { status = "无法启动系统安装器，请检查安装权限" }
                }
            }) { Text(if (file!=null) "安装" else if (release!=null) "下载" else "检查更新") }
        },dismissButton={ TextButton(onClick=close,enabled=!busy) {Text("返回")} })
}
