package com.labcamera.android.camera

import android.content.Context
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageCapture
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.core.resolutionselector.ResolutionStrategy
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.extensions.ExtensionMode
import androidx.camera.extensions.ExtensionsManager
import androidx.camera.view.CameraController
import androidx.camera.view.LifecycleCameraController
import androidx.camera.view.PreviewView
import androidx.lifecycle.LifecycleOwner
import androidx.core.content.ContextCompat
import com.google.common.util.concurrent.ListenableFuture
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import java.util.concurrent.Executor

internal val enhancementLabels = listOf("标准（实验记录）", "厂商自动增强", "厂商 HDR")

internal data class BindingResult(val extensionActive: Boolean, val message: String?)

internal suspend fun <T> ListenableFuture<T>.awaitResult(executor: Executor): T =
    suspendCancellableCoroutine { continuation ->
        addListener({
            if (continuation.isActive) {
                try { continuation.resume(get()) }
                catch (e: Exception) { continuation.resumeWithException(e.cause ?: e) }
            }
        }, executor)
    }

/** Configure before binding. Try the requested OEM extension, then standard high resolution,
 * then the default CameraX stream configuration if the device rejects larger streams. */
internal suspend fun bindQualityCamera(context: Context, controller: LifecycleCameraController,
    preview: PreviewView, owner: LifecycleOwner, lens: LensChoice, fast: Boolean,
    flash: Int, extension: Int): BindingResult {
    val executor = ContextCompat.getMainExecutor(context)
    controller.initializationFuture.awaitResult(executor)
    val base = lens.selector()
    var note: String? = null

    fun detach() {
        preview.controller = null
        controller.unbind()
    }
    fun bind(selector: CameraSelector, highResolution: Boolean, oem: Boolean) {
        detach()
        controller.isTapToFocusEnabled = true
        controller.isPinchToZoomEnabled = true
        controller.setEnabledUseCases(CameraController.IMAGE_CAPTURE)
        controller.cameraSelector = selector
        controller.imageCaptureMode = if (fast && !oem) ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY
            else ImageCapture.CAPTURE_MODE_MAXIMIZE_QUALITY
        controller.imageCaptureResolutionSelector = if (highResolution) ResolutionSelector.Builder()
            .setResolutionStrategy(ResolutionStrategy.HIGHEST_AVAILABLE_STRATEGY)
            .setAllowedResolutionMode(ResolutionSelector.PREFER_HIGHER_RESOLUTION_OVER_CAPTURE_RATE)
            .build() else null
        controller.imageCaptureFlashMode = flash
        preview.controller = controller
        controller.bindToLifecycle(owner)
    }

    if (extension != 0 && lens.physicalId.isNotEmpty()) {
        note = "指定物理镜头时使用标准模式"
    } else if (extension != 0) {
        val selector = try {
            withTimeoutOrNull(4500L) {
                val provider = ProcessCameraProvider.getInstance(context).awaitResult(executor)
                val manager = ExtensionsManager.getInstanceAsync(context, provider).awaitResult(executor)
                val mode = if (extension == 1) ExtensionMode.AUTO else ExtensionMode.HDR
                if (manager.isExtensionAvailable(base, mode)) manager.getExtensionEnabledCameraSelector(base, mode)
                else null
            }
        } catch (cancel: CancellationException) {
            throw cancel
        } catch (_: Exception) { null }
        if (selector != null) {
            try {
                bind(selector, false, true)
                return BindingResult(true, null)
            } catch (cancel: CancellationException) { throw cancel }
            catch (_: Exception) { note = "厂商增强启动失败，已切回标准模式" }
        } else note = "当前镜头不支持所选增强模式，已切回标准模式"
    }
    if (!fast) {
        try {
            bind(base, true, false)
            return BindingResult(false, note)
        } catch (cancel: CancellationException) { throw cancel }
        catch (_: Exception) { note = listOfNotNull(note, "高分辨率模式不可用，已使用兼容分辨率").joinToString("；") }
    }
    bind(base, false, false)
    return BindingResult(false, note)
}
