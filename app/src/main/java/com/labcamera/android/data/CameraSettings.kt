package com.labcamera.android.data

import android.content.Context
import com.labcamera.android.camera.ShotOrientation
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
    val grid: Boolean = false,
    val fast: Boolean = false,
    val geo: Boolean = false,
    val flash: Int = 2,
    val ratio: Int = 0,
    val mark: Boolean = true,
    val ink: Int = -1,
    val paper: Int = 0xff000000.toInt(),
    val frame: Boolean = false,
    val edge: Int = 0xff9756ff.toInt(),
    val thickness: Int = 1,
    val selfie: Boolean = false,
    val cameraId: String = "",
    val physicalId: String = "",
    val extension: Int = 0,
    val lowLight: Boolean = true,
    val orientation: ShotOrientation = ShotOrientation.SENSOR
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

    private fun legacy() = CameraSettings(
        corner = enumValue(prefs.getString("corner", null), Corner.BOTTOM_LEFT),
        fontPercent = prefs.getFloat("size", 4.3f).coerceIn(2f, 8f),
        background = prefs.getBoolean("background", true),
        opacity = prefs.getInt("opacity", 65).coerceIn(0, 100),
        date = prefs.getBoolean("date", false),
        pattern = enumValue(prefs.getString("pattern", null), NamePattern.SEQUENCE),
        quality = prefs.getInt("quality", 98).coerceIn(80, 100),
        grid = prefs.getBoolean("grid", false)
    )


    fun names() = prefs.all.keys.filter { it.startsWith("preset.") }.map { it.removePrefix("preset.") }.sorted()
    fun defaultName() = prefs.getString("startup", "").orEmpty()
    fun startup(name: String) = prefs.edit().putString("startup", name).apply()
    fun remove(name: String) {
        if (name == defaultName()) startup("")
        prefs.edit().remove("preset.$name").apply()
    }
    fun settings(name: String = ""): CameraSettings {
        val fallback = legacy()
        val key = if (name.isEmpty()) "current" else "preset.$name"
        val json = runCatching { org.json.JSONObject(prefs.getString(key, "{}") ?: "{}") }
            .getOrElse { return fallback }
        return CameraSettings(
            corner = enumValue(json.optString("corner"), fallback.corner),
            fontPercent = json.optDouble("fontPercent", fallback.fontPercent.toDouble()).toFloat()
                .takeIf { it.isFinite() }?.coerceIn(2f, 8f) ?: fallback.fontPercent,
            background = json.optBoolean("background", fallback.background),
            opacity = json.optInt("opacity", fallback.opacity).coerceIn(0, 100),
            date = json.optBoolean("date", fallback.date),
            pattern = enumValue(json.optString("pattern"), fallback.pattern),
            quality = json.optInt("quality", fallback.quality).coerceIn(80, 100),
            grid = json.optBoolean("grid", fallback.grid),
            fast = json.optBoolean("fast", fallback.fast),
            geo = json.optBoolean("geo", fallback.geo),
            flash = json.optInt("flash", fallback.flash).coerceIn(0, 2),
            ratio = json.optInt("ratio", fallback.ratio).coerceIn(0, 2),
            mark = json.optBoolean("mark", fallback.mark),
            ink = json.optInt("ink", fallback.ink),
            paper = json.optInt("paper", fallback.paper),
            frame = json.optBoolean("frame", fallback.frame),
            edge = json.optInt("edge", fallback.edge),
            thickness = json.optInt("thickness", fallback.thickness).coerceIn(1, 20),
            cameraId = json.optString("cameraId", ""),
            physicalId = json.optString("physicalId", ""),
            selfie = json.optBoolean("selfie", fallback.selfie),
            extension = json.optInt("extension", fallback.extension).coerceIn(0, 2),
            lowLight = json.optBoolean("lowLight", fallback.lowLight),
            orientation = enumValue(json.optString("orientation"), fallback.orientation),
        )
    }
    fun saveSettings(s: CameraSettings, name: String = "") {
        val json = org.json.JSONObject()
            .put("corner", s.corner.name)
            .put("fontPercent", s.fontPercent.toDouble())
            .put("background", s.background)
            .put("opacity", s.opacity)
            .put("date", s.date)
            .put("pattern", s.pattern.name)
            .put("quality", s.quality)
            .put("grid", s.grid)
            .put("fast", s.fast)
            .put("geo", s.geo)
            .put("flash", s.flash)
            .put("ratio", s.ratio)
            .put("mark", s.mark)
            .put("ink", s.ink)
            .put("paper", s.paper)
            .put("frame", s.frame)
            .put("edge", s.edge)
            .put("thickness", s.thickness)
            .put("cameraId", s.cameraId)
            .put("physicalId", s.physicalId)
            .put("selfie", s.selfie)
            .put("extension", s.extension)
            .put("lowLight", s.lowLight)
            .put("orientation", s.orientation.name)
        prefs.edit().putString(if (name.isEmpty()) "current" else "preset.$name", json.toString()).apply()
    }

    private inline fun <reified T : Enum<T>> enumValue(value: String?, default: T): T =
        enumValues<T>().firstOrNull { it.name == value } ?: default
}
