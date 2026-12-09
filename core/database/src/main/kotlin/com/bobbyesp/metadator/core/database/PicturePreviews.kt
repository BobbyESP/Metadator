/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.core.database

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import java.io.File
import java.io.IOException
import kotlin.math.max

/** Small copies of the pictures a backup keeps, for its history to show. */
internal object PicturePreviews {
    const val MIME_TYPE = "image/jpeg"

    /** Wide enough for a history row on the densest screens. */
    private const val MAX_SIDE = 320
    private const val QUALITY = 85

    /** False when [source] is not a picture Android can read. */
    fun write(source: File, target: File): Boolean {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(source.path, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return false
        var sample = 1
        while (max(bounds.outWidth, bounds.outHeight) / (sample * 2) >= MAX_SIDE) sample *= 2
        val options = BitmapFactory.Options().apply { inSampleSize = sample }
        val bitmap = BitmapFactory.decodeFile(source.path, options) ?: return false
        return try {
            val written = File(target.path + ".partial")
            written.outputStream().use { bitmap.compress(Bitmap.CompressFormat.JPEG, QUALITY, it) }
            written.renameTo(target)
        } catch (_: IOException) {
            false
        } finally {
            bitmap.recycle()
        }
    }
}
