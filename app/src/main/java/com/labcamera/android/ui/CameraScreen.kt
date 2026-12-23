package com.labcamera.android.ui

import android.content.Intent
import android.net.Uri
import android.provider.Settings as AndroidSettings
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageCapture
import androidx.camera.view.CameraController
import androidx.camera.view.LifecycleCameraController
import androidx.camera.view.PreviewView
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.livedata.observeAsState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.layout.SubcomposeLayout
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.labcamera.android.camera.CaptureCoordinator
import com.labcamera.android.camera.CaptureState
import com.labcamera.android.data.CameraSettings
import com.labcamera.android.data.Corner
import com.labcamera.android.data.NamePattern
import com.labcamera.android.data.SettingsRepository
import com.labcamera.android.storage.FileNameGenerator
import com.labcamera.android.watermark.WatermarkRenderer
import kotlinx.coroutines.delay
import java.time.Instant
import java.util.Locale

private val Background = Color(0xFF101216)
private val Panel = Color(0xFF1C2128)
private val Mint = Color(0xFFB9E0D0)
private val Muted = Color(0xFFA9B6BF)

@Composable
fun LabTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = darkColorScheme(primary = Mint, onPrimary = Color(0xFF15352B),
            secondary = Color(0xFF9BC4B8), background = Background, surface = Panel,
            onSurface = Color(0xFFF1F5F6), onBackground = Color(0xFFF1F5F6),
            surfaceVariant = Color(0xFF29333C), onSurfaceVariant = Muted),
        content = content
    )
}

