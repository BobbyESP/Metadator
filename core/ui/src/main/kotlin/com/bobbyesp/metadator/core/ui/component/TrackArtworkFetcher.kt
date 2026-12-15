/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.core.ui.component

import android.graphics.BitmapFactory
import android.os.Build
import android.util.Size
import androidx.core.net.toUri
import coil3.ImageLoader
import coil3.asImage
import coil3.decode.DataSource
import coil3.fetch.FetchResult
import coil3.fetch.Fetcher
import coil3.fetch.ImageFetchResult
import coil3.key.Keyer
import coil3.request.Options
import coil3.size.pxOrElse
import com.bobbyesp.metadator.core.model.Track

/**
 * Coil model representing a single song's own embedded artwork, versioned by [version]
 * (`dateModifiedEpochSeconds`) so saving a new cover immediately invalidates stale cached bitmaps.
 */
data class TrackArtworkModel(
    val audioUri: String,
    val fallbackUri: String?,
    val version: Long,
)

/** Builds a versioned per-track artwork model for Coil. */
fun Track.artworkModel(): TrackArtworkModel =
    TrackArtworkModel(
        audioUri = ref.uri,
        fallbackUri = artworkRef?.uri,
        version = dateModifiedEpochSeconds,
    )

/** Keys [TrackArtworkModel] by track URI and modification timestamp. */
class TrackArtworkKeyer : Keyer<TrackArtworkModel> {
    override fun key(data: TrackArtworkModel, options: Options): String =
        "track-art:${data.audioUri}@${data.version}"
}

/**
 * Loads each song's own embedded artwork on Android 10+ via `ContentResolver.loadThumbnail`,
 * avoiding MediaStore's per-album cached `albumart/<albumId>` URI that fails to reflect per-track
 * cover edits. Falls back to [TrackArtworkModel.fallbackUri] on Android 8–9.
 */
class TrackArtworkFetcher(
    private val data: TrackArtworkModel,
    private val options: Options,
) : Fetcher {

    override suspend fun fetch(): FetchResult? {
        val resolver = options.context.contentResolver
        val width = options.size.width.pxOrElse { DEFAULT_THUMBNAIL_PX }.coerceIn(64, MAX_PX)
        val height = options.size.height.pxOrElse { DEFAULT_THUMBNAIL_PX }.coerceIn(64, MAX_PX)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val bitmap =
                runCatching {
                    resolver.loadThumbnail(data.audioUri.toUri(), Size(width, height), null)
                }
                    .getOrNull() ?: return null
            return ImageFetchResult(
                image = bitmap.asImage(),
                isSampled = true,
                dataSource = DataSource.DISK,
            )
        }
        val fallback = data.fallbackUri?.toUri() ?: return null
        val targetEdge = maxOf(width, height)
        val sampleSize =
            runCatching {
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                resolver.openInputStream(fallback)?.use {
                    BitmapFactory.decodeStream(it, null, bounds)
                }
                if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
                computeSampleSize(bounds.outWidth, bounds.outHeight, targetEdge)
            }
                .getOrNull() ?: return null
        val bitmap =
            runCatching {
                resolver.openInputStream(fallback)?.use {
                    BitmapFactory.decodeStream(
                        it,
                        null,
                        BitmapFactory.Options().apply { inSampleSize = sampleSize },
                    )
                }
            }
                .getOrNull() ?: return null
        return ImageFetchResult(
            image = bitmap.asImage(),
            isSampled = sampleSize > 1,
            dataSource = DataSource.DISK,
        )
    }

    private fun computeSampleSize(width: Int, height: Int, targetEdge: Int): Int {
        var sample = 1
        val longest = maxOf(width, height)
        while (longest / (sample * 2) >= targetEdge) sample *= 2
        return sample
    }

    class Factory : Fetcher.Factory<TrackArtworkModel> {
        override fun create(
            data: TrackArtworkModel,
            options: Options,
            imageLoader: ImageLoader,
        ): Fetcher = TrackArtworkFetcher(data, options)
    }

    private companion object {
        const val DEFAULT_THUMBNAIL_PX = 512
        const val MAX_PX = 1024
    }
}
