package com.labcamera.android.camera

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.ColorSpace
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RectF
import android.os.Build
import androidx.exifinterface.media.ExifInterface
import com.labcamera.android.BuildConfig
import com.labcamera.android.data.CameraSettings
import com.labcamera.android.watermark.WatermarkRenderer
import java.io.File
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

data class ProcessedPhoto(val width: Int, val height: Int, val downsampled: Boolean)

object PhotoProcessor {
    fun process(input: File, output: File, id: String, settings: CameraSettings, time: Instant,
        location: android.location.Location?, rotationCorrection: Int): ProcessedPhoto {
        val exif = ExifInterface(input.absolutePath)
        val orientation = exif.getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(input.absolutePath, bounds)
        check(bounds.outWidth > 0 && bounds.outHeight > 0) { "无法读取原始照片" }
        val correction = settings.orientation.outputRotation(bounds.outWidth, bounds.outHeight,
            orientation in ExifInterface.ORIENTATION_TRANSPOSE..ExifInterface.ORIENTATION_ROTATE_270,
            rotationCorrection)
        val normal = correction == 0 && (orientation == ExifInterface.ORIENTATION_NORMAL ||
            orientation == ExifInterface.ORIENTATION_UNDEFINED)
        // An undecorated, uncropped quality-mode JPEG can retain its original compressed pixels.
        // Do not copy an image carrying an existing location; the normal pipeline strips old metadata.
        if (normal && canKeepJpeg(bounds.outWidth, bounds.outHeight, settings.ratio,
                settings.mark || settings.frame, settings.fast, settings.quality) &&
            GPS_TAGS.none { exif.getAttribute(it) != null } && exif.getAttribute(ExifInterface.TAG_XMP) == null) {
            input.copyTo(output, overwrite = true)
            writeExif(exif, output, id, time, location)
            return ProcessedPhoto(bounds.outWidth, bounds.outHeight, false)
        }
        val runtime = Runtime.getRuntime()
        val available = runtime.maxMemory() - (runtime.totalMemory() - runtime.freeMemory())
        val needsTransform = !normal || cropSize(bounds.outWidth, bounds.outHeight, settings.ratio) !=
            (bounds.outWidth to bounds.outHeight)
        var sample = initialSample(bounds.outWidth, bounds.outHeight, available, needsTransform)
        while (true) {
            try {
                return render(input, output, exif, orientation, correction, sample, id, settings, time, location)
            } catch (oom: OutOfMemoryError) {
                // Retry with a smaller bitmap only on memory pressure; never silently lower JPEG quality.
                if (sample >= 16) throw oom
                sample *= 2
            }
        }
    }

