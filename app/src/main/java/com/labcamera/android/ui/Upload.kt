package com.labcamera.android.ui

import android.content.Context
import android.net.Uri
import android.content.SharedPreferences
import android.provider.OpenableColumns
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.ui.Alignment
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.findViewTreeViewModelStoreOwner
import android.util.Base64
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import kotlinx.coroutines.*
import org.json.JSONObject
import java.net.URL
import java.security.MessageDigest
import javax.net.ssl.HttpsURLConnection

// Re-encode only the chat copy. Leave the original and WebDAV bytes untouched.
private fun chatCopy(context: Context, photo: Uri): ByteArray {
    val source = android.graphics.ImageDecoder.createSource(context.contentResolver, photo)
    val bitmap = android.graphics.ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
        decoder.allocator = android.graphics.ImageDecoder.ALLOCATOR_SOFTWARE
        val size = info.size
        val scale = minOf(1f, 1920f / maxOf(size.width, size.height))
        decoder.setTargetSize((size.width * scale).toInt().coerceAtLeast(1),
            (size.height * scale).toInt().coerceAtLeast(1))
    }
    try {
        val buffer = java.io.ByteArrayOutputStream()
        for (quality in listOf(94,85,72,55,40)) {
            buffer.reset()
            check(bitmap.compress(android.graphics.Bitmap.CompressFormat.JPEG, quality, buffer))
            if (buffer.size() <= 2097152) return buffer.toByteArray()
        }
        error("图片过大")
    } finally { bitmap.recycle() }
}

private fun send(context: Context, photo: Uri, name: String, fields: List<String>, robot: Boolean): String {
    val (folder, user, password, hook) = fields
    val url = if (robot) {
        URL(robotEndpoint(hook) ?: return "请检查机器人 Key 或链接")
    } else {
        val base = davDirectory(folder) ?: return "请检查 WebDAV 目录"
        URL(base + Uri.encode(name))
    }
    val conn = url.openConnection() as HttpsURLConnection
    try {
        conn.instanceFollowRedirects = false
        conn.connectTimeout = 15000
        conn.readTimeout = 30000
        conn.doOutput = true
        if (robot) {
            val data = chatCopy(context, photo)
            val md5 = MessageDigest.getInstance("MD5").digest(data).joinToString("") { "%02x".format(it) }
            val image = JSONObject().put("base64", Base64.encodeToString(data, Base64.NO_WRAP)).put("md5", md5)
            val body = JSONObject().put("msgtype", "image").put("image", image).toString().toByteArray()
            conn.requestMethod = "POST"
            conn.setRequestProperty("Content-Type", "application/json")
            conn.setFixedLengthStreamingMode(body.size)
            conn.outputStream.use { it.write(body) }
        } else {
            conn.requestMethod = "PUT"
            conn.setRequestProperty("Content-Type", "image/jpeg")
            conn.setRequestProperty("If-None-Match", "*")
            if (user.isNotEmpty()) conn.setRequestProperty("Authorization", "Basic " +
                Base64.encodeToString("$user:$password".toByteArray(), Base64.NO_WRAP))
            val descriptor = context.contentResolver.openAssetFileDescriptor(photo, "r")
                ?: return "照片不可读，请重新拍摄"
            descriptor.use { file ->
                if (file.length == 0L) return "照片为空，请重新拍摄"
                if (file.length > 0) conn.setFixedLengthStreamingMode(file.length)
                else conn.setChunkedStreamingMode(65536)
                file.createInputStream().use { input ->
                    conn.outputStream.use { input.copyTo(it) }
                }
            }
        }
        if (!robot && conn.responseCode == 412) return "同名文件已存在，未覆盖"
        if (conn.responseCode !in 200..299) return "上传失败 HTTP ${conn.responseCode}"
        if (robot) {
            val code = JSONObject(conn.inputStream.bufferedReader().use { it.readText() }).getInt("errcode")
            if (code != 0) return "企业微信错误 $code"
        }
        return "上传成功"
    } finally { conn.disconnect() }
}

private fun SharedPreferences.fields() = List(4) { getString("field$it", "").orEmpty() }

private fun SharedPreferences.latestPhoto() = UploadSource(
    getString("uri", "").orEmpty(), getString("name", "").orEmpty(), getLong("bytes", -1L)
)

private fun isCurrentPhoto(context: Context, source: UploadSource): Boolean = runCatching {
    val uri = Uri.parse(source.uri)
    if (uri.scheme != "content" || uri.authority != "media" ||
        source != context.getSharedPreferences("upload", 0).latestPhoto()) return false
    val projection = arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE)
    context.contentResolver.query(uri, projection, null, null, null)?.use { cursor ->
        cursor.moveToFirst() && source.matches(cursor.getString(0), cursor.getLong(1))
    } == true
}.getOrDefault(false)

