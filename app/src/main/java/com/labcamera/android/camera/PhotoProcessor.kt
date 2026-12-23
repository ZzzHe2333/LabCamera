package com.labcamera.android.camera

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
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
    fun process(input: File, output: File, id: String, settings: CameraSettings, time: Instant, location: android.location.Location?): ProcessedPhoto {
        val exif = ExifInterface(input.absolutePath)
        val orientation = exif.getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(input.absolutePath, bounds)
        check(bounds.outWidth > 0 && bounds.outHeight > 0) { "无法读取原始照片" }
        // Bound the two ARGB buffers needed for rotated images; avoid OOM on large sensors.
        val maxPixels = (Runtime.getRuntime().maxMemory() / 14L).coerceIn(1_000_000L, 24_000_000L)
        var sample = 1
        while (bounds.outWidth.toLong() * bounds.outHeight / sample / sample > maxPixels) sample *= 2
        val decoded = BitmapFactory.decodeFile(input.absolutePath, BitmapFactory.Options().apply {
            inSampleSize = sample
            inPreferredConfig = Bitmap.Config.ARGB_8888
            inMutable = true
        }) ?: error("照片解码失败")
        var upright: Bitmap? = null
        try {
            val matrix = orientationMatrix(orientation)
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
            ExifInterface.TAG_FOCAL_LENGTH, ExifInterface.TAG_FLASH, ExifInterface.TAG_WHITE_BALANCE)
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
}
