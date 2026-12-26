package com.labcamera.android.camera

val ratios = listOf("4:3", "16:9", "1:1")
fun cropSize(width: Int, height: Int, ratio: Int): Pair<Int, Int> {
    val (a,b) = ratios[ratio].split(":").map(String::toInt)
    val unit = minOf(maxOf(width,height) / a, minOf(width,height) / b)
    return if (width >= height) a * unit to b * unit else b * unit to a * unit
}
