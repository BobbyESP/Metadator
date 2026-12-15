/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.core.navigation.overlay

import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.SheetState
import androidx.compose.material3.SheetValue
import androidx.compose.material3.adaptive.ExperimentalMaterial3AdaptiveApi
import androidx.compose.material3.adaptive.currentWindowAdaptiveInfoV2
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.navigation3.runtime.NavEntry
import androidx.navigation3.runtime.NavMetadataKey
import androidx.navigation3.runtime.get
import androidx.navigation3.runtime.metadata
import androidx.navigation3.scene.OverlayScene
import androidx.navigation3.scene.Scene
import androidx.navigation3.scene.SceneStrategy
import androidx.navigation3.scene.SceneStrategyScope
import androidx.window.core.layout.WindowSizeClass
import com.bobbyesp.metadator.core.designsystem.blur.LocalBackdropSource
import com.bobbyesp.metadator.core.designsystem.component.surface.MetadatorBottomSheet

/** How an overlay destination is being presented. */
enum class OverlayPresentation {
    /** A modal bottom sheet, reachable with a thumb. */
    Sheet,

    /** A centred dialog, which is what a wide window has the room for. */
    Dialog,
}

/** What a destination asks for, which is not always what the window can give it. */
enum class OverlayPreference {
    /** A sheet whatever the window, for content that is a list of choices. */
    AlwaysSheet,

    /** A sheet where the window is narrow, a dialog where it is wide. */
    SheetOrDialog,
}

/**
 * Layout information provided to an overlay destination about its container. Destinations read this
 * instead of measuring the window directly because window metrics (such as device orientation) stop
 * matching once the destination renders inside a dialog or sheet.
 */
@Immutable
class OverlayContext
internal constructor(
    /** Container type hosting the destination so its layout can adapt accordingly. */
    val presentation: OverlayPresentation,

    /**
     * Whether the container is tall enough to stack header and body vertically. Determined from
     * available height rather than orientation, which only align on phones.
     */
    val hasRoomToStack: Boolean,
) {

    override fun equals(other: Any?): Boolean =
        this === other ||
            (other is OverlayContext &&
                presentation == other.presentation &&
                hasRoomToStack == other.hasRoomToStack)

    override fun hashCode(): Int = presentation.hashCode() * 31 + hasRoomToStack.hashCode()

    override fun toString(): String =
        "OverlayContext(presentation=$presentation, hasRoomToStack=$hasRoomToStack)"
}

/** Defaults to a full, tall window context for composables rendered outside an overlay scene. */
val LocalOverlayContext = staticCompositionLocalOf {
    OverlayContext(OverlayPresentation.Dialog, hasRoomToStack = true)
}

/**
 * Renders destinations marked with [OverlaySceneStrategy.overlay] above whatever else is on the
 * back stack, as a sheet or a dialog depending on the window.
 *
 * Which container a destination gets follows from the window and from the destination, and from
 * nothing about whoever navigated to it. Must be listed before the layout strategies — the first to
 * claim the topmost entry wins.
 */
class OverlaySceneStrategy<T : Any>(
    private val windowIsWide: Boolean,
    private val windowIsShort: Boolean,
) : SceneStrategy<T> {

    override fun SceneStrategyScope<T>.calculateScene(entries: List<NavEntry<T>>): Scene<T>? {
        val last = entries.lastOrNull() ?: return null
        val preference = last.metadata[OverlayKey] ?: return null

        // An overlay needs an entry beneath it because `overlaidEntries` cannot be empty; if it is
        // the sole entry on the stack, fall through to layout strategies to render it normally.
        val overlaid = entries.dropLast(1)
        if (overlaid.isEmpty()) return null

        val presentation =
            when (preference) {
                OverlayPreference.AlwaysSheet -> OverlayPresentation.Sheet
                OverlayPreference.SheetOrDialog ->
                    if (windowIsWide) OverlayPresentation.Dialog else OverlayPresentation.Sheet
            }

        val context = OverlayContext(presentation, hasRoomToStack = !windowIsShort)

        return when (presentation) {
            OverlayPresentation.Sheet -> SheetScene(last, overlaid, context, onBack)
            OverlayPresentation.Dialog -> DialogScene(last, overlaid, context)
        }
    }

    companion object {

        /** Marks an entry as an overlay, and says which container it would like. */
        fun overlay(
            preference: OverlayPreference = OverlayPreference.SheetOrDialog
        ): Map<String, Any> = metadata { put(OverlayKey, preference) }

        /**
         * Returns whether [top] in a stack of [stackSize] entries renders as an overlay, matching
         * [calculateScene] for callers that style content behind overlays.
         */
        fun isShownAsOverlay(top: NavEntry<*>, stackSize: Int): Boolean =
            stackSize > 1 && top.metadata[OverlayKey] != null

        internal object OverlayKey : NavMetadataKey<OverlayPreference>
    }
}

