package com.labcamera.android.ui

internal fun uploadChannels(folder: String, hook: String) = buildSet {
    if (folder.isNotBlank()) add("dav")
    if (hook.isNotBlank()) add("robot")
}

internal fun initialSelection(available: Set<String>, saved: Set<String>?): Set<String> =
    if (available.size <= 1) available else available.intersect(saved.orEmpty())