    private fun render(input: File, output: File, exif: ExifInterface, orientation: Int, correction: Int, sample: Int,
        id: String, settings: CameraSettings, time: Instant, location: android.location.Location?): ProcessedPhoto {
        val decoded = BitmapFactory.decodeFile(input.absolutePath, BitmapFactory.Options().apply {
            inSampleSize = sample
            inPreferredConfig = Bitmap.Config.ARGB_8888
            inMutable = true
            inPreferredColorSpace = ColorSpace.get(ColorSpace.Named.SRGB)
        }) ?: error("照片解码失败")
        var upright: Bitmap? = null
        try {
            val matrix = orientationMatrix(orientation)
            if (correction != 0) matrix.postRotate(correction.toFloat())
            val mapped = RectF(0f, 0f, decoded.width.toFloat(), decoded.height.toFloat())
            matrix.mapRect(mapped)
            val (w, h) = cropSize(mapped.width().toInt(), mapped.height().toInt(), settings.ratio)
            matrix.postTranslate(-mapped.left - (mapped.width() - w) / 2,
                -mapped.top - (mapped.height() - h) / 2)
            val image = if (matrix.isIdentity && w == decoded.width && h == decoded.height) decoded
                else Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).also {
                    upright = it
                    Canvas(it).drawBitmap(decoded, matrix, Paint(Paint.FILTER_BITMAP_FLAG))
                    decoded.recycle()
                }
            WatermarkRenderer.draw(Canvas(image), image.width.toFloat(), image.height.toFloat(),
                WatermarkRenderer.label(id, settings, time), settings)
            output.outputStream().use {
                check(image.compress(Bitmap.CompressFormat.JPEG, settings.quality, it)) { "JPEG 编码失败" }
            }
            writeExif(exif, output, id, time, location)
            return ProcessedPhoto(image.width, image.height, sample > 1)
        } finally {
            upright?.recycle()
            if (!decoded.isRecycled) decoded.recycle()
        }
    }

    private fun orientationMatrix(orientation: Int) = Matrix().apply {
        when (orientation) {
            ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> setScale(-1f, 1f)
            ExifInterface.ORIENTATION_ROTATE_180 -> setRotate(180f)
            ExifInterface.ORIENTATION_FLIP_VERTICAL -> setScale(1f, -1f)
            ExifInterface.ORIENTATION_TRANSPOSE -> { setRotate(90f); postScale(-1f, 1f) }
            ExifInterface.ORIENTATION_ROTATE_90 -> setRotate(90f)
            ExifInterface.ORIENTATION_TRANSVERSE -> { setRotate(-90f); postScale(-1f, 1f) }
            ExifInterface.ORIENTATION_ROTATE_270 -> setRotate(-90f)
        }
    }

    private fun writeExif(source: ExifInterface, file: File, id: String, time: Instant, location: android.location.Location?) {
        val target = ExifInterface(file.absolutePath)
        val tags = listOf(ExifInterface.TAG_MAKE, ExifInterface.TAG_MODEL,
            ExifInterface.TAG_DATETIME_ORIGINAL, ExifInterface.TAG_EXPOSURE_TIME,
            ExifInterface.TAG_F_NUMBER, ExifInterface.TAG_PHOTOGRAPHIC_SENSITIVITY,
            ExifInterface.TAG_FOCAL_LENGTH, ExifInterface.TAG_FLASH, ExifInterface.TAG_WHITE_BALANCE,
            ExifInterface.TAG_EXPOSURE_BIAS_VALUE)
        for (tag in tags) source.getAttribute(tag)?.let { target.setAttribute(tag, it) }
        if (target.getAttribute(ExifInterface.TAG_MAKE) == null) target.setAttribute(ExifInterface.TAG_MAKE, Build.MANUFACTURER)
        if (target.getAttribute(ExifInterface.TAG_MODEL) == null) target.setAttribute(ExifInterface.TAG_MODEL, Build.MODEL)
        val date = DateTimeFormatter.ofPattern("yyyy:MM:dd HH:mm:ss", Locale.ROOT)
            .withZone(ZoneId.systemDefault()).format(time)
        if (target.getAttribute(ExifInterface.TAG_DATETIME_ORIGINAL) == null) {
            target.setAttribute(ExifInterface.TAG_DATETIME_ORIGINAL, date)
        }
        target.setAttribute(ExifInterface.TAG_DATETIME, date)
        target.setAttribute(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL.toString())
        target.setAttribute(ExifInterface.TAG_IMAGE_DESCRIPTION, id)
        target.setAttribute(ExifInterface.TAG_USER_COMMENT, id)
        target.setAttribute(ExifInterface.TAG_SOFTWARE, "ZzzCamera ${BuildConfig.VERSION_NAME}")
        location?.let { target.setGpsInfo(it) }
        target.saveAttributes()
    }

    private val GPS_TAGS = listOf(
        "GPSVersionID", "GPSLatitudeRef", "GPSLatitude", "GPSLongitudeRef", "GPSLongitude",
        "GPSAltitudeRef", "GPSAltitude", "GPSTimeStamp", "GPSSatellites", "GPSStatus",
        "GPSMeasureMode", "GPSDOP", "GPSSpeedRef", "GPSSpeed", "GPSTrackRef", "GPSTrack",
        "GPSImgDirectionRef", "GPSImgDirection", "GPSMapDatum", "GPSDestLatitudeRef",
        "GPSDestLatitude", "GPSDestLongitudeRef", "GPSDestLongitude", "GPSDestBearingRef",
        "GPSDestBearing", "GPSDestDistanceRef", "GPSDestDistance", "GPSProcessingMethod",
        "GPSAreaInformation", "GPSDateStamp", "GPSDifferential", "GPSHPositioningError"
    )
}
