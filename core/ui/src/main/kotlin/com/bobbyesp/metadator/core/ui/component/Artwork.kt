/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.core.ui.component

import android.content.Context
import android.graphics.Bitmap
import android.util.LruCache
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.IntSize
import coil3.compose.AsyncImage
import coil3.imageLoader
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.request.allowHardware
import coil3.request.crossfade
import coil3.toBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Displays cover artwork from embedded image bytes, a `content://` URI, or a URL. Shows a same-size
 * tonal music-note placeholder while missing or on load failure so lists never jump.
 *
 * @param cacheKey Shared key for places showing the same cover at different sizes (such as shared
 *   elements) so newly composed instances start from the already-loaded image instead of blank.
 */
@Composable
fun ArtworkImage(
    model: Any?,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    shape: Shape = MaterialTheme.shapes.medium,
    placeholderIconFraction: Float = 0.45f,
    cacheKey: String? = null,
    context: Context = LocalContext.current,
) {
    var failed by remember(model) { mutableStateOf(false) }
    val request =
        remember(context, model, cacheKey) {
            ImageRequest.Builder(context)
                .data(model)
                .crossfade(true)
                .memoryCacheKey(cacheKey)
                .placeholderMemoryCacheKey(cacheKey)
                .build()
        }
    Box(
        modifier =
            modifier.clip(shape).background(MaterialTheme.colorScheme.surfaceContainerHighest),
        contentAlignment = Alignment.Center,
    ) {
        if (model == null || failed) {
            Icon(
                imageVector = Icons.Rounded.MusicNote,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.fillMaxSize(placeholderIconFraction),
            )
        }
        if (model != null && !failed) {
            AsyncImage(
                model = request,
                contentDescription = contentDescription,
                contentScale = ContentScale.Crop,
                onError = { failed = true },
                modifier = Modifier.fillMaxSize(),
            )
        }
    }
}

/**
 * Loads a cover ahead of showing it, at the size it will be shown, so that an [ArtworkImage] with
 * the same [cacheKey] has it from its first frame. Returns once it is loaded or cannot be.
 */
suspend fun preloadArtwork(context: Context, model: Any, cacheKey: String?, size: IntSize) {
    val request =
        ImageRequest.Builder(context)
            .data(model)
            .memoryCacheKey(cacheKey)
            .apply { if (size.width > 0 && size.height > 0) size(size.width, size.height) }
            .build()
    context.imageLoader.execute(request)
}

/**
 * Downsamples a cover into a soft color wash that can be stretched across a screen without applying
 * a runtime blur. Returns `null` while loading or if the cover cannot be decoded.
 *
 * Downscales by iterative halving instead of requesting a tiny decode size because decoders skip
 * pixels rather than averaging them, which turns fine artwork detail into noise.
 */
@Composable
fun rememberArtworkWash(model: Any?, cacheKey: String? = null): ImageBitmap? {
    val context = LocalContext.current
    val wash by
        produceState<ImageBitmap?>(initialValue = null, model, cacheKey) {
            value = if (model == null) null else loadArtworkWash(context, model, cacheKey)
        }
    return wash
}

/**
 * Suspending counterpart to [rememberArtworkWash] for callers that distinguish loading from decode
 * failure, returning `null` only on failure. Caches recent washes by [cacheKey] because both the
 * player backdrop and cover glow request the same wash.
 */
suspend fun loadArtworkWash(context: Context, model: Any, cacheKey: String? = null): ImageBitmap? {
    cacheKey?.let(Washes::get)?.let {
        return it
    }
    val wash = withContext(Dispatchers.Default) { loadWash(context, model, cacheKey) }
    if (wash != null && cacheKey != null) Washes.put(cacheKey, wash)
    return wash
}

// Each wash is at most 128 px (~64 KB), so caching the last four is inexpensive.
private val Washes = LruCache<String, ImageBitmap>(4)

/** Clears cached downsampled washes after cover artwork is edited. */
fun clearArtworkWashes() {
    Washes.evictAll()
}

private suspend fun loadWash(context: Context, model: Any, cacheKey: String?): ImageBitmap? {
    val request =
        ImageRequest.Builder(context)
            .data(model)
            .size(WASH_SOURCE_SIDE)
            .allowHardware(false)
            .apply { cacheKey?.let { memoryCacheKey("$it#wash") } }
            .build()
    val image = (context.imageLoader.execute(request) as? SuccessResult)?.image ?: return null
    var bitmap = image.toBitmap()
    // Halving with bilinear filtering averages each 2x2 block cleanly; larger steps skip pixels.
    while (maxOf(bitmap.width, bitmap.height) > WASH_SIDE) {
        bitmap =
            Bitmap.createScaledBitmap(
                bitmap,
                (bitmap.width / 2).coerceAtLeast(1),
                (bitmap.height / 2).coerceAtLeast(1),
                true,
            )
    }
    // Step back up by doubling with bilinear filtering so stretching the small grid does not show
    // diamond-shaped interpolation creases.
    while (maxOf(bitmap.width, bitmap.height) < WASH_SMOOTH_SIDE) {
        bitmap = Bitmap.createScaledBitmap(bitmap, bitmap.width * 2, bitmap.height * 2, true)
    }
    return bitmap.asImageBitmap()
}

// Initial decode size before iterative averaging, large enough to avoid decoder pixel skipping.
private const val WASH_SOURCE_SIDE = 128

// Longest side in pixels after downscaling, controlling how much artwork structure survives.
private const val WASH_SIDE = 16

private const val WASH_SMOOTH_SIDE = 128
