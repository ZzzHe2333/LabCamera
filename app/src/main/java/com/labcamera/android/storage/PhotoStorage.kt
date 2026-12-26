package com.labcamera.android.storage

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.provider.MediaStore
import com.labcamera.android.data.CameraSettings
import java.io.File
import java.time.Instant

data class SavedPhoto(val uri: Uri, val displayName: String, val directory: String, val width: Int, val height: Int, val downsampled: Boolean)

class PhotoStorage(context: Context) {
    private val app = context.applicationContext
    private val resolver = app.contentResolver
    private val prefs = app.getSharedPreferences("sequences", Context.MODE_PRIVATE)
    private val media = MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)

    // Called on a single worker; all insertions create new MediaStore rows.
    fun save(file: File, id: String, settings: CameraSettings, time: Instant,
             width: Int, height: Int, downsampled: Boolean): SavedPhoto {
        val safe = FileNameGenerator.safeId(id)
        val directory = FileNameGenerator.DIRECTORY
        val key = FileNameGenerator.hash(safe.lowercase(java.util.Locale.ROOT))
        val names = mutableSetOf<String>()
        resolver.query(media, arrayOf(MediaStore.Images.Media.DISPLAY_NAME),
            "${MediaStore.Images.Media.RELATIVE_PATH}=?", arrayOf(directory), null)?.use { cursor ->
            while (cursor.moveToNext()) cursor.getString(0)?.takeIf { it.startsWith("${safe}_", ignoreCase = true) }?.let(names::add)
        }
        val highest = names.mapNotNull { FileNameGenerator.serialFromName(safe, it) }.maxOrNull() ?: 0L
        var next = maxOf(prefs.getLong(key, 0L), highest) + 1
        var name = FileNameGenerator.name(safe, settings.pattern, next, time)
        // Time-only collision: use a sequence suffix instead; never overwrite either file.
        if (names.any { it.equals(name, ignoreCase = true) }) {
            do {
                name = FileNameGenerator.name(safe, com.labcamera.android.data.NamePattern.BOTH, next++, time)
            } while (names.any { it.equals(name, ignoreCase = true) })
            next--
        }
        val values = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, name)
            put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
            put(MediaStore.Images.Media.RELATIVE_PATH, directory)
            put(MediaStore.Images.Media.DATE_TAKEN, time.toEpochMilli())
            put(MediaStore.Images.Media.IS_PENDING, 1)
        }
        val uri = resolver.insert(media, values) ?: error("无法创建照片文件")
        try {
            resolver.openOutputStream(uri, "w")?.use { output ->
                file.inputStream().use { input -> input.copyTo(output) }
            } ?: error("无法写入照片")
            val published = resolver.update(uri, ContentValues().apply {
                put(MediaStore.Images.Media.IS_PENDING, 0)
            }, null, null)
            check(published == 1) { "照片发布失败" }
        } catch (t: Throwable) {
            runCatching { resolver.delete(uri, null, null) }
            throw t
        }
        // Provider may add a duplicate suffix for photos invisible after reinstall.
        // Report the actual name and never open an existing row for writing.
        val actual = runCatching {
            resolver.query(uri, arrayOf(MediaStore.Images.Media.DISPLAY_NAME), null, null, null)?.use {
                if (it.moveToFirst()) it.getString(0) else null
            }
        }.getOrNull() ?: name
        prefs.edit().putLong(key, next).apply()
        return SavedPhoto(uri, actual, directory, width, height, downsampled)
    }
}
