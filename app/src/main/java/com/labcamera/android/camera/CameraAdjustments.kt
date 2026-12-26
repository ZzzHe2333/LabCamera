package com.labcamera.android.camera

import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CaptureRequest
import android.os.Build
import androidx.camera.camera2.interop.Camera2CameraControl
import androidx.camera.camera2.interop.Camera2CameraInfo
import androidx.camera.camera2.interop.CaptureRequestOptions
import androidx.camera.camera2.interop.ExperimentalCamera2Interop
import androidx.camera.core.FocusMeteringAction
import androidx.camera.view.LifecycleCameraController
import androidx.camera.view.PreviewView
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.google.common.util.concurrent.ListenableFuture
import java.util.concurrent.Executor

/** Live controls are intentionally session-scoped, never persisted as misleading hardware locks. */
@androidx.annotation.OptIn(markerClass = [ExperimentalCamera2Interop::class])
internal class CameraAdjustments(
    private val controller: LifecycleCameraController,
    private val preview: PreviewView,
    private val executor: Executor,
    private val oem: Boolean,
    private val flashOff: Boolean
) {
    private val info = requireNotNull(controller.cameraInfo)
    private val control = requireNotNull(controller.cameraControl)
    private val exposure = info.exposureState
    private val camera2 = runCatching { Camera2CameraControl.from(control) }.getOrNull()
    private val characteristics = runCatching { Camera2CameraInfo.from(info) }.getOrNull()

    val exposureSupported = !oem && exposure.isExposureCompensationSupported
    val minEv = exposure.exposureCompensationRange.lower
    val maxEv = exposure.exposureCompensationRange.upper
    val evStep = exposure.exposureCompensationStep.toFloat()
    val focusSupported = !oem && runCatching {
        (characteristics?.getCameraCharacteristic(CameraCharacteristics.LENS_INFO_MINIMUM_FOCUS_DISTANCE) ?: 0f) > 0f
    }.getOrDefault(false)
    val aeSupported = !oem && camera2 != null && flashOff && runCatching {
        characteristics?.getCameraCharacteristic(CameraCharacteristics.CONTROL_AE_LOCK_AVAILABLE) == true
    }.getOrDefault(false)
    val awbSupported = !oem && camera2 != null && runCatching {
        characteristics?.getCameraCharacteristic(CameraCharacteristics.CONTROL_AWB_LOCK_AVAILABLE) == true
    }.getOrDefault(false)
    val boostSupported = !oem && Build.VERSION.SDK_INT >= 35 && runCatching { info.isLowLightBoostSupported }.getOrDefault(false)

    var exposureIndex by mutableStateOf(exposure.exposureCompensationIndex)
        private set
    var focusLocked by mutableStateOf(false)
        private set
    var aeLocked by mutableStateOf(false)
        private set
    var awbLocked by mutableStateOf(false)
        private set
    var boostEnabled by mutableStateOf(false)
        private set
    var pending by mutableStateOf(false)
        private set
    var message by mutableStateOf<String?>(null)
        private set

    private var closed = false
    private var focusTouched = false
    private var locksTouched = false
    private var boostTouched = false

    private fun <T> request(failure: String, action: () -> ListenableFuture<T>, onFailure: () -> Unit = {}, success: (T) -> Unit) {
        if (pending || closed) return
        pending = true
        message = null
        try {
            val future = action()
            future.addListener({
                if (!closed) {
                    pending = false
                    try { success(future.get()) }
                    catch (_: Exception) { message = failure; runCatching(onFailure) }
                }
            }, executor)
        } catch (_: Exception) {
            pending = false
            message = failure
            runCatching(onFailure)
        }
    }

    fun setExposure(index: Int) {
        if (!exposureSupported || aeLocked) return
        request("曝光调整失败", { control.setExposureCompensationIndex(index.coerceIn(minEv, maxEv)) }) {
            exposureIndex = it
        }
    }

    fun setFocusLock(enabled: Boolean) {
        if (!focusSupported || pending || closed) return
        if (!enabled) {
            request("解除对焦锁定失败", { control.cancelFocusAndMetering() }) {
                focusLocked = false
                controller.isTapToFocusEnabled = true
                controller.isPinchToZoomEnabled = true
            }
            return
        }
        if (preview.width <= 0 || preview.height <= 0) return
        val action = FocusMeteringAction.Builder(
            preview.meteringPointFactory.createPoint(preview.width / 2f, preview.height / 2f),
            FocusMeteringAction.FLAG_AF
        ).disableAutoCancel().build()
        if (!info.isFocusMeteringSupported(action)) {
            message = "当前镜头不支持中心对焦锁定"
            return
        }
        focusTouched = true
        // Prevent a competing tap or zoom from cancelling the AF request.
        controller.isTapToFocusEnabled = false
        controller.isPinchToZoomEnabled = false
        request("对焦锁定失败", { control.startFocusAndMetering(action) }, {
            control.cancelFocusAndMetering()
            controller.isTapToFocusEnabled = true
            controller.isPinchToZoomEnabled = true
        }) {
            focusLocked = it.isFocusSuccessful
            if (!focusLocked) {
                control.cancelFocusAndMetering()
                message = "未能合焦，请对准有纹理的样品再试"
                controller.isTapToFocusEnabled = true
                controller.isPinchToZoomEnabled = true
            }
        }
        // Errors also restore gestures; a separate UI frame monitors pending.
    }

    fun restoreGesturesIfNeeded() {
        if (!pending && !focusLocked && !closed) {
            controller.isTapToFocusEnabled = true
            controller.isPinchToZoomEnabled = true
        }
    }

    fun setLocks(ae: Boolean, awb: Boolean) {
        if (pending || closed || (ae && (!aeSupported || boostEnabled)) || (awb && !awbSupported)) return
        val interop = camera2 ?: return
        val builder = CaptureRequestOptions.Builder()
        if (ae) builder.setCaptureRequestOption(CaptureRequest.CONTROL_AE_LOCK, true)
        if (awb) builder.setCaptureRequestOption(CaptureRequest.CONTROL_AWB_LOCK, true)
        locksTouched = true
        request("相机未能确认 AE/AWB 锁定", {
            if (ae || awb) interop.setCaptureRequestOptions(builder.build())
            else interop.clearCaptureRequestOptions()
        }, {
            interop.clearCaptureRequestOptions()
            aeLocked = false
            awbLocked = false
        }) {
            aeLocked = ae
            awbLocked = awb
        }
    }

    fun setBoost(enabled: Boolean, onApplied: (Boolean) -> Unit = {}) {
        if (!boostSupported || (enabled && aeLocked) || pending || closed) return
        boostTouched = true
        request("暗光预览增强不可用，已保持原模式", { control.enableLowLightBoostAsync(enabled) }) {
            boostEnabled = enabled
            onApplied(enabled)
        }
    }

    fun close() {
        closed = true
        // CameraX resets camera controls on session close. Only clean up the
        // still-current camera, so a replaced camera does not receive old requests.
        if (controller.cameraControl !== control) return
        runCatching {
            if (focusTouched) control.cancelFocusAndMetering()
            if (locksTouched) camera2?.clearCaptureRequestOptions()
            if (boostTouched) control.enableLowLightBoostAsync(false)
            controller.isTapToFocusEnabled = true
            controller.isPinchToZoomEnabled = true
        }
    }
}