@Composable
fun CameraScreen(
    permissionGranted: Boolean,
    permissionRequested: Boolean,
    onRequestPermission: () -> Unit,
    repository: SettingsRepository,
    capture: CaptureCoordinator,
    registerShutter: ((() -> Boolean)?) -> Unit
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    var id by rememberSaveable { mutableStateOf(repository.currentId()) }
    var settings by remember { mutableStateOf(repository.settings()) }
    var editing by rememberSaveable { mutableStateOf(false) }
    var showSettings by rememberSaveable { mutableStateOf(false) }
    var showHistory by rememberSaveable { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var cameraError by remember { mutableStateOf<String?>(null) }
    var flash by rememberSaveable { mutableIntStateOf(ImageCapture.FLASH_MODE_OFF) }
    var front by rememberSaveable { mutableStateOf(false) }
    val state by capture.state.collectAsStateWithLifecycle()
    var lastSaved by remember { mutableStateOf<CaptureState.Saved?>(null) }
    LaunchedEffect(state) { if (state is CaptureState.Saved) lastSaved = state as CaptureState.Saved }

    // The controller owns CameraX use cases and handles preview tap focus, pinch
    // zoom, viewport cropping, lifecycle release, and sensor rotation.
    val controller = remember(permissionGranted) {
        if (permissionGranted) LifecycleCameraController(context.applicationContext) else null
    }
    val preview = remember(permissionGranted) {
        if (permissionGranted) PreviewView(context).apply {
            scaleType = PreviewView.ScaleType.FILL_CENTER
            implementationMode = PreviewView.ImplementationMode.COMPATIBLE
        } else null
    }
    var initialized by remember(controller) { mutableStateOf(false) }
    DisposableEffect(controller, preview, lifecycleOwner) {
        if (controller != null && preview != null) {
            var disposed = false
            try {
                controller.setEnabledUseCases(CameraController.IMAGE_CAPTURE)
                controller.imageCaptureMode = ImageCapture.CAPTURE_MODE_MAXIMIZE_QUALITY
                controller.imageCaptureFlashMode = flash
                controller.cameraSelector = if (front) CameraSelector.DEFAULT_FRONT_CAMERA else CameraSelector.DEFAULT_BACK_CAMERA
                preview.controller = controller
                controller.bindToLifecycle(lifecycleOwner)
                controller.initializationFuture.addListener({
                    if (!disposed) {
                        runCatching { controller.initializationFuture.get() }
                            .onSuccess { initialized = true; cameraError = null }
                            .onFailure { cameraError = "相机初始化失败：${it.cause?.message ?: it.message}" }
                    }
                }, ContextCompat.getMainExecutor(context))
            } catch (e: Exception) {
                cameraError = "相机无法启动：${e.message}"
            }
            onDispose {
                disposed = true
                preview.controller = null
                controller.unbind()
            }
        } else {
            onDispose { }
        }
    }
    val stream = preview?.previewStreamState?.observeAsState(PreviewView.StreamState.IDLE)?.value
    val zoom = controller?.zoomState?.observeAsState()?.value
    val busy = state is CaptureState.Saving
    val ready = initialized && stream == PreviewView.StreamState.STREAMING && cameraError == null
    val validId = FileNameGenerator.validId(id)
    val isDialog = editing || showSettings || showHistory
    val canShoot = ready && validId && !busy && !isDialog
    fun shoot(): Boolean {
        if (!canShoot || controller == null) return false
        error = null
        repository.saveId(id)
        capture.capture(controller, id, settings)
        return true
    }
    SideEffect { registerShutter(if (canShoot) ({ shoot() }) else null) }
    DisposableEffect(Unit) { onDispose { registerShutter(null) } }

    fun switchCamera() {
        if (controller == null || busy || !initialized) return
        val desired = if (front) CameraSelector.DEFAULT_BACK_CAMERA else CameraSelector.DEFAULT_FRONT_CAMERA
        try {
            if (!controller.hasCamera(desired)) { error = "此设备没有可用的另一侧摄像头"; return }
            controller.imageCaptureFlashMode = ImageCapture.FLASH_MODE_OFF
            controller.cameraSelector = desired
            front = !front
            flash = ImageCapture.FLASH_MODE_OFF
            error = null
        } catch (e: Exception) { error = "切换摄像头失败：${e.message}" }
    }
    fun flashNext() {
        if (controller == null || busy || !initialized) return
        if (controller.cameraInfo?.hasFlashUnit() != true) { error = "当前摄像头不支持闪光灯"; return }
        flash = when (flash) {
            ImageCapture.FLASH_MODE_OFF -> ImageCapture.FLASH_MODE_AUTO
            ImageCapture.FLASH_MODE_AUTO -> ImageCapture.FLASH_MODE_ON
            else -> ImageCapture.FLASH_MODE_OFF
        }
        controller.imageCaptureFlashMode = flash
        error = null
    }
    fun openLast() {
        val photo = lastSaved?.photo ?: return
        runCatching {
            context.startActivity(Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(photo.uri, "image/jpeg")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            })
        }.onFailure { error = "未找到可打开照片的应用，请使用系统相册" }
    }

    val status = error ?: cameraError ?: when (val s = state) {
        is CaptureState.Saving -> "正在处理并保存照片…"
        is CaptureState.Saved -> "已保存 · ${s.photo.displayName}" + if (s.photo.downsampled) "（内存保护，已降低分辨率）" else ""
        is CaptureState.Failed -> "保存失败：${s.reason}"
        CaptureState.Idle -> if (!validId) "请先输入实验编号" else if (!ready) "等待相机就绪…" else "轻点对焦 · 双指缩放 · 音量键拍摄"
    }

    @Composable
    fun Header() {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("LAB CAMERA", fontWeight = FontWeight.Bold, fontSize = 13.sp, letterSpacing = 2.sp, color = Mint)
                Text("实验记录", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.SemiBold)
            }
            IconButton(onClick = { showSettings = true }) {
                Icon(Icons.Default.Settings, contentDescription = "水印与保存设置", tint = Mint)
            }
        }
        Row(Modifier.fillMaxWidth().background(Panel, RoundedCornerShape(14.dp))
            .clickable { editing = true }.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("实验编号", color = Muted, style = MaterialTheme.typography.labelMedium)
                Text(id.ifBlank { "点此输入编号" }, color = if (id.isBlank()) Muted else Color.White,
                    fontWeight = FontWeight.SemiBold, fontSize = 20.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
            TextButton(onClick = { showHistory = true }) { Text("历史") }
        }
    }

    @Composable
    fun Viewfinder(modifier: Modifier) {
        BoxWithConstraints(modifier, contentAlignment = Alignment.Center) {
            val aspect = if (LocalConfiguration.current.orientation == android.content.res.Configuration.ORIENTATION_LANDSCAPE) 4f / 3f else 3f / 4f
            val width = minOf(maxWidth, maxHeight * aspect)
            val height = width / aspect
            Box(Modifier.size(width, height).background(Color.Black, RoundedCornerShape(4.dp))) {
                if (preview != null) {
                    AndroidView(factory = { preview }, modifier = Modifier.fillMaxSize())
                    var now by remember { mutableStateOf(Instant.now()) }
                    LaunchedEffect(settings.date) {
                        if (settings.date) while (true) { now = Instant.now(); delay(1000) }
                    }
                    Canvas(Modifier.fillMaxSize()) {
                        if (settings.grid) {
                            for (i in 1..2) {
                                drawLine(Color.White.copy(alpha = .28f), Offset(size.width * i / 3, 0f), Offset(size.width * i / 3, size.height))
                                drawLine(Color.White.copy(alpha = .28f), Offset(0f, size.height * i / 3), Offset(size.width, size.height * i / 3))
                            }
                        }
                        drawIntoCanvas { c ->
                            WatermarkRenderer.draw(c.nativeCanvas, size.width, size.height,
                                WatermarkRenderer.label(id, settings, now), settings)
                        }
                    }
                    if (!ready) {
                        Box(Modifier.align(Alignment.Center).padding(12.dp).background(Background, RoundedCornerShape(12.dp)).padding(12.dp)) {
                            Text(cameraError ?: "正在启动相机", color = Muted)
                        }
                    }
                } else {
                    Column(Modifier.align(Alignment.Center).padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        Text("需要相机权限", style = MaterialTheme.typography.titleMedium)
                        Text("照片保存在手机本地", color = Muted)
                        Spacer(Modifier.height(10.dp))
                        Button(onClick = onRequestPermission) { Text("授权相机") }
                        if (permissionRequested) TextButton(onClick = {
                            context.startActivity(Intent(AndroidSettings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${context.packageName}")))
                        }) { Text("打开系统权限设置") }
                    }
                }
            }
        }
    }

    @Composable
    fun Controls() {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            TextButton(enabled = initialized && !busy, onClick = { flashNext() }) {
                Text("闪光灯 " + when (flash) { ImageCapture.FLASH_MODE_AUTO -> "自动"; ImageCapture.FLASH_MODE_ON -> "开"; else -> "关" })
            }
            TextButton(enabled = ready, onClick = {
                zoom?.let { controller?.setZoomRatio(1f.coerceIn(it.minZoomRatio, it.maxZoomRatio)) }
            }) { Text(String.format(Locale.ROOT, "%.1f×", zoom?.zoomRatio ?: 1f)) }
            TextButton(enabled = initialized && !busy, onClick = { switchCamera() }) { Text(if (front) "前置 ↻" else "后置 ↻") }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = { openLast() }, enabled = lastSaved != null) { Text("上张照片") }
            // Material icon button supplies accessibility role and disabled state.
            IconButton(onClick = { shoot() }, enabled = canShoot, modifier = Modifier.size(76.dp)
                .border(2.dp, if (canShoot) Mint else Muted.copy(alpha = .5f), CircleShape)) {
                if (busy) CircularProgressIndicator(Modifier.size(34.dp), color = Mint, strokeWidth = 3.dp)
                else Box(Modifier.size(60.dp).background(if (canShoot) Mint else Muted.copy(alpha = .3f), CircleShape),
                    contentAlignment = Alignment.Center) {
                    Text("拍摄", color = Background, fontWeight = FontWeight.Bold)
                }
            }
            TextButton(onClick = { editing = true }) { Text("改编号") }
        }
        Text(status, Modifier.fillMaxWidth().padding(top = 4.dp), style = MaterialTheme.typography.bodySmall,
            color = if (error != null || cameraError != null || state is CaptureState.Failed) MaterialTheme.colorScheme.error else Muted,
            maxLines = 3, overflow = TextOverflow.Ellipsis)
        Text("DCIM/LabCamera/" + if (validId) FileNameGenerator.safeId(id) else "编号",
            style = MaterialTheme.typography.labelSmall, color = Muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }

    Surface(color = Background, modifier = Modifier.fillMaxSize()) {
        // The three subcomposition slots remain stable during rotation, so
        // the PreviewView is not attached to two different AndroidView holders.
        SubcomposeLayout(Modifier.fillMaxSize().safeDrawingPadding().padding(horizontal = 14.dp, vertical = 8.dp)) { constraints ->
            val w = constraints.maxWidth
            val h = constraints.maxHeight
            val gap = 8.dp.roundToPx()
            val landscape = w > h && w > 580.dp.roundToPx()
            val sideWidth = if (landscape) minOf(290.dp.roundToPx(), w / 2) else w
            val header = subcompose("header") {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) { Header() }
            }.single().measure(Constraints.fixedWidth(sideWidth).copy(maxHeight = h))
            val controls = subcompose("controls") {
                Column { Controls() }
            }.single().measure(Constraints.fixedWidth(sideWidth).copy(maxHeight = (h - header.height - gap).coerceAtLeast(0)))
            val previewWidth = if (landscape) (w - sideWidth - gap).coerceAtLeast(0) else w
            val previewHeight = if (landscape) h else (h - header.height - controls.height - 2 * gap).coerceAtLeast(0)
            val finder = subcompose("viewfinder") { Viewfinder(Modifier.fillMaxSize()) }
                .single().measure(Constraints.fixed(previewWidth, previewHeight))
            layout(w, h) {
                if (landscape) {
                    finder.placeRelative(0, 0)
                    header.placeRelative(w - sideWidth, 0)
                    controls.placeRelative(w - sideWidth, (h - controls.height).coerceAtLeast(header.height))
                } else {
                    header.placeRelative(0, 0)
                    finder.placeRelative(0, header.height + gap)
                    controls.placeRelative(0, h - controls.height)
                }
            }
        }
    }

    if (editing) IdDialog(id, onDismiss = { editing = false }, onApply = {
        id = it
        repository.saveId(it)
        editing = false
        error = null
    })
    if (showHistory) AlertDialog(onDismissRequest = { showHistory = false }, title = { Text("最近编号") },
        text = {
            Column(Modifier.heightIn(max = 320.dp).verticalScroll(rememberScrollState())) {
                val recent = repository.history()
                if (recent.isEmpty()) Text("暂无历史编号")
                for (item in recent) {
                    Text(item, Modifier.fillMaxWidth().clickable {
                        id = item
                        repository.saveId(item)
                        showHistory = false
                    }.padding(vertical = 14.dp), maxLines = 2, overflow = TextOverflow.Ellipsis)
                    HorizontalDivider()
                }
            }
        }, confirmButton = { TextButton(onClick = { showHistory = false }) { Text("关闭") } })
    if (showSettings) SettingsDialog(settings, onDismiss = { showSettings = false }, onApply = {
        settings = it
        repository.saveSettings(it)
        showSettings = false
    })
}

