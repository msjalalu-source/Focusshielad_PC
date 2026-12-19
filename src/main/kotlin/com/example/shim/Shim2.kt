package com.example.shim

import androidx.compose.ui.graphics.ImageBitmap

class PcIcon
class PcBitmap

class PcPackageManager {
    fun getApplicationIcon(packageName: String): PcIcon =
        throw UnsupportedOperationException("No program icons on PC yet")

    fun getApplicationInfo(packageName: String, flags: Int): Any =
        throw UnsupportedOperationException("No app info on PC")

    fun getApplicationLabel(info: Any): CharSequence = ""
}

class Context {
    val packageName: String = "FocusShield"
    val packageManager: PcPackageManager = PcPackageManager()
}

fun PcIcon.toBitmap(width: Int, height: Int): PcBitmap = PcBitmap()

fun PcBitmap.asImageBitmap(): ImageBitmap =
    throw UnsupportedOperationException("No bitmaps on PC yet")
