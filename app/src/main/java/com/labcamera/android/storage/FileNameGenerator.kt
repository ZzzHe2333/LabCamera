package com.labcamera.android.storage

import com.labcamera.android.data.NamePattern
import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

object FileNameGenerator {
    const val MAX_ID_LENGTH = 120
    private val unsafe = Regex("[\\\\/:*?\"<>|\\p{Cc}]")
    private val reserved = Regex("^(CON|PRN|AUX|NUL|COM[1-9¹²³]|LPT[1-9¹²³])(?:\\..*)?$", RegexOption.IGNORE_CASE)
    private val formatter = DateTimeFormatter.ofPattern("yyyyMMdd_HHmmss_SSS", Locale.ROOT)

    fun validId(id: String): Boolean =
        id.trim().isNotEmpty() && id.length <= MAX_ID_LENGTH && id.none { Character.isISOControl(it) }

    // Preserve common identifiers (including '#'). Add a hash if sanitization changes
    // the identifier, so e.g. AB/C and AB:C cannot silently share a folder.
    // Reserve the ~ prefix for transformed names to avoid collisions with literal IDs.
    fun safeId(raw: String): String {
        require(validId(raw)) { "实验编号无效" }
        val id = raw.trim()
        var safe = unsafe.replace(id, "_").trim().trimEnd('.', ' ')
        if (safe.isEmpty() || safe == "." || safe == ".." || reserved.matches(safe) || safe.startsWith(".")) {
            safe = "_" + safe.trimStart('.').ifEmpty { "sample" }
        }
        val prefix = truncateUtf8(safe, 100)
        return if (prefix != id || id.startsWith("~")) "~${prefix}_${hash(id).take(12)}" else prefix
    }

    fun hash(text: String): String = MessageDigest.getInstance("SHA-256")
        .digest(text.toByteArray(StandardCharsets.UTF_8)).joinToString("") {
            (it.toInt() and 0xff).toString(16).padStart(2, '0')
        }

    private fun truncateUtf8(text: String, max: Int): String {
        val result = StringBuilder()
        var bytes = 0
        var i = 0
        while (i < text.length) {
            val cp = text.codePointAt(i)
            val part = String(Character.toChars(cp))
            val length = part.toByteArray(StandardCharsets.UTF_8).size
            if (bytes + length > max) break
            result.append(part)
            bytes += length
            i += Character.charCount(cp)
        }
        return result.toString().trimEnd('.', ' ')
    }

    fun directory(safeId: String) = "DCIM/LabCamera/$safeId/"

    fun name(safeId: String, pattern: NamePattern, sequence: Long, time: Instant, zone: ZoneId = ZoneId.systemDefault()): String {
        require(sequence > 0)
        val serial = sequence.toString().padStart(3, '0')
        val stamp = formatter.withZone(zone).format(time)
        val suffix = when (pattern) {
            NamePattern.SEQUENCE -> serial
            NamePattern.TIME -> stamp
            NamePattern.BOTH -> "${stamp}_$serial"
        }
        return "${safeId}_$suffix.jpg"
    }

    fun serialFromName(safeId: String, name: String): Long? {
        // Recognize only our sequence templates, not time-only or provider duplicate suffixes.
        val prefix = Regex.escape(safeId)
        return Regex("^${prefix}_(?:[0-9]{8}_[0-9]{6}_[0-9]{3}_)?([0-9]+)(?: \\([0-9]+\\))?\\.jpg$", RegexOption.IGNORE_CASE)
            .matchEntire(name)?.groupValues?.get(1)?.toLongOrNull()
    }
}
