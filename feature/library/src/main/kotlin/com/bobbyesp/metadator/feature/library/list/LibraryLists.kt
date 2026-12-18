/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.feature.library.list

import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FloatingToolbarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.bobbyesp.metadator.core.designsystem.theme.Spacing
import com.bobbyesp.metadator.feature.library.LibraryState
import com.bobbyesp.metadator.feature.library.LibraryTab

/** Holds each library tab's scroll state so switching tabs preserves scroll position. */
@Stable
internal class LibraryLists(
    val songs: LazyListState,
    val albums: LazyGridState,
    val artists: LazyListState,
    val folders: LazyListState,
) {
    /** Returns whether [tab]'s list has scrolled past [px] pixels. */
    fun scrolledPast(tab: LibraryTab, px: Int): Boolean {
        val index: Int
        val offset: Int
        when (tab) {
            LibraryTab.Albums -> {
                index = albums.firstVisibleItemIndex
                offset = albums.firstVisibleItemScrollOffset
            }
            else -> {
                val list =
                    when (tab) {
                        LibraryTab.Artists -> artists
                        LibraryTab.Folders -> folders
                        else -> songs
                    }
                index = list.firstVisibleItemIndex
                offset = list.firstVisibleItemScrollOffset
            }
        }
        return index > 0 || offset >= px
    }

    /**
     * Returns scroll progress away from the top of [tab]'s list as a fraction of [px], clamped
     * to 1.
     */
    fun fromTop(tab: LibraryTab, px: Float): Float {
        val (index, offset) =
            when (tab) {
                LibraryTab.Albums ->
                    albums.firstVisibleItemIndex to albums.firstVisibleItemScrollOffset
                else ->
                    list(tab).let { it.firstVisibleItemIndex to it.firstVisibleItemScrollOffset }
            }
        return if (index > 0) 1f else (offset / px).coerceIn(0f, 1f)
    }

    /**
     * Returns how much scrollable content remains below the viewport in [tab]'s list, as a fraction
     * of [px].
     */
    fun fromEnd(tab: LibraryTab, px: Float): Float {
        val hidden: Int
        if (tab == LibraryTab.Albums) {
            val info = albums.layoutInfo
            val last = info.visibleItemsInfo.lastOrNull() ?: return 0f
            if (last.index < info.totalItemsCount - 1) return 1f
            val bottom = info.visibleItemsInfo.maxOf { it.offset.y + it.size.height }
            hidden = bottom - (info.viewportEndOffset - info.afterContentPadding)
        } else {
            val info = list(tab).layoutInfo
            val last = info.visibleItemsInfo.lastOrNull() ?: return 0f
            if (last.index < info.totalItemsCount - 1) return 1f
            hidden = last.offset + last.size - (info.viewportEndOffset - info.afterContentPadding)
        }
        return (hidden / px).coerceIn(0f, 1f)
    }

    private fun list(tab: LibraryTab): LazyListState =
        when (tab) {
            LibraryTab.Artists -> artists
            LibraryTab.Folders -> folders
            else -> songs
        }
}

@Composable
internal fun rememberLibraryLists(): LibraryLists {
    val songs = rememberLazyListState()
    val albums = rememberLazyGridState()
    val artists = rememberLazyListState()
    val folders = rememberLazyListState()
    return remember(songs, albums, artists, folders) {
        LibraryLists(songs, albums, artists, folders)
    }
}

/** Height of the top fade gradient where scrolled list items pass behind the header. */
internal val TopFade = 32.dp

/**
 * Maximum share of the viewport height reserved for the bottom edge fade. Portrait rarely hits this
 * cap, whereas landscape needs it so the player clearance does not fade nearly the whole list.
 */
internal const val BottomFadeMaxFraction = 0.2f

/**
 * Clearance between the navigation bar and the selection toolbar, lifting it above the mini player
 * when active.
 */
internal fun selectionToolbarLift(playerActive: Boolean): Dp =
    if (playerActive) Spacing.floatingClearance - Spacing.small else Spacing.large

@Composable
internal fun listBottomClearance(state: LibraryState): Dp =
    listBottomClearance(selecting = state.selecting, playerActive = state.playerActive)

/**
 * Computes bottom content padding covering the navigation bar and any floating controls so the last
 * item can always scroll completely into view.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun listBottomClearance(selecting: Boolean, playerActive: Boolean): Dp {
    val navigationBar = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val floating =
        when {
            selecting ->
                selectionToolbarLift(playerActive) +
                    FloatingToolbarDefaults.ContainerSize +
                    Spacing.small
            playerActive -> Spacing.floatingClearance
            else -> Spacing.large
        }
    return navigationBar + floating
}