@Composable
private fun IdDialog(current: String, onDismiss: () -> Unit, onApply: (String) -> Unit) {
    var draft by rememberSaveable { mutableStateOf(current) }
    val valid = FileNameGenerator.validId(draft)
    AlertDialog(onDismissRequest = onDismiss, title = { Text("输入实验编号") }, text = {
        Column {
            OutlinedTextField(value = draft, onValueChange = {
                if (it.length <= FileNameGenerator.MAX_ID_LENGTH && it.none { c -> Character.isISOControl(c) }) draft = it
            }, singleLine = true, label = { Text("实验编号") }, placeholder = { Text("例如 LAB-001#") },
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { if (valid) onApply(draft.trim()) }))
            Spacer(Modifier.height(8.dp))
            Text(if (valid) FileNameGenerator.safeId(draft) + "_001.jpg" else "编号不能为空，最多120个字符",
                color = Muted, style = MaterialTheme.typography.bodySmall)
        }
    }, confirmButton = { Button(onClick = { onApply(draft.trim()) }, enabled = valid) { Text("确定") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("取消") } })
}

@Composable
private fun SettingsDialog(current: CameraSettings, onDismiss: () -> Unit, onApply: (CameraSettings) -> Unit) {
    var draft by remember { mutableStateOf(current) }
    AlertDialog(onDismissRequest = onDismiss, title = { Text("拍摄设置") }, text = {
        Column(Modifier.heightIn(max = 500.dp).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(7.dp)) {
            Text("水印位置", fontWeight = FontWeight.SemiBold)
            for (row in Corner.entries.chunked(2)) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    for (corner in row) FilterChip(selected = draft.corner == corner,
                        onClick = { draft = draft.copy(corner = corner) }, label = { Text(corner.label) })
                }
            }
            Text("字体大小 · ${String.format(Locale.ROOT, "%.1f", draft.fontPercent)}%")
            Slider(draft.fontPercent, { draft = draft.copy(fontPercent = it) }, valueRange = 2f..8f)
            SettingSwitch("黑色背景", draft.background) { draft = draft.copy(background = it) }
            Text("背景不透明度 · ${draft.opacity}%")
            Slider(draft.opacity.toFloat(), { draft = draft.copy(opacity = it.toInt()) }, valueRange = 0f..100f,
                enabled = draft.background)
            SettingSwitch("附加拍摄时间", draft.date) { draft = draft.copy(date = it) }
            SettingSwitch("九宫格", draft.grid) { draft = draft.copy(grid = it) }
            HorizontalDivider()
            Text("文件命名", fontWeight = FontWeight.SemiBold)
            for (pattern in NamePattern.entries) {
                Row(Modifier.fillMaxWidth().clickable { draft = draft.copy(pattern = pattern) },
                    verticalAlignment = Alignment.CenterVertically) {
                    RadioButton(selected = draft.pattern == pattern, onClick = { draft = draft.copy(pattern = pattern) })
                    Text(pattern.label)
                }
            }
            Text("JPEG 质量 · ${draft.quality}%")
            Slider(draft.quality.toFloat(), { draft = draft.copy(quality = it.toInt()) }, valueRange = 80f..100f)
            Text("照片存入公共相册；应用完全离线。", color = Muted, style = MaterialTheme.typography.bodySmall)
        }
    }, confirmButton = { Button(onClick = { onApply(draft) }) { Text("保存") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("取消") } })
}

@Composable
private fun SettingSwitch(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.weight(1f))
        Switch(checked = checked, onCheckedChange = onChange)
    }
}
