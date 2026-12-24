/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.core.database

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import com.bobbyesp.metadator.tags.api.model.EmbeddedPicture
import java.io.File
import kotlin.math.max

/**
 * Downscaled copies of backed-up pictures shown in edit history. A preview is either valid or
 * absent, so failures leave a single row without a cover instead of breaking the rest of history.
 */
internal object PicturePreviews {
    /** Wide enough for a history row on the densest screens. */
    private const val MAX_SIDE = 320
    private const val QUALITY = 85

    /** Preserves transparency using PNG because JPEG would render alpha against black. */
    private enum class Format(
        val suffix: String,
        val mimeType: String,
        val compress: Bitmap.CompressFormat,
    ) {
        Jpeg(".preview.jpg", "image/jpeg", Bitmap.CompressFormat.JPEG),
        Png(".preview.png", "image/png", Bitmap.CompressFormat.PNG),
    }

    /** Returns the preview for [source], generating and caching it beside [source] on first use. */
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

    fun delete(source: File) = Format.entries.forEach { previewFile(source, it).delete() }

    private fun previewFile(source: File, format: Format) = File(source.path + format.suffix)

    private fun write(source: File): Pair<File, Format>? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(source.path, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        var sample = 1
        while (max(bounds.outWidth, bounds.outHeight) / (sample * 2) >= MAX_SIDE) sample *= 2
        val options = BitmapFactory.Options().apply { inSampleSize = sample }
        val bitmap = BitmapFactory.decodeFile(source.path, options) ?: return null
        // Write to a unique temp file so concurrent history loads never overwrite each other.
        val partial = File.createTempFile("${source.name}-preview-", ".partial", source.parentFile)
        try {
            val format = if (bitmap.hasAlpha()) Format.Png else Format.Jpeg
            val written =
                partial.outputStream().use { bitmap.compress(format.compress, QUALITY, it) }
            val target = previewFile(source, format)
            // Another concurrent load may have already created the target preview, and either copy
            // is fine.
            if (!written || !(partial.renameTo(target) || target.exists())) return null
            return target to format
        } finally {
            partial.delete()
            bitmap.recycle()
        }
    }
}
