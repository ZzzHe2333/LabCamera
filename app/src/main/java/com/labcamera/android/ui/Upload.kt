package com.labcamera.android.ui

import android.content.Context
import android.net.Uri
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

private fun send(context: Context, photo: Uri, name: String, fields: List<String>, robot: Boolean): String {
    val (folder, user, password, hook) = fields
    val url = if (robot) {
        val key = hook.trim().removePrefix("https://qyapi.weixin.qq.com/cgi-bin/webhook/send?key=")
        if (!key.matches(Regex("[A-Za-z0-9_-]+"))) return "请检查机器人 Key 或链接"
        URL("https://qyapi.weixin.qq.com/cgi-bin/webhook/send?key=$key")
    } else {
        val base = URL(folder.trim().trimEnd('/') + "/")
        if (base.protocol != "https" || base.userInfo != null || base.query != null || base.ref != null)
            return "请输入 HTTPS 目录地址，账号单独填写"
        URL(base.toString() + Uri.encode(name))
    }
    val conn = url.openConnection() as HttpsURLConnection
    try {
        conn.instanceFollowRedirects = false
        conn.connectTimeout = 15000
        conn.readTimeout = 30000
        conn.doOutput = true
        context.contentResolver.openInputStream(photo)!!.use { input ->
            if (robot) {
                val bytes = java.io.ByteArrayOutputStream()
                val buf = ByteArray(8192)
                while (true) {
                    val n = input.read(buf)
                    if (n < 0) break
                    if (bytes.size() + n > 2097152) return "图片超过 2 MB，请用 WebDAV 或降低 JPEG 质量"
                    bytes.write(buf, 0, n)
                }
                val data = bytes.toByteArray()
                val md5 = MessageDigest.getInstance("MD5").digest(data).joinToString("") { "%02x".format(it) }
                val image = JSONObject().put("base64", Base64.encodeToString(data, Base64.NO_WRAP)).put("md5",md5)
                conn.requestMethod = "POST"
                conn.setRequestProperty("Content-Type","application/json")
                conn.outputStream.use { it.write(JSONObject().put("msgtype","image").put("image",image).toString().toByteArray()) }
            } else {
                conn.requestMethod = "PUT"
                conn.setRequestProperty("Content-Type","image/jpeg")
                conn.setRequestProperty("If-None-Match","*")
                if (user.isNotEmpty()) conn.setRequestProperty("Authorization","Basic " +
                    Base64.encodeToString("$user:$password".toByteArray(), Base64.NO_WRAP))
                context.contentResolver.openAssetFileDescriptor(photo,"r")?.use {
                    if (it.length >= 0) conn.setFixedLengthStreamingMode(it.length)
                }
                conn.outputStream.use { input.copyTo(it) }
            }
        }
        if (conn.responseCode !in 200..299) return "上传失败 HTTP ${conn.responseCode}"
        if (robot) {
            val code = JSONObject(conn.inputStream.bufferedReader().use { it.readText() }).getInt("errcode")
            if (code != 0) return "企业微信错误 $code"
        }
        return "上传成功"
    } finally { conn.disconnect() }
}

@Composable
fun Upload(close: () -> Unit) {
    val context = LocalContext.current
    val prefs = remember { context.getSharedPreferences("upload",0) }
    val labels = listOf("WebDAV HTTPS 目录","用户名","密码","企业微信机器人 Key 或链接")
    val fields = remember { labels.indices.map { prefs.getString("field$it","").orEmpty() }.toMutableStateList() }
    val name = prefs.getString("name","").orEmpty()
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    var result by remember { mutableStateOf("") }
    fun save() {
        val edit = prefs.edit()
        fields.forEachIndexed { i,v -> edit.putString("field$i",v) }
        edit.apply()
    }
    fun upload(robot: Boolean) {
        val data = fields.toList()
        val uri = Uri.parse(prefs.getString("uri","").orEmpty())
        busy = true
        result = "上传中…"
        scope.launch {
            result = withContext(Dispatchers.IO) {
                runCatching { send(context,uri,name,data,robot) }.getOrDefault("失败，请检查照片、地址及网络")
            }
            busy = false
        }
    }
    AlertDialog(onDismissRequest = { if (!busy) close() }, title = { Text("上传最近拍摄") }, text = {
        Column(Modifier.verticalScroll(rememberScrollState())) {
            Text(name.ifEmpty { "请先拍摄照片" })
            Text("原图可能含位置。点发送将直接上传至对应目录或群聊。")
            labels.forEachIndexed { i,label ->
                OutlinedTextField(fields[i],{fields[i]=it},enabled=!busy,singleLine=true,label={Text(label)},
                    visualTransformation=if(i>=2) PasswordVisualTransformation() else VisualTransformation.None)
                if (i>=2) TextButton(onClick={upload(i==3)},enabled=!busy && name.isNotEmpty()) {
                    Text(if(i==2) "发送到 WebDAV" else "发送到企业微信群")
                }
            }
            Text(result)
        }
    },confirmButton={ TextButton(onClick={save();close()},enabled=!busy){Text("保存配置")} },
        dismissButton={ TextButton(onClick=close,enabled=!busy){Text("关闭")} })
}
