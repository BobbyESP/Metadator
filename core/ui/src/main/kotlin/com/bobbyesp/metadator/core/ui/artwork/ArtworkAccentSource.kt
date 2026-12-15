/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.core.ui.artwork

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.core.net.toUri
import androidx.palette.graphics.Palette
import com.bobbyesp.metadator.core.common.AppDispatchers
import kotlinx.coroutines.withContext

/**
 * The color a cover gives the screen that shows it, as an ARGB int for `MetadatorAccentTheme`.
 * Keeps `Context` and bitmaps out of ViewModels.
 */
interface ArtworkAccentSource {
    /** From a picture's bytes, as embedded in a file. Null when they are not a picture. */
    suspend fun fromBytes(bytes: ByteArray): Int?

    /** From a picture behind a `content://` URI, as the library's covers are. */
    suspend fun fromUri(uri: String): Int?
}

class AndroidArtworkAccentSource(
    private val context: Context,
    private val dispatchers: AppDispatchers,
) : ArtworkAccentSource {

    override suspend fun fromBytes(bytes: ByteArray): Int? =
        withContext(dispatchers.default) { runCatching { accentOf(bytes) }.getOrNull() }

    override suspend fun fromUri(uri: String): Int? =
        withContext(dispatchers.io) {
            // Decode bounds first and stream directly into a downsampled bitmap so oversized cover
            // images are never buffered whole in memory.
            val sample =
                runCatching {
                    val parsed = uri.toUri()
                    val resolver = context.contentResolver
                    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                    resolver.openInputStream(parsed)?.use {
                        BitmapFactory.decodeStream(it, null, bounds)
                    }
                    if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return@runCatching null
                    val options =
                        BitmapFactory.Options().apply {
                            inSampleSize = sampleSizeFor(bounds.outWidth, bounds.outHeight)
                        }
                    resolver.openInputStream(parsed)?.use {
                        BitmapFactory.decodeStream(it, null, options)
                    }
                }
                    .getOrNull() ?: return@withContext null
            withContext(dispatchers.default) { extractAccent(sample) }
        }

    private fun accentOf(bytes: ByteArray): Int? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        val sample =
            BitmapFactory.decodeByteArray(
                bytes,
                0,
                bytes.size,
                BitmapFactory.Options().apply {
                    inSampleSize = sampleSizeFor(bounds.outWidth, bounds.outHeight)
                },
            ) ?: return null
        return extractAccent(sample)
    }

    private fun extractAccent(sample: Bitmap): Int? {
        return try {
            val palette = Palette.from(sample).generate()
            (palette.vibrantSwatch ?: palette.dominantSwatch)?.rgb
        } finally {
            sample.recycle()
        }
    }

    private fun sampleSizeFor(width: Int, height: Int): Int {
        var sample = 1
        val longest = maxOf(width, height)
        while (longest / (sample * 2) >= SAMPLE_EDGE_PX) sample *= 2
        return sample
    }

    private companion object {
        const val SAMPLE_EDGE_PX = 128
    }
}
