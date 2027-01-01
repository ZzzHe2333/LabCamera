package com.labcamera.android.ui

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import com.labcamera.android.BuildConfig
import java.io.File
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow

private suspend fun download(context: Context, release: Release, progress: (Int?) -> Unit): File {
    val folder = File(context.cacheDir, "updates")
    if (!folder.isDirectory && !folder.mkdirs()) throw UpdateError("无法创建下载目录，请检查存储空间")
    // Leave recently opened packages available to the system installer.
    val cutoff = System.currentTimeMillis() - 24 * 60 * 60 * 1000L
    folder.listFiles()?.filter { it.name.startsWith("ZzzCamera-") && it.extension == "apk" &&
        it.lastModified() < cutoff }?.forEach { it.delete() }
    val file = File.createTempFile("ZzzCamera-", ".apk", folder)
    try {
        fetchApk(requireNotNull(release.apk), file, progress)
        currentCoroutineContext().ensureActive()
        val pm = context.packageManager
        val flags = PackageManager.GET_SIGNING_CERTIFICATES
        val installed = pm.getPackageInfo(context.packageName, flags)
        val apk = pm.getPackageArchiveInfo(file.absolutePath, flags)
            ?: throw UpdateError("安装包无法解析，请重新下载")
        if (apk.packageName != context.packageName) throw UpdateError("安装包与当前应用包名不同")
        if (apk.longVersionCode <= installed.longVersionCode || apk.versionName != release.version)
            throw UpdateError("安装包版本不符或未高于已安装版本")
        val signatures = installed.signingInfo?.apkContentsSigners
        val candidate = apk.signingInfo?.apkContentsSigners
        if (signatures.isNullOrEmpty() || candidate.isNullOrEmpty() || !signatures.contentEquals(candidate))
            throw UpdateError("签名与当前安装版本不同，已阻止安装")
        currentCoroutineContext().ensureActive()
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
    val current = BuildConfig.VERSION_NAME
    var release by remember { mutableStateOf<Release?>(null) }
    var file by remember { mutableStateOf<File?>(null) }
    var busy by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf("") }
    val progress = remember { MutableStateFlow<Int?>(null) }
    val percent by progress.collectAsState()
    fun checkLatest() {
        if (busy) return
        busy = true
        release = null
        status = "正在检查 GitHub 正式版…"
        scope.launch {
            try {
                val result = withContext(Dispatchers.IO) { latest() }
                status = result.message(current) + if (result.fromPage) "\n通过官方发行页查询。" else ""
                if (newer(result.tag, current) && result.apk != null) release = result
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                status = "检查失败。\n${reason(e)}\n请检查网络后重试，或打开 GitHub 发行页。"
            } finally { busy = false }
        }
    }
    fun startDownload(next: Release) {
        if (busy) return
        busy = true
        status = "正在下载 ${next.tag} 并核对签名…"
        scope.launch {
            try {
                file = withContext(Dispatchers.IO) { download(context, next) { progress.value = it } }
                status = "安装包已验证，点击安装。"
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                status = "下载或验证失败。${reason(e)}。"
            } finally {
                progress.value = null
                busy = false
            }
        }
    }

    fun installVerified() {
        val local = file
        if (local == null || !local.isFile) {
            file = null
            status = "安装包已被清理，请重新下载。"
            return
        }
        runCatching {
            val uri = FileProvider.getUriForFile(context, context.packageName + ".updates", local)
            context.startActivity(Intent(Intent.ACTION_VIEW)
                .setDataAndType(uri, "application/vnd.android.package-archive")
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION))
        }.onFailure { status = "无法启动系统安装器，请检查安装权限或从发行页下载。" }
    }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        if (context.packageManager.canRequestPackageInstalls()) installVerified()
        else status = "尚未允许此来源安装应用，授权后可继续。"
    }
    LaunchedEffect(Unit) { checkLatest() }
    AlertDialog(onDismissRequest = close, title = { Text("检查更新") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("当前版本 v$current", color = MaterialTheme.colorScheme.primary)
                Text(status)
                if (busy) {
                    val value = percent
                    if (value == null) LinearProgressIndicator(Modifier.fillMaxWidth())
                    else {
                        LinearProgressIndicator(progress = { value / 100f }, modifier = Modifier.fillMaxWidth())
                        Text(if (value == 100) "正在验证安装包…" else "已下载 $value%")
                    }
                }
                TextButton(onClick = {
                    runCatching {
                        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(RELEASES)))
                    }.onFailure { Toast.makeText(context, "没有可用的浏览器", Toast.LENGTH_SHORT).show() }
                }) { Text("打开 GitHub 发行页") }
            }
        },
        confirmButton = {
            TextButton(enabled = !busy, onClick = {
                val next = release
                when {
                    next == null -> checkLatest()
                    file == null -> startDownload(next)
                    context.packageManager.canRequestPackageInstalls() -> installVerified()
                    else -> runCatching {
                        status = "请允许此来源安装应用，返回后将打开系统安装器。"
                        permission.launch(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                            Uri.parse("package:" + context.packageName)))
                    }.onFailure { status = "请在系统设置中允许 ZzzCamera 安装应用后重试。" }
                }
            }) { Text(if (file != null) "安装" else if (release != null) "下载" else "重新检查") }
        }, dismissButton = { TextButton(onClick = close) { Text(if (busy) "取消" else "返回") } })
}
