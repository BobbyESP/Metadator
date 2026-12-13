/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator

import androidx.activity.compose.LocalActivity
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import androidx.navigation3.runtime.NavKey
import com.bobbyesp.metadator.analytics.api.Analytics
import com.bobbyesp.metadator.analytics.api.AnalyticsEvent
import com.bobbyesp.metadator.analytics.api.Screen
import com.bobbyesp.metadator.core.model.CollectionType
import com.bobbyesp.metadator.core.navigation.About
import com.bobbyesp.metadator.core.navigation.AppearanceSettings
import com.bobbyesp.metadator.core.navigation.BatchEditor
import com.bobbyesp.metadator.core.navigation.BatchLyrics
import com.bobbyesp.metadator.core.navigation.Collection
import com.bobbyesp.metadator.core.navigation.Editor
import com.bobbyesp.metadator.core.navigation.EditorSettings
import com.bobbyesp.metadator.core.navigation.Library
import com.bobbyesp.metadator.core.navigation.LibrarySettings
import com.bobbyesp.metadator.core.navigation.LookupSettings
import com.bobbyesp.metadator.core.navigation.LyricsEditor
import com.bobbyesp.metadator.core.navigation.Settings
import kotlinx.coroutines.flow.filterNotNull
import org.koin.androidx.compose.koinViewModel

/** Remembers the last screen reported, so that rotating the device does not report it again. */
internal class ScreenReporter(private val analytics: Analytics) : ViewModel() {
    private var last: Screen? = null

    fun onScreen(screen: Screen) {
        if (screen == last) return
        last = screen
        analytics.log(AnalyticsEvent.ScreenView(screen))
    }

    /**
     * Clears the last screen when the app leaves the foreground so returning reports a new view.
     */
    fun onLeft() {
        last = null
    }
}

/**
 * Reports the screen the user is on as it changes, and again when the app comes back to it.
 * [screen] is read in a snapshot; null leaves the last one.
 */
@Composable
internal fun TrackScreens(screen: () -> Screen?) {
    val reporter: ScreenReporter = koinViewModel()
    val lifecycleOwner = LocalLifecycleOwner.current
    val activity = LocalActivity.current
    val current by rememberUpdatedState(screen)
    LaunchedEffect(reporter, lifecycleOwner, activity) {
        lifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
            try {
                snapshotFlow { current() }.filterNotNull().collect(reporter::onScreen)
            } finally {
                if (activity?.isChangingConfigurations != true) reporter.onLeft()
            }
        }
    }
}

internal val NavKey.screen: Screen?
    get() =
        when (this) {
            Library -> Screen.Library
            is Collection ->
                when (type) {
                    CollectionType.Album -> Screen.Album
                    CollectionType.Artist -> Screen.Artist
                    CollectionType.Folder -> Screen.Folder
                }

            is Editor -> Screen.Editor
            is LyricsEditor -> Screen.LyricsEditor
            is BatchEditor -> Screen.BatchEditor
            is BatchLyrics -> Screen.BatchLyrics
            Settings -> Screen.Settings
            AppearanceSettings -> Screen.AppearanceSettings
            EditorSettings -> Screen.EditorSettings
            LibrarySettings -> Screen.LibrarySettings
            LookupSettings -> Screen.LookupSettings
            About -> Screen.About
            else -> null
        }
