package com.labcamera.android.ui

import android.content.Intent
import android.content.res.Configuration
import androidx.camera.view.RotationProvider
import com.labcamera.android.BuildConfig
import com.labcamera.android.camera.ShotOrientation
import com.labcamera.android.camera.LensChoice
import com.labcamera.android.camera.discoverLenses
import com.labcamera.android.camera.findLens
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.repeatOnLifecycle
import androidx.compose.foundation.selection.selectable
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextAlign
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

private val Background = Color(0xFF090A0D)
private val Panel = Color(0xFF1C1E24)
private val Gold = Color(0xFFFFD164)
private val Muted = Color(0xFFB9BDC7)

@Composable
fun LabTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = darkColorScheme(primary = Gold, onPrimary = Color(0xFF281D06),
            primaryContainer = Color(0xFF504021), onPrimaryContainer = Gold,
            secondaryContainer = Color(0xFF504021), onSecondaryContainer = Gold,
            surfaceContainerHigh = Panel, outlineVariant = Color(0xFF3B3D45),
            secondary = Color(0xFFFFDFA0), background = Background, surface = Panel,
            onSurface = Color(0xFFF1F5F6), onBackground = Color(0xFFF1F5F6),
            surfaceVariant = Color(0xFF303239), onSurfaceVariant = Muted),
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
    onOrientationChange: (ShotOrientation) -> Unit,
    registerShutter: ((() -> Boolean)?) -> Unit
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    var id by rememberSaveable { mutableStateOf(repository.currentId()) }
    var settings by remember { mutableStateOf(repository.settings()) }
    LaunchedEffect(settings.orientation) { onOrientationChange(settings.orientation) }
    val displayLandscape = LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE
    var deviceRotation by remember { mutableStateOf<Int?>(null) }
    if (permissionGranted && settings.orientation != ShotOrientation.SENSOR) {
        // CameraController rotates images with the device even when the Activity is locked.
        androidx.lifecycle.compose.LifecycleResumeEffect(Unit, lifecycleOwner = lifecycleOwner) {
            val provider = RotationProvider(context)
            val listener = RotationProvider.Listener { deviceRotation = it }
            provider.addListener(ContextCompat.getMainExecutor(context), listener)
            onPauseOrDispose {
                provider.removeListener(listener)
                deviceRotation = null
            }
        }
    }
    var editing by rememberSaveable { mutableStateOf(false) }
    var page by rememberSaveable { mutableStateOf("") }
    var expanded by remember { mutableStateOf(false) }
    var showHistory by rememberSaveable { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var cameraError by remember { mutableStateOf<String?>(null) }
    val front = settings.selfie
    val flash = settings.flash
    val lens = LensChoice(front, settings.cameraId, settings.physicalId)
    var lenses by remember(permissionGranted) { mutableStateOf(emptyList<LensChoice>()) }
    LaunchedEffect(permissionGranted) {
        if (permissionGranted) {
            try { lenses = discoverLenses(context) }
            catch (e: CancellationException) { throw e }
            catch (_: Exception) { lenses = emptyList() }
        }
    }
    val selected = lenses.findLens(front, lens.cameraId, lens.physicalId) ?: lens
    var fix by remember { mutableStateOf<Location?>(null) }
    fun update(value: CameraSettings) {
        settings = value
        repository.saveSettings(value)
        error = null
    }
    fun chooseLens(choice: LensChoice) {
        page = ""
        expanded = false
        if (choice.front == settings.selfie && choice.cameraId == settings.cameraId &&
            choice.physicalId == settings.physicalId) return
        update(settings.copy(selfie = choice.front, cameraId = choice.cameraId,
            physicalId = choice.physicalId, flash = ImageCapture.FLASH_MODE_OFF))
    }
    fun fallbackLens() {
        // A background recovery must not dismiss an unrelated upload, editor or update.
        if (settings.selfie != front || settings.cameraId != lens.cameraId ||
            settings.physicalId != lens.physicalId) return
        update(settings.copy(cameraId = "", physicalId = "", flash = ImageCapture.FLASH_MODE_OFF))
        error = "所选镜头无法启动，已恢复自动选择"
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
    // The controller owns CameraX use cases and handles preview tap focus, pinch
    // zoom, viewport cropping, lifecycle release, and sensor rotation.
    val controller = remember(permissionGranted, lens) {
        if (permissionGranted) LifecycleCameraController(context.applicationContext) else null
    }
    val preview = remember(permissionGranted, lens) {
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
                        lens, settings.fast, flash, settings.extension)
                    activeExtension = result.extensionActive
                    bindingNote = result.message
                    initialized = true
                } catch (cancel: CancellationException) {
                    throw cancel
                } catch (e: Exception) {
                    if (!lens.automatic) fallbackLens()
                    else cameraError = "相机无法启动：${e.cause?.message ?: e.message}"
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
    LaunchedEffect(controller, initialized, flash, front) {
        if (initialized && controller != null) {
            if (flash != ImageCapture.FLASH_MODE_OFF && controller.cameraInfo?.hasFlashUnit() != true) {
                update(settings.copy(flash=ImageCapture.FLASH_MODE_OFF))
                error = "当前镜头不支持闪光灯"
            } else controller.imageCaptureFlashMode = flash
        }
    }
    val stream = key(preview) {
        preview?.previewStreamState?.observeAsState(PreviewView.StreamState.IDLE)?.value
    }
    // Binding can succeed even if the vendor never delivers a preview frame.
    LaunchedEffect(controller, initialized, stream, lifecycleOwner, state is CaptureState.Saving) {
        if (initialized && !lens.automatic && stream != PreviewView.StreamState.STREAMING &&
            state !is CaptureState.Saving) {
            lifecycleOwner.lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
                delay(8000)
                if (preview?.previewStreamState?.value != PreviewView.StreamState.STREAMING) fallbackLens()
            }
        }
    }
    val zoom = key(controller) { controller?.zoomState?.observeAsState()?.value }
    val busy = state is CaptureState.Saving
    val ready = initialized && stream == PreviewView.StreamState.STREAMING && cameraError == null
    val tuning = remember(controller, preview, ready, activeExtension, flash, settings.ratio, front, settings.fast, settings.extension) {
        if (ready && controller != null && preview != null)
            runCatching { CameraAdjustments(controller, preview, ContextCompat.getMainExecutor(context),
                activeExtension, flash == ImageCapture.FLASH_MODE_OFF) }.getOrNull()
        else null
    }
    DisposableEffect(tuning) { onDispose { tuning?.close() } }
    LaunchedEffect(tuning, settings.lowLight) {
        if (tuning?.boostSupported == true && tuning.boostEnabled != settings.lowLight)
            tuning.setBoost(settings.lowLight)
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
        val correction = settings.orientation.correctionAtShutter(deviceRotation,
            preview?.display?.rotation ?: android.view.Surface.ROTATION_0, displayLandscape)
        capture.capture(controller, id, settings, location, correction)
        return true
    }
    SideEffect { registerShutter(if (canShoot) ({ shoot() }) else null) }
    DisposableEffect(Unit) { onDispose { registerShutter(null) } }

    fun switchCamera() {
        if (controller == null || busy || !initialized) return
        val desired = if (front) CameraSelector.DEFAULT_BACK_CAMERA else CameraSelector.DEFAULT_FRONT_CAMERA
        try {
            if (!controller.hasCamera(desired)) { error = "此设备没有可用的另一侧摄像头"; return }
            chooseLens(LensChoice(!front))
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
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Row(Modifier.weight(1f).heightIn(min = 48.dp).clip(CircleShape)
                .clickable { editing = true }.padding(horizontal = 8.dp),
                verticalAlignment = Alignment.CenterVertically) {
                Text("#", color = Gold, fontWeight = FontWeight.Bold, fontSize = 19.sp)
                Spacer(Modifier.width(6.dp))
                Text(id.ifEmpty { "输入编号" }, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    style = MaterialTheme.typography.titleSmall)
            }
            IconButton(onClick = { expanded = !expanded }, enabled = !busy) {
                Icon(if (expanded) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown,
                    if (expanded) "收起功能区" else "展开功能区",
                    Modifier.size(34.dp).background(if (expanded) Gold else Panel, CircleShape).padding(5.dp),
                    tint = if (expanded) Background else Color.White)
            }
            Row(Modifier.weight(1f).heightIn(min = 48.dp).clip(CircleShape).combinedClickable(
                enabled = !busy, onLongClickLabel = "设置比例",
                onLongClick = { expanded = false; page = "比例" }, onClick = { cycleRatio() }
            ).padding(end = 8.dp), horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically) {
                if (settings.geo) Icon(Icons.Default.LocationOn, "已开启位置", Modifier.size(18.dp), tint = Gold)
                Text(ratios[settings.ratio], Modifier.padding(start = 6.dp)
                    .border(1.dp, Gold.copy(.7f), RoundedCornerShape(7.dp))
                    .padding(horizontal = 9.dp, vertical = 3.dp), color = Gold,
                    style = MaterialTheme.typography.labelLarge, maxLines = 1)
            }
        }
    }

    if (expanded) androidx.activity.compose.BackHandler { expanded = false }

    @OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
    @Composable
    fun Tray() {
        val names = listOf("闪光灯","比例","位置","快拍","网格","装扮","预设","上传","设置","专业")
        val values = listOf(listOf("自动","开","关")[flash], ratios[settings.ratio],
            if (settings.geo) "开" else "关", if (settings.fast) "开" else "关", if (settings.grid) "开" else "关")
        val shape = RoundedCornerShape(22.dp)
        BoxWithConstraints(Modifier.fillMaxWidth().clip(shape).background(Panel.copy(.98f))
            .border(1.dp, Color.White.copy(.10f), shape)) {
            val columns = if (maxWidth >= 300.dp * maxOf(1f, LocalDensity.current.fontScale)) 5 else 2
            Column(Modifier.verticalScroll(rememberScrollState()).padding(8.dp)) {
                OrientationRow(settings.orientation) { update(settings.copy(orientation = it)) }
                Spacer(Modifier.height(6.dp))
                names.indices.toList().chunked(columns).forEachIndexed { row, indices ->
                    if (columns == 5 && row == 1) HorizontalDivider(Modifier.padding(8.dp))
                    Row(Modifier.fillMaxWidth()) {
                        for (i in indices) {
                            val name = names[i]
                            val value = values.getOrNull(i)
                            val active = value != null && value != "关"
                            fun detail() { expanded = false; page = name }
                            Column(Modifier.weight(1f).padding(2.dp).clip(RoundedCornerShape(14.dp))
                                .background(if (active) Gold.copy(.12f) else Color.White.copy(.04f))
                                .combinedClickable(onLongClickLabel = "设置$name", onLongClick = { detail() }, onClick = {
                                    when (i) {
                                        0 -> update(settings.copy(flash = (flash + 1) % 3))
                                        1 -> cycleRatio()
                                        2 -> update(settings.copy(geo = !settings.geo))
                                        3 -> update(settings.copy(fast = !settings.fast))
                                        4 -> update(settings.copy(grid = !settings.grid))
                                        names.indexOf("上传") -> { expanded = false; page = "确认上传" }
                                        else -> detail()
                                    }
                                }).padding(vertical = 10.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                ToolIcon(name, if (active) Gold else Color.White)
                                Text(name, style = MaterialTheme.typography.labelMedium)
                                if (value != null) Text(value, color = if (active) Gold else Muted,
                                    style = MaterialTheme.typography.labelSmall)
                            }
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
            val horizontal = when (settings.orientation) {
                ShotOrientation.SENSOR -> displayLandscape
                ShotOrientation.PORTRAIT -> false
                ShotOrientation.LANDSCAPE -> true
            }
            val aspect = if (horizontal) r else 1f/r
            val width = minOf(maxWidth, maxHeight * aspect)
            val height = width / aspect
            Box(Modifier.size(width, height).clipToBounds().background(Color.Black)) {
                if (preview != null) {
                    key(preview) { AndroidView(factory = { preview }, modifier = Modifier.fillMaxSize().clipToBounds()) }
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
        Box(Modifier.fillMaxWidth().heightIn(min = 48.dp), contentAlignment = Alignment.Center) {
            if (lenses.isNotEmpty()) {
                TextButton(onClick = { expanded = false; page = "镜头" },
                    enabled = !busy && tuning?.pending != true,
                    modifier = Modifier.align(Alignment.CenterStart).fillMaxWidth(.32f),
                    contentPadding = PaddingValues(horizontal = 2.dp)) {
                    Text(selected.shortName, maxLines = 1, overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false), color = if (selected.automatic) Muted else Gold)
                    Icon(Icons.Default.KeyboardArrowDown, "选择摄像头", Modifier.size(16.dp))
                }
            }
            TextButton(enabled = ready && tuning?.focusLocked != true && tuning?.pending != true,
                colors = ButtonDefaults.textButtonColors(containerColor = Panel),
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 4.dp),
                onClick = {
                    zoom?.let { controller?.setZoomRatio(1f.coerceIn(it.minZoomRatio, it.maxZoomRatio)) }
                }) { Text(String.format(Locale.ROOT, "%.1f×", zoom?.zoomRatio ?: 1f), fontWeight = FontWeight.Bold) }
            TextButton(enabled = initialized && !busy, onClick = { switchCamera() },
                modifier = Modifier.align(Alignment.CenterEnd)) {
                Text(if (front) "前置" else "后置", color = Muted, style = MaterialTheme.typography.labelMedium)
                Spacer(Modifier.width(4.dp))
                Icon(Icons.Default.Refresh, if (front) "切换到后置镜头" else "切换到前置镜头", Modifier.size(19.dp))
            }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick=::album,modifier=Modifier.size(54.dp).background(Panel,CircleShape).border(1.dp,Color.White.copy(.10f),CircleShape)) {
                Canvas(Modifier.size(22.dp).semantics { contentDescription = "打开相册" }) {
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
            IconButton(onClick = { shoot() }, enabled = canShoot, modifier = Modifier.semantics { contentDescription="拍照" }.size(80.dp)
                .border(3.dp, if (canShoot) Gold else Muted.copy(alpha = .5f), CircleShape)) {
                if (busy) CircularProgressIndicator(Modifier.size(34.dp), color = Gold, strokeWidth = 3.dp)
                else Box(Modifier.size(64.dp).background(if (canShoot) Color.White else Muted.copy(alpha = .3f), CircleShape),
                    contentAlignment = Alignment.Center) {
                    Spacer(Modifier.size(1.dp))
                }
            }
            IconButton(onClick={editing=true},modifier=Modifier.size(54.dp).background(Panel,CircleShape).border(1.dp,Color.White.copy(.10f),CircleShape)) {
                Icon(Icons.Default.Edit,"改编号")
            }
        }
        Text(status, Modifier.fillMaxWidth().padding(top = 10.dp), textAlign = TextAlign.Center, style = MaterialTheme.typography.bodySmall,
            color = if (error != null || cameraError != null || state is CaptureState.Failed) MaterialTheme.colorScheme.error else Muted,
            maxLines = 3, overflow = TextOverflow.Ellipsis)
        Text(FileNameGenerator.DIRECTORY, Modifier.fillMaxWidth(), textAlign = TextAlign.Center,
            style = MaterialTheme.typography.labelSmall, color = Muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }

    Surface(color = Background, modifier = Modifier.fillMaxSize()) {
        // The three subcomposition slots remain stable during rotation, so
        // the PreviewView is not attached to two different AndroidView holders.
        SubcomposeLayout(Modifier.fillMaxSize().safeDrawingPadding().padding(horizontal = 8.dp, vertical = 6.dp)) { constraints ->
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
        "镜头" -> AlertDialog(onDismissRequest = { page = "" },
            title = { Text("选择摄像头") }, text = {
                Column(Modifier.heightIn(max = 440.dp).verticalScroll(rememberScrollState())) {
                    for ((isFront, group) in lenses.groupBy { it.front }) {
                        SectionTitle(if (isFront) "前置" else "后置")
                        for (item in group) {
                            val checked = item == selected
                            Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp))
                                .background(if (checked) Gold.copy(.10f) else Color.Transparent)
                                .selectable(checked, enabled = !busy, role = Role.RadioButton,
                                    onClick = { chooseLens(item) }).padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically) {
                                RadioButton(checked, onClick = null)
                                Spacer(Modifier.width(12.dp))
                                Column(Modifier.weight(1f)) {
                                    Text(item.label, color = if (checked) Gold else Color.White)
                                    Text(item.details, style = MaterialTheme.typography.bodySmall, color = Muted)
                                }
                            }
                        }
                    }
                    Text("仅列出系统开放的前后摄像头。等效焦距为估算值，指定物理镜头时暂停厂商增强。",
                        Modifier.padding(top = 8.dp), style = MaterialTheme.typography.bodySmall, color = Muted)
                }
            }, confirmButton = { TextButton(onClick = { page = "" }) { Text("关闭") } })
        "确认上传" -> ConfirmUpload(captureFailed = state is CaptureState.Failed, settings = { page = "上传" }, close = { page = "" })
        "上传" -> Upload { page="" }
        "专业" -> ProfessionalDialog(settings, tuning, ready, activeExtension, bindingNote,
            onChange = ::update, close = { page="" })
        "预设" -> Presets(repository,settings,{update(it);page=""}) {page=""}
        else -> SettingsDialog(page,{page=it},settings,{page=""}) {
            // Keep the live lens if automatic recovery happened while settings were open.
            update(it.copy(selfie = settings.selfie, cameraId = settings.cameraId, physicalId = settings.physicalId))
            page=""
        }
    }
}

@Composable
private fun ToolIcon(name: String, tint: Color) {
    val icon = when (name) {
        "位置" -> Icons.Default.LocationOn
        "装扮" -> Icons.Default.Edit
        "预设" -> Icons.Default.Star
        "设置" -> Icons.Default.Settings
        else -> null
    }
    if (icon != null) {
        Icon(icon, null, Modifier.size(22.dp), tint = tint)
        return
    }
    Canvas(Modifier.size(22.dp)) {
        val u = size.width / 24f
        fun line(x: Int, y: Int, endX: Int, endY: Int) {
            drawLine(tint, Offset(x*u,y*u), Offset(endX*u,endY*u), 1.8f*u, StrokeCap.Round)
        }
        when (name) {
            "闪光灯" -> {
                val bolt = Path().apply {
                    moveTo(13*u, 1*u); lineTo(4*u, 14*u); lineTo(11*u, 14*u)
                    lineTo(10*u, 23*u); lineTo(20*u, 9*u); lineTo(13*u, 9*u); close()
                }
                drawPath(bolt, tint)
            }
            "比例", "网格" -> {
                val inset = if (name == "比例") 5*u else 2*u
                drawRoundRect(tint, Offset(2*u,inset), Size(20*u,24*u-2*inset),
                    CornerRadius(2*u), style = Stroke(1.7f*u))
                if (name == "网格") for (i in listOf(9,15)) {
                    line(i,2,i,22); line(2,i,22,i)
                }
            }
            "快拍" -> {
                drawCircle(tint, 8*u, Offset(12*u,14*u), style = Stroke(1.8f*u))
                line(10,2,14,2); line(18,8,20,6); line(12,14,15,10)
            }
            "上传" -> {
                line(12,3,12,15); line(7,8,12,3); line(12,3,17,8)
                line(4,15,4,20); line(4,20,20,20); line(20,20,20,15)
            }
            "专业" -> for (y in listOf(5,12,19)) {
                val x = if (y == 12) 16 else 8
                line(3,y,x-2,y); line(x+2,y,21,y)
                drawCircle(tint, 2*u, Offset(x*u,y*u), style = Stroke(1.8f*u))
            }
        }
    }
}

@Composable
internal fun SectionTitle(label: String) {
    Text(label, Modifier.padding(top = 6.dp), color = Gold,
        style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
}

@Composable
private fun IdDialog(current: String, history: () -> Unit, onDismiss: () -> Unit, onApply: (String) -> Unit) {
    var draft by rememberSaveable { mutableStateOf(current) }
    val valid = FileNameGenerator.validId(draft)
    AlertDialog(onDismissRequest = onDismiss, title = { Text("实验编号", fontWeight = FontWeight.SemiBold) }, text = {
        Column(Modifier.verticalScroll(rememberScrollState())) {
            OutlinedTextField(value = draft, onValueChange = {
                if (it.length <= FileNameGenerator.MAX_ID_LENGTH && it.none { c -> Character.isISOControl(c) }) draft = it
            }, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp),
                singleLine = true, leadingIcon = { Text("#", color = Gold, fontSize = 20.sp) }, placeholder = { Text("例如 LAB-001#") },
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { if (valid) onApply(draft.trim()) }))
            Spacer(Modifier.height(8.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                TextButton(onClick=history) { Text("最近编号") }
                TextButton(enabled = draft.isNotEmpty(), onClick={draft=""}) { Text("清空") }
            }
            Text(if (valid) "示例  " + FileNameGenerator.safeId(draft) + "_001.jpg"
                else "请输入有效编号，最多 ${FileNameGenerator.MAX_ID_LENGTH} 个字符",
                color = if (valid) Muted else MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.bodySmall)
        }
    }, confirmButton = { Button(onClick = { onApply(draft.trim()) }, enabled = valid) { Text("确定") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("取消") } })
}

@Composable
private fun OrientationRow(mode: ShotOrientation, change: (ShotOrientation) -> Unit) {
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(Gold.copy(.09f))
        .clickable(role = Role.Button, onClickLabel = "切换到${mode.next().label}") { change(mode.next()) }
        .heightIn(min = 48.dp).padding(horizontal = 12.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Text("拍摄方向", Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
        Text(mode.label, color = Gold, style = MaterialTheme.typography.labelLarge)
        Spacer(Modifier.width(8.dp))
        Icon(Icons.Default.Refresh, null, Modifier.size(18.dp), tint = Gold)
    }
}

@Composable
private fun AboutDialog(close: () -> Unit) {
    AlertDialog(onDismissRequest = close, title = { Text("关于 ZzzCamera") }, text = {
        Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("版本 v${BuildConfig.VERSION_NAME}", color = Muted)
            Text("本软件永久免费。", style = MaterialTheme.typography.titleMedium, color = Gold)
            Text("拍照、编号水印、保存照片和版本更新均可免费使用，无需订阅。")
        }
    }, confirmButton = { TextButton(onClick = close) { Text("返回设置") } })
}

@Composable
private fun SettingsDialog(page: String, navigate: (String)->Unit, current: CameraSettings, onDismiss: () -> Unit, onApply: (CameraSettings) -> Unit) {
    var draft by remember { mutableStateOf(current) }
    var detail by rememberSaveable { mutableStateOf("") }
    val scroll = rememberScrollState()
    when (detail) {
        "更新" -> { UpdateDialog { detail = "" }; return }
        "关于" -> { AboutDialog { detail = "" }; return }
    }
    AlertDialog(onDismissRequest = onDismiss, title = { Text(page) }, text = {
        Column(Modifier.heightIn(max = 500.dp).verticalScroll(scroll),
            verticalArrangement = Arrangement.spacedBy(7.dp)) {
            val all = page=="设置"
            if (all) {
                for (destination in listOf("专业", "上传", "预设", "更新", "关于")) {
                    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp))
                        .background(MaterialTheme.colorScheme.surfaceVariant)
                        .clickable {
                            if (destination == "更新" || destination == "关于") detail = destination
                            else navigate(destination)
                        }.heightIn(min = 48.dp).padding(horizontal = 12.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        when (destination) {
                            "更新" -> Icon(Icons.Default.Refresh, null, Modifier.size(22.dp), tint = Gold)
                            "关于" -> Icon(Icons.Default.Info, null, Modifier.size(22.dp), tint = Gold)
                            else -> ToolIcon(destination, Gold)
                        }
                        Text(when (destination) {
                            "专业" -> "专业拍摄"
                            "上传" -> "上传配置"
                            "预设" -> "管理预设"
                            "更新" -> "检查更新"
                            else -> "关于"
                        }, Modifier.weight(1f).padding(horizontal = 10.dp))
                        if (destination == "更新") Text("v" + BuildConfig.VERSION_NAME,
                            color = Muted, style = MaterialTheme.typography.labelMedium)
                        Icon(Icons.Default.KeyboardArrowRight, null, tint = Muted)
                    }
                }
                SectionTitle("拍摄")
                OrientationRow(draft.orientation) { draft = draft.copy(orientation = it) }
            }
            if (all || page=="闪光灯") {
                Text("闪光灯")
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) { listOf("自动","打开","关闭").forEachIndexed { i,v ->
                    FilterChip(draft.flash==i,{draft=draft.copy(flash=i)},{Text(v)})
                } }
            }
            if (all || page=="比例") {
                Text("照片比例")
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) { ratios.forEachIndexed { i,v ->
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
            if (page == "装扮") {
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
            SectionTitle("文件命名")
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
                if(it.toInt()==selected) Gold else Muted,CircleShape).padding(5.dp)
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
