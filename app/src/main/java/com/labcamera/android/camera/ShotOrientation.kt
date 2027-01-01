package com.labcamera.android.camera

/** The saved name, not the localized label or ordinal, is part of the preset format. */
enum class ShotOrientation(val label: String) {
    SENSOR("跟随陀螺仪"), PORTRAIT("竖屏拍照"), LANDSCAPE("横屏拍照");

    fun next() = entries[(ordinal + 1) % entries.size]

    // RotationProvider and Display use Surface quarter turns. CameraController mirrors
    // front-camera photos to match the preview, so both lenses use the same screen delta.
    internal fun correctionAtShutter(device: Int?, display: Int, displayLandscape: Boolean): Int {
        if (this == SENSOR || device == null) return 0
        // A configuration change may still be pending, or the window may be in split screen.
        val target = when {
            displayLandscape == (this == LANDSCAPE) -> display
            display % 2 != 0 -> 0
            this == LANDSCAPE -> 1
            else -> 3
        }
        return (device - target + 4) % 4 * 90
    }

    // Some devices rotate the JPEG pixels, others use EXIF. Inspect the upright dimensions
    // to avoid a second quarter turn if the sensor and camera callbacks raced at the shutter.
    internal fun outputRotation(width: Int, height: Int, exifSwapsAxes: Boolean, correction: Int): Int {
        if (this == SENSOR) return 0
        if (width == height) return correction
        val portrait = (width < height) != exifSwapsAxes
        if (portrait == (this == PORTRAIT)) return if (correction == 180) 180 else 0
        return when (correction) {
            90, 270 -> correction
            else -> if (this == PORTRAIT) 90 else 270
        }
    }
}
