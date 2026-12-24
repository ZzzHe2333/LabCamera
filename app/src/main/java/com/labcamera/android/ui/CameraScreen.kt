package com.labcamera.android.ui

import android.content.Intent
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.combinedClickable
import androidx.compose.material.icons.filled.*
import com.labcamera.android.camera.ratios
import android.location.LocationManager
import android.location.Location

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
import kotlinx.coroutines.launch
import kotlinx.coroutines.CancellationException
import com.labcamera.android.camera.bindQualityCamera
import com.labcamera.android.camera.CameraAdjustments
import java.time.Instant
import java.util.Locale

private val Background = Color(0xFF050506)
private val Panel = Color(0xFF1C2128)
private val Mint = Color(0xFFFFD352)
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
    var page by rememberSaveable { mutableStateOf("") }
    var expanded by remember { mutableStateOf(false) }
    var showHistory by rememberSaveable { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var cameraError by remember { mutableStateOf<String?>(null) }
    val front = settings.selfie
    val flash = settings.flash
    var fix by remember { mutableStateOf<Location?>(null) }
    fun update(value: CameraSettings) {
        settings = value
        repository.saveSettings(value)
        error = null
    }
    val permission = android.Manifest.permission.ACCESS_COARSE_LOCATION
    var allowed by remember { mutableStateOf(ContextCompat.checkSelfPermission(context, permission) == 0) }
    androidx.lifecycle.compose.LifecycleResumeEffect(Unit, lifecycleOwner = lifecycleOwner) {
        allowed = ContextCompat.checkSelfPermission(context, permission) == 0
        onPauseOrDispose { }
    }
    val request = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        allowed = it
        if (!it) {
            update(settings.copy(geo=false))
            error = "未授权位置，照片不带坐标"
        }
    }
    LaunchedEffect(settings.geo) {
        if (settings.geo && !allowed) request.launch(permission)
    }
    if (settings.geo && allowed) TrackLocation { fix = it }
    val state by capture.state.collectAsStateWithLifecycle()
    LaunchedEffect(state) {
        (state as? CaptureState.Saved)?.photo?.let {
            context.getSharedPreferences("upload",0).edit().putString("uri",it.uri.toString())
                .putString("name",it.displayName).apply()
        }
    }

    // The controller owns CameraX use cases and handles preview tap focus, pinch
    // zoom, viewport cropping, lifecycle release, and sensor rotation.
    val controller = remember(permissionGranted) {
        if (permissionGranted) LifecycleCameraController(context.applicationContext) else null
    }
    val preview = remember(permissionGranted) {
        if (permissionGranted) PreviewView(context).apply {
            // Keep the transformed camera texture inside the current viewport.
            clipChildren = true
            addOnLayoutChangeListener { view, left, top, right, bottom, _, _, _, _ ->
                view.clipBounds = android.graphics.Rect(0, 0, right - left, bottom - top)
            }
            scaleType = PreviewView.ScaleType.FILL_CENTER
            implementationMode = PreviewView.ImplementationMode.COMPATIBLE
        } else null
    }
    var initialized by remember(controller) { mutableStateOf(false) }
    var activeExtension by remember(controller) { mutableStateOf(false) }
    var bindingNote by remember(controller) { mutableStateOf<String?>(null) }
    val bindingScope = rememberCoroutineScope()
    DisposableEffect(controller, preview, lifecycleOwner, settings.fast, front, settings.extension) {
        if (controller != null && preview != null) {
            initialized = false
            activeExtension = false
            bindingNote = null
            cameraError = null
            // Wait for CameraX and the optional OEM extension before attaching the preview.
            val job = bindingScope.launch {
                try {
                    val result = bindQualityCamera(context, controller, preview, lifecycleOwner,
                        front, settings.fast, flash, settings.extension)
                    activeExtension = result.extensionActive
                    bindingNote = result.message
                    initialized = true
                } catch (cancel: CancellationException) {
                    throw cancel
                } catch (e: Exception) {
                    cameraError = "相机无法启动：${e.cause?.message ?: e.message}"
                }
            }
            onDispose {
                job.cancel()
                initialized = false
                preview.controller = null
                controller.unbind()
            }
        } else {
            onDispose { }
        }
    }
    LaunchedEffect(initialized, flash, front) {
        if (initialized && controller != null) {
            if (flash != ImageCapture.FLASH_MODE_OFF && controller.cameraInfo?.hasFlashUnit() != true) {
                update(settings.copy(flash=ImageCapture.FLASH_MODE_OFF))
                error = "当前镜头不支持闪光灯"
            } else controller.imageCaptureFlashMode = flash
        }
    }
    val stream = preview?.previewStreamState?.observeAsState(PreviewView.StreamState.IDLE)?.value
    val zoom = controller?.zoomState?.observeAsState()?.value
    val busy = state is CaptureState.Saving
    val ready = initialized && stream == PreviewView.StreamState.STREAMING && cameraError == null
    val tuning = remember(controller, preview, ready, activeExtension, flash, settings.ratio, front, settings.fast, settings.extension) {
        if (ready && controller != null && preview != null)
            runCatching { CameraAdjustments(controller, preview, ContextCompat.getMainExecutor(context),
                activeExtension, flash == ImageCapture.FLASH_MODE_OFF) }.getOrNull()
        else null
    }
    DisposableEffect(tuning) {
        if (settings.lowLight && tuning?.boostSupported == true) tuning.setBoost(true)
        onDispose { tuning?.close() }
    }
    LaunchedEffect(tuning, tuning?.pending, tuning?.focusLocked) { tuning?.restoreGesturesIfNeeded() }
    val validId = FileNameGenerator.validId(id)
    val isDialog = editing || page.isNotEmpty() || showHistory || expanded
    val canShoot = ready && validId && !busy && !isDialog && tuning?.pending != true
    fun shoot(): Boolean {
        if (!canShoot || controller == null) return false
        error = null
        repository.saveId(id)
        val location = fix?.takeIf { allowed && settings.geo &&
            android.os.SystemClock.elapsedRealtimeNanos() - it.elapsedRealtimeNanos in 0L..120000000000L }
        if (settings.geo && location == null) android.widget.Toast.makeText(context,"暂无定位，本张不带坐标",android.widget.Toast.LENGTH_SHORT).show()
        capture.capture(controller, id, settings, location)
        return true
    }
    SideEffect { registerShutter(if (canShoot) ({ shoot() }) else null) }
    DisposableEffect(Unit) { onDispose { registerShutter(null) } }

    fun switchCamera() {
        if (controller == null || busy || !initialized) return
        val desired = if (front) CameraSelector.DEFAULT_BACK_CAMERA else CameraSelector.DEFAULT_FRONT_CAMERA
        try {
            if (!controller.hasCamera(desired)) { error = "此设备没有可用的另一侧摄像头"; return }
            update(settings.copy(selfie=!front, flash=ImageCapture.FLASH_MODE_OFF))
        } catch (e: Exception) { error = "切换失败" }
    }
    fun cycleRatio() {
        if (!busy) update(settings.copy(ratio = (settings.ratio + 1) % ratios.size))
    }
    fun album() {
        runCatching {
            context.startActivity(Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, Intent.CATEGORY_APP_GALLERY))
        }.recoverCatching {
            context.startActivity(Intent(Intent.ACTION_VIEW, android.provider.MediaStore.Images.Media.EXTERNAL_CONTENT_URI))
        }.onFailure { error = "未找到系统相册" }
    }

    val status = error ?: cameraError ?: when (val s = state) {
        is CaptureState.Saving -> "正在处理并保存照片…"
        is CaptureState.Saved -> "已保存 · ${s.photo.displayName} · ${s.photo.width}×${s.photo.height}" + if (s.photo.downsampled) "（内存保护，已降低分辨率）" else ""
        is CaptureState.Failed -> "保存失败：${s.reason}"
        CaptureState.Idle -> if (!validId) "请先输入实验编号" else if (!ready) "等待相机就绪…" else bindingNote ?: if (tuning?.focusLocked == true) "对焦已锁定 · 音量键拍摄" else "轻点对焦 · 双指缩放 · 音量键拍摄"
    }

    @OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
    @Composable
    fun Header() {
        Box(Modifier.fillMaxWidth(), contentAlignment=Alignment.Center) {
            Text(id.ifEmpty { "输入编号" },Modifier.align(Alignment.CenterStart).fillMaxWidth(.38f)
                .clickable { editing=true }.padding(vertical=12.dp),maxLines=1,overflow=TextOverflow.Ellipsis)
            IconButton(onClick={expanded=!expanded},enabled=!busy) {
                Icon(if(expanded) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown,"功能区",
                    Modifier.background(Panel,CircleShape).padding(4.dp))
            }
            Text(ratios[settings.ratio] + if(settings.geo) " · 定位" else "",
                Modifier.align(Alignment.CenterEnd).combinedClickable(
                    enabled = !busy,
                    onLongClickLabel = "设置比例",
                    onLongClick = { expanded = false; page = "比例" },
                    onClick = { cycleRatio() }
                ).padding(horizontal = 12.dp, vertical = 14.dp),color=Mint)
        }
    }
    if (expanded) androidx.activity.compose.BackHandler { expanded=false }
    @OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
    @Composable
    fun Tray() {
        val names = listOf("闪光灯","比例","位置","快拍","网格","装扮","预设","上传","设置","专业")
        val values = listOf(listOf("自动","开","关")[flash],ratios[settings.ratio],
            if(settings.geo) "开" else "关",if(settings.fast) "开" else "关",if(settings.grid) "开" else "关")
        Column(Modifier.fillMaxWidth().background(Panel.copy(alpha=.97f),RoundedCornerShape(22.dp))
            .verticalScroll(rememberScrollState()).padding(10.dp)) {
            names.chunked(3).forEach { group ->
                Row {
                    group.forEach { name ->
                        val i = names.indexOf(name)
                        fun detail() { expanded=false; page=name }
                        Box(Modifier.weight(1f).padding(3.dp).background(Color.White.copy(.07f),RoundedCornerShape(16.dp))
                            .combinedClickable(onLongClick={detail()},onClick={
                                when(i) {
                                    0 -> update(settings.copy(flash=(flash+1)%3))
                                    1 -> cycleRatio()
                                    2 -> update(settings.copy(geo=!settings.geo))
                                    3 -> update(settings.copy(fast=!settings.fast))
                                    4 -> update(settings.copy(grid=!settings.grid))
                                    else -> detail()
                                }
                            }).height(60.dp),contentAlignment=Alignment.Center) {
                            Text(name + (values.getOrNull(i)?.let { "  $it" } ?: ""),
                                color=if(i<5 && values[i]!="关") Mint else Color.White,fontSize=14.sp)
                        }
                    }
                }
            }
        }
    }

    @Composable
    fun Viewfinder(modifier: Modifier) {
        BoxWithConstraints(modifier, contentAlignment = Alignment.Center) {
            val r = listOf(4f/3,16f/9,1f)[settings.ratio]
            val aspect = if (LocalConfiguration.current.orientation == android.content.res.Configuration.ORIENTATION_LANDSCAPE) r else 1f/r
            val width = minOf(maxWidth, maxHeight * aspect)
            val height = width / aspect
            Box(Modifier.size(width, height).clipToBounds().background(Color.Black)) {
                if (preview != null) {
                    AndroidView(factory = { preview }, modifier = Modifier.fillMaxSize().clipToBounds())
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
            Spacer(Modifier.width(78.dp))
            TextButton(enabled = ready && tuning?.focusLocked != true && tuning?.pending != true, onClick = {
                zoom?.let { controller?.setZoomRatio(1f.coerceIn(it.minZoomRatio, it.maxZoomRatio)) }
            }) { Text(String.format(Locale.ROOT, "%.1f×", zoom?.zoomRatio ?: 1f)) }
            TextButton(enabled = initialized && !busy, onClick = { switchCamera() }) { Text(if (front) "前置 ↻" else "后置 ↻") }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick=::album,modifier=Modifier.size(56.dp).background(Panel,CircleShape)) {
                Canvas(Modifier.size(26.dp).semantics { contentDescription = "打开相册" }) {
                    val u=size.width/24f
                    drawRoundRect(Color.White,cornerRadius=androidx.compose.ui.geometry.CornerRadius(4*u),
                        style=androidx.compose.ui.graphics.drawscope.Stroke(1.7f*u))
                    drawCircle(Color.White,2*u,Offset(7*u,7*u))
                    val points=listOf(2f to 19f,9f to 12f,13f to 16f,17f to 11f,23f to 17f)
                    drawPoints(points.map { Offset(it.first*u,it.second*u) },
                        androidx.compose.ui.graphics.PointMode.Polygon,Color.White,1.7f*u)
                }
            }
            // Material icon button supplies accessibility role and disabled state.
            IconButton(onClick = { shoot() }, enabled = canShoot, modifier = Modifier.semantics { contentDescription="拍照" }.size(76.dp)
                .border(2.dp, if (canShoot) Color.White else Muted.copy(alpha = .5f), CircleShape)) {
                if (busy) CircularProgressIndicator(Modifier.size(34.dp), color = Mint, strokeWidth = 3.dp)
                else Box(Modifier.size(60.dp).background(if (canShoot) Color.White else Muted.copy(alpha = .3f), CircleShape),
                    contentAlignment = Alignment.Center) {
                    Spacer(Modifier.size(1.dp))
                }
            }
            IconButton(onClick={editing=true},modifier=Modifier.size(56.dp).background(Panel,CircleShape)) {
                Icon(Icons.Default.Edit,"改编号")
            }
        }
        Text(status, Modifier.fillMaxWidth().padding(top = 4.dp), style = MaterialTheme.typography.bodySmall,
            color = if (error != null || cameraError != null || state is CaptureState.Failed) MaterialTheme.colorScheme.error else Muted,
            maxLines = 3, overflow = TextOverflow.Ellipsis)
        Text(FileNameGenerator.DIRECTORY,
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
            val finder = subcompose("viewfinder") { Box { Viewfinder(Modifier.fillMaxSize()); if(expanded) Tray() } }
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

    if (editing) IdDialog(id, { showHistory=true }, onDismiss = { editing = false }, onApply = {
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
                        editing=false
                        id = item
                        repository.saveId(item)
                        showHistory = false
                    }.padding(vertical = 14.dp), maxLines = 2, overflow = TextOverflow.Ellipsis)
                    HorizontalDivider()
                }
            }
        }, confirmButton = { TextButton(onClick = { showHistory = false }) { Text("关闭") } })
    when(page) {
        "" -> Unit
        "更新" -> UpdateDialog { page="设置" }
        "上传" -> Upload { page="" }
        "专业" -> ProfessionalDialog(settings, tuning, ready, activeExtension, bindingNote,
            onChange = ::update, close = { page="" })
        "预设" -> Presets(repository,settings,{update(it);page=""}) {page=""}
        else -> SettingsDialog(page,{page=it},settings,{page=""}) {
            update(it)
            page=""
        }
    }
}