@Composable
fun Upload(close: () -> Unit) {
    val context = LocalContext.current
    val prefs = remember { context.getSharedPreferences("upload",0) }
    val labels = listOf("WebDAV HTTPS 目录","用户名","密码","企业微信机器人 Key 或链接")
    val fields = remember { prefs.fields().toMutableStateList() }
    val problem = invalidDestination(fields[0], fields[3])
    AlertDialog(onDismissRequest = close, title = { Text("上传设置") }, text = {
        Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            labels.forEachIndexed { i, label ->
                if (i == 0) SectionTitle("WebDAV · 原图")
                if (i == 3) SectionTitle("企业微信 · 压缩副本")
                OutlinedTextField(fields[i], { fields[i] = it }, modifier = Modifier.fillMaxWidth(),
                    singleLine = true, label = { Text(label) },
                    visualTransformation = if (i >= 2) PasswordVisualTransformation() else VisualTransformation.None)
            }
            if (problem != null) Text(problem, color = MaterialTheme.colorScheme.error)
            Text("清空目录或机器人 Key 可停用对应渠道。", style = MaterialTheme.typography.bodySmall)
        }
    }, confirmButton = {
        Button(enabled = problem == null, onClick = {
            val remembered = retainedSelection(prefs.getStringSet("channels", null), prefs.fields(), fields)
            val edit = prefs.edit().putStringSet("channels", remembered)
            fields.forEachIndexed { i, v -> edit.putString("field$i", v) }
            edit.apply()
            close()
        }) { Text("保存") }
    }, dismissButton = { TextButton(onClick = close) { Text("取消") } })
}

private val channelNames = mapOf("dav" to "WebDAV", "robot" to "企业微信")

class UploadTask : ViewModel() {
    var busy by mutableStateOf(false)
        private set
    var results by mutableStateOf(listOf<String>())
        private set

    fun reset() { if (!busy) results = emptyList() }

    internal fun start(context: Context, source: UploadSource, data: List<String>, targets: Set<String>) {
        if (busy || results.isNotEmpty() || targets.isEmpty()) return
        val prefs = context.getSharedPreferences("upload", 0)
        if (prefs.fields() != data || !uploadChannels(data[0], data[3]).containsAll(targets)) {
            results = listOf("上传设置已改变，请关闭后重新确认")
            return
        }
        busy = true
        val confirmed = targets.toSet()
        viewModelScope.launch {
            try {
                if (!withContext(Dispatchers.IO) { isCurrentPhoto(context, source) }) {
                    results = listOf("照片已删除、更名或不再可读，未上传。请重新拍摄。")
                    return@launch
                }
                prefs.edit().putStringSet("channels", confirmed).apply()
                deliverUploads(confirmed, sendOne = { target ->
                    withContext(Dispatchers.IO) {
                        if (!isCurrentPhoto(context, source)) "照片已变化，未上传"
                        else send(context, Uri.parse(source.uri), source.name, data, target == "robot")
                    }
                }) { target, message ->
                    results = results + "${channelNames[target]} · $message"
                }
            } finally { busy = false }
        }
    }
}

@Composable
fun ConfirmUpload(captureFailed: Boolean, settings: () -> Unit, close: () -> Unit) {
    val context = LocalContext.current
    val owner = androidx.compose.ui.platform.LocalView.current.findViewTreeViewModelStoreOwner()
    val task = remember(owner) { ViewModelProvider(checkNotNull(owner))[UploadTask::class.java] }
    val prefs = remember { context.getSharedPreferences("upload", 0) }
    val data = remember { prefs.fields() }
    val source = remember { prefs.latestPhoto() }
    val problem = invalidDestination(data[0], data[3])
    val available = uploadChannels(data[0], data[3])
    var choices by rememberSaveable {
        mutableStateOf(ArrayList(initialSelection(available, prefs.getStringSet("channels", null))))
    }
    val selected = available.intersect(choices.toSet())
    val busy = task.busy
    val finished = !busy && task.results.isNotEmpty()
    val hasPhoto = !captureFailed && source.name.isNotBlank() && source.uri.isNotBlank()
    fun dismiss() {
        if (!task.busy) { task.reset(); close() }
    }
    AlertDialog(onDismissRequest = { dismiss() }, title = {
        Text(when {
            busy -> "正在上传…"
            finished -> "上传结果"
            available.isEmpty() -> if (problem != null) "请检查上传设置" else "尚未配置上传渠道"
            captureFailed -> "最近一次拍摄未保存，请重新拍摄"
            !hasPhoto -> "请先拍摄照片"
            else -> "是否上传最近拍摄的照片？"
        })
    }, text = {
        Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (hasPhoto) Text(source.name)
            if (problem != null && !busy && !finished) Text(problem, color = MaterialTheme.colorScheme.error)
            if (available.isEmpty()) Text("长按「上传」可设置 WebDAV 或企业微信。")
            if (!busy && !finished && hasPhoto) {
                for (key in available) {
                    val checked = key in selected
                    val multiple = available.size > 1
                    Row(Modifier.fillMaxWidth().then(if (multiple) Modifier.toggleable(
                        value = checked, role = Role.Checkbox, onValueChange = {
                            choices = ArrayList(if (it) selected + key else selected - key)
                        }) else Modifier).heightIn(min = 56.dp), verticalAlignment = Alignment.CenterVertically) {
                        if (multiple) {
                            Checkbox(checked, onCheckedChange = null)
                            Spacer(Modifier.width(12.dp))
                        }
                        Column {
                            Text(channelNames.getValue(key), style = MaterialTheme.typography.titleSmall)
                            Text(if (key == "dav") "原图，可能包含位置信息" else "压缩副本，最长边 1920 像素",
                                style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
            }
            if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
            task.results.forEach { Text(it) }
        }
    }, confirmButton = {
        when {
            finished -> Button(onClick = { dismiss() }) { Text("完成") }
            available.isEmpty() -> Button(onClick = settings) { Text("去设置") }
            hasPhoto -> Button(enabled = !busy && selected.isNotEmpty(), onClick = {
                task.start(context.applicationContext, source, data, selected)
            }) { Text("确认上传") }
        }
    }, dismissButton = {
        if (!finished && !busy) TextButton(onClick = { dismiss() }) { Text(if (hasPhoto) "取消" else "关闭") }
    })
}
