/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator

import android.app.Application
import android.content.Context
import androidx.compose.foundation.ComposeFoundationFlags
import androidx.compose.foundation.ExperimentalFoundationApi
import coil3.ImageLoader
import coil3.SingletonImageLoader
import coil3.memory.MemoryCache
import com.bobbyesp.metadator.core.domain.analytics.UsageTracker
import com.bobbyesp.metadator.core.ui.component.TrackArtworkFetcher
import com.bobbyesp.metadator.core.ui.component.TrackArtworkKeyer
import com.bobbyesp.metadator.di.appModules
import com.bobbyesp.metadator.tags.taglib.FileWriteSafetyCache
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import org.koin.android.ext.android.get
import org.koin.android.ext.koin.androidContext
import org.koin.android.ext.koin.androidLogger
import org.koin.core.context.startKoin
import org.koin.core.logger.Level

class App : Application(), SingletonImageLoader.Factory {
    override fun onCreate() {
        super.onCreate()
        disableSmartSelection()
        startKoin {
            androidLogger(if (BuildConfig.DEBUG) Level.INFO else Level.NONE)
            androidContext(this@App)
            modules(appModules)
        }
        get<UsageTracker>().start()
        val safetyCache = get<FileWriteSafetyCache>()
        CoroutineScope(Dispatchers.IO).launch { safetyCache.pruneStale() }
    }

    override fun newImageLoader(context: Context): ImageLoader =
        ImageLoader.Builder(context)
            // Keep Coil's in-memory bitmap cache conservative so large music libraries and
            // embedded cover edits share the standard ART heap without triggering OOMs.
            .memoryCache {
                MemoryCache.Builder().maxSizePercent(context, MEMORY_CACHE_PERCENT).build()
            }
            .components {
                add(TrackArtworkKeyer())
                add(TrackArtworkFetcher.Factory())
            }
            .build()

    /**
     * Compose asks the system to extend a long-press selection using the offsets from when the
     * press began. It crashes when the text has become shorter by the time the finger lifts.
     */
    @OptIn(ExperimentalFoundationApi::class)
    private fun disableSmartSelection() {
        ComposeFoundationFlags.isSmartSelectionEnabled = false
    }

    private companion object {
        const val MEMORY_CACHE_PERCENT = 0.12
    }
}
