package com.labcamera.android.camera

import android.content.Context
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import androidx.camera.camera2.interop.Camera2CameraInfo
import androidx.camera.camera2.interop.ExperimentalCamera2Interop
import androidx.camera.core.CameraSelector
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.core.content.ContextCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@androidx.annotation.OptIn(markerClass = [ExperimentalCamera2Interop::class])
internal suspend fun discoverLenses(context: Context): List<LensChoice> {
    val provider = ProcessCameraProvider.getInstance(context).awaitResult(ContextCompat.getMainExecutor(context))
    val ids = provider.availableCameraInfos.mapNotNull { info ->
        runCatching { Camera2CameraInfo.from(info).cameraId }.getOrNull()
    }.distinct()
    return withContext(Dispatchers.IO) {
        val manager = context.getSystemService(CameraManager::class.java) ?: return@withContext emptyList<LensChoice>()
        fun read(id: String) = runCatching { manager.getCameraCharacteristics(id) }.getOrNull()
        val result = mutableListOf<LensChoice>()
        for (id in ids) {
            val info = read(id) ?: continue
            val front = when (runCatching { info.get(CameraCharacteristics.LENS_FACING) }.getOrNull()) {
                CameraCharacteristics.LENS_FACING_FRONT -> true
                CameraCharacteristics.LENS_FACING_BACK -> false
                else -> continue
            }
            if (result.none { it.front == front }) result.add(LensChoice(front))
            val children = runCatching { info.physicalCameraIds.sorted() }.getOrDefault(emptyList())
            fun addLens(physical: String, metadata: CameraCharacteristics?) {
                val focal = runCatching { metadata?.get(CameraCharacteristics.LENS_INFO_AVAILABLE_FOCAL_LENGTHS) }.getOrNull()
                    ?.firstOrNull { it.isFinite() && it > 0f }
                val sensor = runCatching { metadata?.get(CameraCharacteristics.SENSOR_INFO_PHYSICAL_SIZE) }.getOrNull()
                val eq = if (focal != null && sensor != null) equivalentMm(focal, sensor.width, sensor.height) else null
                result.add(LensChoice(front, id, physical, focal, eq))
            }
            // A logical camera can switch lenses. Never label it as a fixed focal length.
            addLens("", if (children.isEmpty()) info else null)
            for (physical in children) {
                if (physical !in ids) addLens(physical, read(physical))
            }
        }
        result.sortedWith(compareBy<LensChoice> { it.front }.thenBy { !it.automatic }
            .thenBy { it.equivalent ?: Int.MAX_VALUE }.thenBy { it.cameraId }.thenBy { it.physicalId })
    }
}

@androidx.annotation.OptIn(markerClass = [ExperimentalCamera2Interop::class])
internal fun LensChoice.selector(): CameraSelector {
    if (automatic) return if (front) CameraSelector.DEFAULT_FRONT_CAMERA else CameraSelector.DEFAULT_BACK_CAMERA
    val builder = CameraSelector.Builder()
        .requireLensFacing(if (front) CameraSelector.LENS_FACING_FRONT else CameraSelector.LENS_FACING_BACK)
        .addCameraFilter { infos -> infos.filter { Camera2CameraInfo.from(it).cameraId == cameraId } }
    if (physicalId.isNotEmpty()) builder.setPhysicalCameraId(physicalId)
    return builder.build()
}
