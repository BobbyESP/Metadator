/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.core.database

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import com.bobbyesp.metadator.tags.api.EmbeddedPicture
import java.io.File
import kotlin.math.max

/**
 * Small copies of the pictures a backup keeps, for its history to show. A preview is only ever
 * missing, never broken: one that cannot be made or read leaves its row without a cover, and the
 * rest of the history still loads.
 */
internal object PicturePreviews {
    /** Wide enough for a history row on the densest screens. */
    private const val MAX_SIDE = 320
    private const val QUALITY = 85

    /** A cover with transparency keeps it: as a JPEG it would show on black. */
    private enum class Format(
        val suffix: String,
        val mimeType: String,
        val compress: Bitmap.CompressFormat,
    ) {
        Jpeg(".preview.jpg", "image/jpeg", Bitmap.CompressFormat.JPEG),
        Png(".preview.png", "image/png", Bitmap.CompressFormat.PNG),
    }

    /** The preview of [source], made the first time it is asked for and kept next to it. */
    fun of(source: File): EmbeddedPicture? =
        try {
            val kept =
                Format.entries.firstNotNullOfOrNull { format ->
                    previewFile(source, format).takeIf { it.exists() }?.let { it to format }
                }
            val (file, format) = kept ?: write(source) ?: return null
            EmbeddedPicture(file.readBytes(), format.mimeType)
        } catch (_: Exception) {
            null
        }

    private fun previewFile(source: File, format: Format) = File(source.path + format.suffix)

    private fun write(source: File): Pair<File, Format>? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(source.path, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        var sample = 1
        while (max(bounds.outWidth, bounds.outHeight) / (sample * 2) >= MAX_SIDE) sample *= 2
        val options = BitmapFactory.Options().apply { inSampleSize = sample }
        val bitmap = BitmapFactory.decodeFile(source.path, options) ?: return null
        // Its own name, so two histories loading at once never write the same file.
        val partial = File.createTempFile("${source.name}-preview-", ".partial", source.parentFile)
        try {
            val format = if (bitmap.hasAlpha()) Format.Png else Format.Jpeg
            val written =
                partial.outputStream().use { bitmap.compress(format.compress, QUALITY, it) }
            val target = previewFile(source, format)
            // Another load may have finished the same preview first: either copy will do.
            if (!written || !(partial.renameTo(target) || target.exists())) return null
            return target to format
        } finally {
            partial.delete()
            bitmap.recycle()
        }
    }
}
