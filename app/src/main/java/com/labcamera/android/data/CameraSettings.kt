package com.labcamera.android.data

import android.content.Context
import org.json.JSONArray

enum class Corner(val label: String, val right: Boolean, val bottom: Boolean) {
    BOTTOM_LEFT("左下", false, true),
    BOTTOM_RIGHT("右下", true, true),
    TOP_LEFT("左上", false, false),
    TOP_RIGHT("右上", true, false)
}

enum class NamePattern(val label: String) {
    SEQUENCE("编号 + 序号"),
    TIME("编号 + 时间"),
    BOTH("编号 + 时间 + 序号")
}

data class CameraSettings(
    val corner: Corner = Corner.BOTTOM_LEFT,
    val fontPercent: Float = 4.3f,
    val background: Boolean = true,
    val opacity: Int = 65,
    val date: Boolean = false,
    val pattern: NamePattern = NamePattern.SEQUENCE,
    val quality: Int = 98,
    val grid: Boolean = false
)

class SettingsRepository(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences("lab_camera", Context.MODE_PRIVATE)

    fun currentId(): String = prefs.getString("sample", "").orEmpty()
    fun history(): List<String> = runCatching {
        val array = JSONArray(prefs.getString("history", "[]"))
        List(array.length()) { array.getString(it) }
    }.getOrDefault(emptyList())

    fun saveId(raw: String) {
        val id = raw.trim()
        val history = (listOf(id) + history()).filter(String::isNotBlank).distinct().take(30)
        prefs.edit().putString("sample", id)
            .putString("history", JSONArray(history).toString()).apply()
    }

    fun settings() = CameraSettings(
        corner = enumValue(prefs.getString("corner", null), Corner.BOTTOM_LEFT),
        fontPercent = prefs.getFloat("size", 4.3f).coerceIn(2f, 8f),
        background = prefs.getBoolean("background", true),
        opacity = prefs.getInt("opacity", 65).coerceIn(0, 100),
        date = prefs.getBoolean("date", false),
        pattern = enumValue(prefs.getString("pattern", null), NamePattern.SEQUENCE),
        quality = prefs.getInt("quality", 98).coerceIn(80, 100),
        grid = prefs.getBoolean("grid", false)
    )

    fun saveSettings(s: CameraSettings) {
        prefs.edit().putString("corner", s.corner.name).putFloat("size", s.fontPercent)
            .putBoolean("background", s.background).putInt("opacity", s.opacity)
            .putBoolean("date", s.date).putString("pattern", s.pattern.name)
            .putInt("quality", s.quality).putBoolean("grid", s.grid).apply()
    }

    private inline fun <reified T : Enum<T>> enumValue(value: String?, default: T): T =
        enumValues<T>().firstOrNull { it.name == value } ?: default
}
