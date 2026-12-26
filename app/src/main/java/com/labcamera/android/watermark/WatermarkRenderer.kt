package com.labcamera.android.watermark

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import com.labcamera.android.data.CameraSettings
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.ceil
import kotlin.math.min

object WatermarkRenderer {
    private val timeFormat = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss", Locale.ROOT)

    fun label(id: String, settings: CameraSettings, time: Instant): String =
        if (settings.date) id + "\n" + timeFormat.withZone(ZoneId.systemDefault()).format(time) else id

    // Shared for the live preview and the JPEG, with dimensions in the respective
    // coordinate spaces. A StaticLayout wraps Chinese and long uninterrupted codes.
    fun draw(canvas: Canvas, width: Float, height: Float, label: String, settings: CameraSettings) {
        if (width <= 0 || height <= 0) return
        val short = min(width, height)
        val border = if (settings.frame) short * settings.thickness / 400f else 0f
        if (border > 0) canvas.drawRect(0f, 0f, width, height, Paint().apply {
            color = settings.edge
            style = Paint.Style.STROKE
            strokeWidth = border * 2
        })
        if (!settings.mark || label.isBlank()) return
        val margin = short * 0.015f + border
        val pad = short * 0.012f
        val maxTextWidth = (width - 2 * (margin + pad)).toInt().coerceAtLeast(1)
        val paint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = settings.ink
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }
        fun layoutAt(size: Float): StaticLayout {
            paint.textSize = size
            val desired = ceil(Layout.getDesiredWidth(label, paint)).toInt().coerceIn(1, maxTextWidth)
            return StaticLayout.Builder.obtain(label, 0, label.length, paint, desired)
                .setAlignment(Layout.Alignment.ALIGN_NORMAL)
                .setIncludePad(false).build()
        }
        var size = (short * settings.fontPercent / 100f).coerceAtLeast(1f)
        var layout = layoutAt(size)
        while (layout.height + 2 * (margin + pad) > height && size > 1f) {
            size *= 0.85f
            layout = layoutAt(size.coerceAtLeast(1f))
        }
        val boxWidth = layout.width + 2 * pad
        val boxHeight = layout.height + 2 * pad
        val x = if (settings.corner.right) width - margin - boxWidth else margin
        val y = if (settings.corner.bottom) height - margin - boxHeight else margin
        if (settings.background) {
            val bg = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = settings.paper
                alpha = (settings.opacity * 255 / 100).coerceIn(0, 255)
            }
            canvas.drawRoundRect(RectF(x, y, x + boxWidth, y + boxHeight), pad * 0.45f, pad * 0.45f, bg)
        } else {
            paint.setShadowLayer(short * 0.0035f, 0f, short * 0.0015f, Color.BLACK)
        }
        canvas.save()
        canvas.translate(x + pad, y + pad)
        layout.draw(canvas)
        canvas.restore()
    }
}
