package com.labcamera.android.camera

import java.util.Locale
import kotlin.math.hypot

internal data class LensChoice(
    val front: Boolean,
    val cameraId: String = "",
    val physicalId: String = "",
    val focalLength: Float? = null,
    val equivalent: Int? = null
) {
    val automatic get() = cameraId.isEmpty()
    val shortName get() = when {
        automatic -> "镜头"
        equivalent != null -> "${equivalent}mm"
        else -> "ID " + physicalId.ifEmpty { cameraId }
    }
    val label get() = when {
        automatic -> "自动选择"
        equivalent != null -> "等效 ${equivalent} mm"
        physicalId.isNotEmpty() -> "物理镜头 $physicalId"
        else -> "相机 $cameraId"
    }
    val details get() = listOfNotNull(
        if (automatic) "由系统调度镜头" else "相机 ID $cameraId",
        physicalId.takeIf { it.isNotEmpty() }?.let { "物理 ID $it" },
        focalLength?.let { String.format(Locale.ROOT, "焦距 %.2f mm", it) }
    ).joinToString(" · ")
}

internal fun equivalentMm(focal: Float, width: Float, height: Float): Int? {
    if (listOf(focal, width, height).any { !it.isFinite() || it <= 0 }) return null
    val value = focal * hypot(36.0, 24.0) / hypot(width.toDouble(), height.toDouble())
    return Math.round(value).takeIf { it in 1..10000 }?.toInt()
}

internal fun List<LensChoice>.findLens(front: Boolean, cameraId: String, physicalId: String) =
    firstOrNull { it.front == front && it.cameraId == cameraId && it.physicalId == physicalId }
