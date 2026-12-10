/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.feature.editor

import android.content.Context
import android.graphics.BitmapFactory
import androidx.core.net.toUri
import com.bobbyesp.metadator.core.common.AppDispatchers
import com.bobbyesp.metadator.core.common.readAtMost
import com.bobbyesp.metadator.core.ui.artwork.ArtworkAccentSource
import kotlinx.coroutines.withContext

/** Dimensions, byte size, and dominant accent color extracted from cover artwork. */
data class ImageInfo(val width: Int, val height: Int, val sizeBytes: Int, val dominantColor: Int?) {
    val isSmall: Boolean
        get() = minOf(width, height) in 1 until SMALL_EDGE_PX

    companion object {
        /**
         * Minimum edge length in pixels before warning that artwork may appear blurry on lock
         * screens.
         */
        const val SMALL_EDGE_PX = 500
    }
}

class PickedImage(val bytes: ByteArray, val mimeType: String)

/** Reads and inspects artwork images so ViewModels stay independent of Android `Context`. */
interface ImageSource {
    suspend fun read(uri: String): PickedImage?

    suspend fun inspect(bytes: ByteArray): ImageInfo?
}

class AndroidImageSource(
    private val context: Context,
    private val dispatchers: AppDispatchers,
    private val accents: ArtworkAccentSource,
) : ImageSource {

    override suspend fun read(uri: String): PickedImage? =
        withContext(dispatchers.io) {
            runCatching {
                val parsed = uri.toUri()
                val resolver = context.contentResolver
                val bytes =
                    resolver.openInputStream(parsed)?.use { it.readAtMost(MAX_BYTES) }
                        ?: return@runCatching null
                val mime = resolver.getType(parsed) ?: sniff(bytes) ?: return@runCatching null
                PickedImage(bytes, mime)
            }
                .getOrNull()
        }

    override suspend fun inspect(bytes: ByteArray): ImageInfo? {
        val bounds =
            withContext(dispatchers.default) {
                BitmapFactory.Options().apply {
                    inJustDecodeBounds = true
                    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, this)
                }
            }
        if (bounds.outWidth <= 0) return null
        return ImageInfo(bounds.outWidth, bounds.outHeight, bytes.size, accents.fromBytes(bytes))
    }

    private fun sniff(bytes: ByteArray): String? =
        when {
            bytes.size > 3 && bytes[0] == 0xFF.toByte() && bytes[1] == 0xD8.toByte() -> "image/jpeg"
            bytes.size > 8 && bytes[0] == 0x89.toByte() && bytes[1] == 'P'.code.toByte() ->
                "image/png"

            else -> null
        }

    private companion object {
        const val MAX_BYTES = 20 * 1024 * 1024
    }
}