/**
 * Window breakpoints for overlay presentation, deliberately separate from the list-detail
 * breakpoint. Medium width ([WindowSizeClass.WIDTH_DP_MEDIUM_LOWER_BOUND]) is wide enough for a
 * centered dialog even when `calculatePaneScaffoldDirective` still shows a single pane beneath it.
 */
private object OverlayBreakpoints {

    /** Wide enough that a centred dialog reads better than a sheet reached with a thumb. */
    const val DIALOG_WIDTH_DP: Int = WindowSizeClass.WIDTH_DP_MEDIUM_LOWER_BOUND

    /** Tall enough that an overlay can put a header above its content and have both fit. */
    const val STACKING_HEIGHT_DP: Int = WindowSizeClass.HEIGHT_DP_MEDIUM_LOWER_BOUND
}

@OptIn(ExperimentalMaterial3AdaptiveApi::class)
@Composable
fun <T : Any> rememberOverlaySceneStrategy(): OverlaySceneStrategy<T> {
    val windowSizeClass = currentWindowAdaptiveInfoV2().windowSizeClass

    val windowIsWide = windowSizeClass.isWidthAtLeastBreakpoint(OverlayBreakpoints.DIALOG_WIDTH_DP)
    val windowIsShort =
        !windowSizeClass.isHeightAtLeastBreakpoint(OverlayBreakpoints.STACKING_HEIGHT_DP)

    return remember(windowIsWide, windowIsShort) {
        OverlaySceneStrategy(windowIsWide, windowIsShort)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
private data class SheetScene<T : Any>(
    val entry: NavEntry<T>,
    override val overlaidEntries: List<NavEntry<T>>,
    val overlayContext: OverlayContext,
    val onDismiss: () -> Unit,
) : OverlayScene<T> {

    override val key: Any = OverlaySceneKey(entry.contentKey, overlayContext)

    override val entries: List<NavEntry<T>> = listOf(entry)

    override val previousEntries: List<NavEntry<T>> = overlaidEntries

    /**
     * Captured from composition so [onRemove] can slide the sheet away before exit. Assigned via
     * `lateinit` because `SheetState` must be remembered in composition while scenes are built
     * outside composition, matching `AnimatedBottomSheetSample`.
     */
    private lateinit var sheetState: SheetState

    override val content: @Composable () -> Unit = {
        val state =
            rememberBottomSheetState(
                initialValue = SheetValue.Hidden,
                enabledValues = SheetHeights,
            )
        sheetState = state

        MetadatorBottomSheet(onDismissRequest = onDismiss, sheetState = state) {
            CompositionLocalProvider(LocalOverlayContext provides overlayContext) {
                entry.Content()
            }
        }
    }

    /**
     * Animates the sheet closed before leaving composition while `NavDisplay` keeps the popped
     * overlay alive. Without this, button or system back removes the sheet in a single frame
     * instead of animating like a drag. Guarded in case the scene is popped before composing.
     */
    override suspend fun onRemove() {
        if (::sheetState.isInitialized) sheetState.hide()
    }

    private companion object {

        /**
         * Omits the partially expanded state so the sheet opens to its content height and a single
         * back press closes the destination rather than collapsing first.
         */
        val SheetHeights = setOf(SheetValue.Hidden, SheetValue.Expanded)
    }
}

/**
 * Dialog destinations render their own `AlertDialog` window, so this scene provides
 * [LocalOverlayContext] without wrapping another dialog that would draw a second scrim.
 */
private data class DialogScene<T : Any>(
    val entry: NavEntry<T>,
    override val overlaidEntries: List<NavEntry<T>>,
    val overlayContext: OverlayContext,
) : OverlayScene<T> {

    override val key: Any = OverlaySceneKey(entry.contentKey, overlayContext)

    override val entries: List<NavEntry<T>> = listOf(entry)

    override val previousEntries: List<NavEntry<T>> = overlaidEntries

    override val content: @Composable () -> Unit = {
        // Clear Haze's MainActivity backdrop for popups inside dialogs; the dialog window itself
        // still gets system blur behind it via blurBehindDialogProperties().
        CompositionLocalProvider(
            LocalOverlayContext provides overlayContext,
            LocalBackdropSource provides null,
        ) {
            entry.Content()
        }
    }
}

/**
 * Includes the full [OverlayContext] in the scene key because `NavDisplay` reuses the first overlay
 * scene seen for a key, ensuring mid-overlay window resizes rebuild with updated context.
 */
private data class OverlaySceneKey(val contentKey: Any, val overlayContext: OverlayContext)
