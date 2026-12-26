package com.labcamera.android.ui

internal fun newer(tag: String, current: String): Boolean {
    fun parts(version: String) = version.removePrefix("v").split(".").map { it.toIntOrNull() ?: -1 }
    val a = parts(tag)
    val b = parts(current)
    if (a.size != 3 || b.size != 3 || a.any { it < 0 }) return false
    val index = a.indices.firstOrNull { a[it] != b[it] } ?: return false
    return a[index] > b[index]
}
