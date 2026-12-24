package com.labcamera.android.camera

/** Leave capacity for the UI, native JPEG codec and two ARGB working buffers. */
internal fun initialSample(width: Int, height: Int, availableHeap: Long, needsTransform: Boolean): Int {
    require(width > 0 && height > 0)
    val budget = (availableHeap - 24L * 1024 * 1024).coerceAtLeast(4L * 1024 * 1024)
    val bytesPerPixel = if (needsTransform) 10L else 6L
    var sample = 1
    while ((width.toLong() + sample - 1) / sample * ((height.toLong() + sample - 1) / sample) > budget / bytesPerPixel) {
        sample *= 2
    }
    return sample
}

internal fun canKeepJpeg(width: Int, height: Int, ratio: Int, decorated: Boolean, fast: Boolean, quality: Int): Boolean =
    !decorated && !fast && quality >= 98 && cropSize(width, height, ratio) == (width to height)
