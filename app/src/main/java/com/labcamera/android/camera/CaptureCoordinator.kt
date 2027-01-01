package com.labcamera.android.camera

import android.content.Context
import android.os.Handler
import android.os.Looper
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.view.LifecycleCameraController
import com.labcamera.android.data.CameraSettings
import com.labcamera.android.storage.FileNameGenerator
import com.labcamera.android.storage.PhotoStorage
import com.labcamera.android.storage.SavedPhoto
import java.io.File
import java.time.Instant
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

sealed interface CaptureState {
    data object Idle : CaptureState
    data object Saving : CaptureState
    data class Saved(val photo: SavedPhoto) : CaptureState
    data class Failed(val reason: String) : CaptureState
}

/** One process-wide photo writer; snapshots settings before taking a photo. */
class CaptureCoordinator(context: Context) {
    private val app = context.applicationContext
    private val recent = app.getSharedPreferences("upload", Context.MODE_PRIVATE)
    private val writer = Executors.newSingleThreadExecutor()
    private val main = Handler(Looper.getMainLooper())
    private val busy = AtomicBoolean(false)
    private val mutableState = MutableStateFlow<CaptureState>(CaptureState.Idle)
    val state = mutableState.asStateFlow()

    fun capture(controller: LifecycleCameraController, rawId: String, settings: CameraSettings,
        location: android.location.Location?, rotationCorrection: Int) {
        val id = rawId.trim()
        if (!FileNameGenerator.validId(id) || !busy.compareAndSet(false, true)) return
        // Never offer the previous sample when a new exposure fails or is interrupted.
        recent.edit().remove("uri").remove("name").remove("bytes").apply()
        mutableState.value = CaptureState.Saving
        val time = Instant.now()
        val raw = try { File.createTempFile("lab_raw_", ".jpg", app.cacheDir) }
        catch (e: Exception) { finish(CaptureState.Failed(e.message ?: "无法创建临时文件")); return }
        try {
            controller.takePicture(ImageCapture.OutputFileOptions.Builder(raw).build(), writer,
                object : ImageCapture.OnImageSavedCallback {
                    override fun onImageSaved(outputFileResults: ImageCapture.OutputFileResults) {
                        var processed: File? = null
                        try {
                            val dest = File.createTempFile("lab_marked_", ".jpg", app.cacheDir)
                            processed = dest
                            val result = PhotoProcessor.process(raw, dest, id, settings, time,
                                if (settings.geo) location else null, rotationCorrection)
                            val photo = PhotoStorage(app).save(dest, id, settings, time,
                                result.width, result.height, result.downsampled)
                            // Publish the pointer before reporting success, even if there is no UI collector.
                            recent.edit().putString("uri", photo.uri.toString())
                                .putString("name", photo.displayName).putLong("bytes", dest.length()).apply()
                            finish(CaptureState.Saved(photo))
                        } catch (e: OutOfMemoryError) {
                            finish(CaptureState.Failed("照片尺寸过大，内存不足，请重试"))
                        } catch (e: Exception) {
                            finish(CaptureState.Failed(e.message ?: "保存失败"))
                        } finally {
                            raw.delete()
                            processed?.delete()
                        }
                    }
                    override fun onError(exception: ImageCaptureException) {
                        raw.delete()
                        finish(CaptureState.Failed(exception.message ?: "拍摄失败"))
                    }
                })
        } catch (e: Exception) {
            raw.delete()
            finish(CaptureState.Failed(e.message ?: "相机未就绪"))
        }
    }

    private fun finish(result: CaptureState) {
        main.post {
            busy.set(false)
            mutableState.value = result
        }
    }
}