@Composable
private fun IdDialog(current: String, history: () -> Unit, onDismiss: () -> Unit, onApply: (String) -> Unit) {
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
            Row {
                TextButton(onClick={draft=""}) { Text("清空") }
                TextButton(onClick=history) { Text("历史") }
            }
            Text(if (valid) FileNameGenerator.safeId(draft) + "_001.jpg" else "编号不能为空，最多120个字符",
                color = Muted, style = MaterialTheme.typography.bodySmall)
        }
    }, confirmButton = { Button(onClick = { onApply(draft.trim()) }, enabled = valid) { Text("确定") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("取消") } })
}

@Composable
private fun SettingsDialog(page: String, navigate: (String)->Unit, current: CameraSettings, onDismiss: () -> Unit, onApply: (CameraSettings) -> Unit) {
    var draft by remember { mutableStateOf(current) }
    AlertDialog(onDismissRequest = onDismiss, title = { Text(page) }, text = {
        Column(Modifier.heightIn(max = 500.dp).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(7.dp)) {
            val all = page=="设置"
            if (all) Row {
                TextButton(onClick={navigate("专业")}) { Text("专业拍摄") }
                TextButton(onClick={navigate("更新")}) { Text("更新  ·  v" + com.labcamera.android.BuildConfig.VERSION_NAME) }
            }
            if (all) Row {
                TextButton(onClick={navigate("上传")}) {Text("上传配置")}
                TextButton(onClick={navigate("预设")}) {Text("管理预设")}
            }
            if (all || page=="闪光灯") {
                Text("闪光灯")
                Row { listOf("自动","打开","关闭").forEachIndexed { i,v ->
                    FilterChip(draft.flash==i,{draft=draft.copy(flash=i)},{Text(v)})
                } }
            }
            if (all || page=="比例") {
                Text("照片比例")
                Row { ratios.forEachIndexed { i,v ->
                    FilterChip(draft.ratio==i,{draft=draft.copy(ratio=i)},{Text(v)})
                } }
            }
            if (all || page=="位置") SettingSwitch("写入大致位置",draft.geo){ draft=draft.copy(geo=it) }
            if (all || page=="快拍") {
                SettingSwitch("快速拍照",draft.fast){ draft=draft.copy(fast=it) }
                Text("关闭后优先画质及设备可用的高分辨率；拍摄可能较慢。", color = Muted,
                    style = MaterialTheme.typography.bodySmall)
            }
            if (all || page=="网格") SettingSwitch("九宫格",draft.grid){ draft=draft.copy(grid=it) }
            if (all || page=="装扮") {
            SettingSwitch("照片框",draft.frame){draft=draft.copy(frame=it)}
            if (draft.frame) {
                Palette("边框颜色",draft.edge){draft=draft.copy(edge=it)}
                Text("粗细 · ${draft.thickness}")
                Slider(draft.thickness.toFloat(),{ draft=draft.copy(thickness=it.toInt()) },valueRange=1f..20f,steps=18)
            }
            SettingSwitch("编号水印",draft.mark){draft=draft.copy(mark=it)}
            Palette("文字颜色",draft.ink){draft=draft.copy(ink=it)}
            Palette("背景颜色",draft.paper){draft=draft.copy(paper=it)}
            Text("水印位置", fontWeight = FontWeight.SemiBold)
            for (row in Corner.entries.chunked(2)) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    for (corner in row) FilterChip(selected = draft.corner == corner,
                        onClick = { draft = draft.copy(corner = corner) }, label = { Text(corner.label) })
                }
            }
            Text("字体大小 · ${String.format(Locale.ROOT, "%.1f", draft.fontPercent)}%")
            Slider(draft.fontPercent, { draft = draft.copy(fontPercent = it) }, valueRange = 2f..8f)
            SettingSwitch("显示背景", draft.background) { draft = draft.copy(background = it) }
            Text("背景不透明度 · ${draft.opacity}%")
            Slider(draft.opacity.toFloat(), { draft = draft.copy(opacity = it.toInt()) }, valueRange = 0f..100f,
                enabled = draft.background)
            SettingSwitch("附加拍摄时间", draft.date) { draft = draft.copy(date = it) }
            }
            if (all) {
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
            }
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

@Composable
private fun Palette(label:String, selected:Int, choose:(Int)->Unit) {
    Text(label)
    Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween) {
        listOf(0xffffffff,0xff000000,0xff9756ff,0xffff5050,0xffffd352,0xff50dc98,0xff429aff).forEach {
            Box(Modifier.size(32.dp).border(if(it.toInt()==selected) 3.dp else 1.dp,
                if(it.toInt()==selected) Mint else Muted,CircleShape).padding(5.dp)
                .background(Color(it.toInt()),CircleShape).clickable { choose(it.toInt()) })
        }
    }
}

@Composable
private fun Presets(repo: SettingsRepository, current: CameraSettings, use:(CameraSettings)->Unit, close:()->Unit) {
    var names by remember { mutableStateOf(repo.names()) }
    var default by remember { mutableStateOf(repo.defaultName()) }
    var input by remember { mutableStateOf("") }
    AlertDialog(onDismissRequest=close,title={Text("拍摄预设")},text={
        Column(Modifier.verticalScroll(rememberScrollState())) {
            OutlinedTextField(input,{input=it.take(32)},singleLine=true,label={Text("预设名称")})
            TextButton(enabled=input.isNotBlank(),onClick={
                repo.saveSettings(current,input.trim())
                names=repo.names()
                input=""
            }) { Text(if(input.trim() in names) "覆盖同名预设" else "保存当前参数") }
            TextButton(onClick={repo.startup("");default=""}) {
                Text(if(default=="") "✓ 启动时恢复上次参数" else "恢复上次参数")
            }
            names.forEach { name ->
                Text(name)
                Row {
                    TextButton(onClick={use(repo.settings(name))}) { Text("使用") }
                    TextButton(onClick={repo.startup(name);default=name}) { Text(if(default==name) "✓ 默认" else "设默认") }
                    TextButton(onClick={repo.remove(name);names=repo.names();default=repo.defaultName()}) { Text("删除") }
                }
            }
        }
    },confirmButton={TextButton(onClick=close){Text("完成")}})
}

@Composable
private fun TrackLocation(change:(Location?)->Unit) {
    val context = LocalContext.current
    val owner = LocalLifecycleOwner.current
    androidx.lifecycle.compose.LifecycleResumeEffect(Unit, lifecycleOwner = owner) {
        val manager = context.getSystemService(LocationManager::class.java)
        val listener = object : android.location.LocationListener {
            override fun onLocationChanged(location: Location) = change(location)
            override fun onProviderEnabled(provider:String) {}
            override fun onProviderDisabled(provider:String) = change(null)
            @Deprecated("Legacy")
            override fun onStatusChanged(provider:String,status:Int,extras:android.os.Bundle?) {}
        }
        if (ContextCompat.checkSelfPermission(context, android.Manifest.permission.ACCESS_COARSE_LOCATION)
            == android.content.pm.PackageManager.PERMISSION_GRANTED) {
            runCatching { manager?.requestLocationUpdates(LocationManager.NETWORK_PROVIDER,10000L,5f,listener) }
        }
        onPauseOrDispose {
            manager?.removeUpdates(listener)
            change(null)
        }
    }
}
