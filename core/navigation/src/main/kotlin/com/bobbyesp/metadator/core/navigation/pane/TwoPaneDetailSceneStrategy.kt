/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.core.navigation.pane

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.VerticalDivider
import androidx.compose.material3.adaptive.ExperimentalMaterial3AdaptiveApi
import androidx.compose.material3.adaptive.currentWindowAdaptiveInfoV2
import androidx.compose.material3.adaptive.layout.calculatePaneScaffoldDirective
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.navigation3.runtime.NavEntry
import androidx.navigation3.runtime.NavKey
import androidx.navigation3.runtime.NavMetadataKey
import androidx.navigation3.runtime.get
import androidx.navigation3.runtime.metadata
import androidx.navigation3.scene.Scene
import androidx.navigation3.scene.SceneStrategy
import androidx.navigation3.scene.SceneStrategyScope

/**
 * Adaptive two-pane Navigation 3 [SceneStrategy] supporting both expand-on-select flows (such as
 * Library or Collection expanding full width until a song opens in the Editor) and persistent
 * two-pane flows (such as Settings showing a default detail placeholder).
 *
 * Matching [listPane] and [detailPane] entries share a `sceneKey` so unrelated details (for example
 * `LibrarySettings` opened directly from the Library) stay single-pane, and swapping details keeps
 * the scene key stable so transitions occur inside the right pane rather than across the whole
 * window.
 */
class TwoPaneDetailSceneStrategy(
    private val canShowTwoPanes: Boolean,
    private val hingeBounds: Rect?,
    private val activeKey: () -> NavKey?,
) : SceneStrategy<NavKey> {

    override fun SceneStrategyScope<NavKey>.calculateScene(
        entries: List<NavEntry<NavKey>>
    ): Scene<NavKey>? {
        if (!canShowTwoPanes) return null
        val last = entries.lastOrNull() ?: return null

        val detailMeta = last.metadata[DetailKey]
        if (detailMeta != null) {
            val listEntry =
                entries.dropLast(1).findLast { entry ->
                    entry.metadata[ListKey]?.sceneKey == detailMeta.sceneKey
                } ?: return null
            return TwoPaneDetailScene(
                key = TwoPaneSceneKey(detailMeta.sceneKey, listEntry.contentKey),
                previousEntries = entries.dropLast(1),
                listEntry = listEntry,
                detailEntry = last,
                detailPlaceholder = null,
                activeDetail = activeKey(),
                hingeBounds = hingeBounds,
            )
        }

        val listMeta = last.metadata[ListKey]
        if (listMeta != null && listMeta.detailPlaceholder != null) {
            return TwoPaneDetailScene(
                key = TwoPaneSceneKey(listMeta.sceneKey, last.contentKey),
                previousEntries = entries.dropLast(1),
                listEntry = last,
                detailEntry = null,
                detailPlaceholder = listMeta.detailPlaceholder,
                activeDetail = null,
                hingeBounds = hingeBounds,
            )
        }

        return null
    }

    internal data class ListPaneMetadata(
        val sceneKey: Any,
        val detailPlaceholder: (@Composable () -> Unit)? = null,
    )

    internal data class DetailPaneMetadata(val sceneKey: Any)

    internal data class TwoPaneSceneKey(val sceneKey: Any, val listContentKey: Any)

    private object ListKey : NavMetadataKey<ListPaneMetadata>

    private object DetailKey : NavMetadataKey<DetailPaneMetadata>

    companion object {
        /**
         * Marks an entry as the leading pane of [sceneKey]. When [detailPlaceholder] is null, the
         * entry fills the window alone until a matching [detailPane] is pushed above it.
         */
        fun listPane(
            sceneKey: Any,
            detailPlaceholder: (@Composable () -> Unit)? = null,
        ): Map<String, Any> = metadata {
            put(ListKey, ListPaneMetadata(sceneKey, detailPlaceholder))
        }

        /** Marks an entry as the trailing detail pane paired with a [listPane] of [sceneKey]. */
        fun detailPane(sceneKey: Any): Map<String, Any> = metadata {
            put(DetailKey, DetailPaneMetadata(sceneKey))
        }
    }
}

/**
 * Side-by-side Navigation 3 scene rendering [listEntry] beside [detailEntry] or
 * [detailPlaceholder].
 */
internal class TwoPaneDetailScene(
    override val key: Any,
    override val previousEntries: List<NavEntry<NavKey>>,
    val listEntry: NavEntry<NavKey>,
    val detailEntry: NavEntry<NavKey>?,
    val detailPlaceholder: (@Composable () -> Unit)?,
    val activeDetail: NavKey?,
    private val hingeBounds: Rect?,
) : Scene<NavKey> {

    override val entries: List<NavEntry<NavKey>> = listOfNotNull(listEntry, detailEntry)

    override val content: @Composable () -> Unit = {
        val motion = MaterialTheme.motionScheme
        val paneContext = remember(activeDetail) { PaneContext(isSolePane = false, activeDetail) }
        CompositionLocalProvider(LocalPaneContext provides paneContext) {
            BoxWithConstraints(Modifier.fillMaxSize()) {
                val density = LocalDensity.current
                val hinge = hingeBounds?.takeIf { it.width > 0f && it.left > 0f }
                val listWidth =
                    if (hinge != null) with(density) { hinge.left.toDp() }
                    else (maxWidth * LIST_PANE_FRACTION).coerceIn(MinListWidth, MaxListWidth)
                Row(Modifier.fillMaxSize()) {
                    Box(Modifier.width(listWidth).fillMaxHeight()) { listEntry.Content() }
                    if (hinge != null) {
                        Spacer(Modifier.width(with(density) { hinge.width.toDp() }))
                    } else {
                        VerticalDivider(
                            thickness = 1.dp,
                            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f),
                        )
                    }
                    Box(Modifier.weight(1f).fillMaxHeight()) {
                        AnimatedContent(
                            targetState = detailEntry,
                            contentKey = { entry -> entry?.contentKey ?: "placeholder" },
                            transitionSpec = {
                                fadeIn(motion.defaultEffectsSpec()) togetherWith
                                    fadeOut(motion.fastEffectsSpec())
                            },
                            label = "TwoPaneDetailContent",
                        ) { entry ->
                            if (entry != null) entry.Content() else detailPlaceholder?.invoke()
                        }
                    }
                }
            }
        }
    }

    override fun equals(other: Any?): Boolean =
        this === other ||
            (other is TwoPaneDetailScene &&
                key == other.key &&
                previousEntries == other.previousEntries &&
                listEntry == other.listEntry &&
                detailEntry == other.detailEntry &&
                activeDetail == other.activeDetail &&
                hingeBounds == other.hingeBounds)

    override fun hashCode(): Int {
        var result = key.hashCode()
        result = 31 * result + previousEntries.hashCode()
        result = 31 * result + listEntry.hashCode()
        result = 31 * result + (detailEntry?.hashCode() ?: 0)
        result = 31 * result + (activeDetail?.hashCode() ?: 0)
        result = 31 * result + (hingeBounds?.hashCode() ?: 0)
        return result
    }

    private companion object {
        const val LIST_PANE_FRACTION = 0.38f
        val MinListWidth = 360.dp
        val MaxListWidth = 440.dp
    }
}

@OptIn(ExperimentalMaterial3AdaptiveApi::class)
@Composable
fun rememberTwoPaneDetailSceneStrategy(activeKey: () -> NavKey?): TwoPaneDetailSceneStrategy {
    val directive = calculatePaneScaffoldDirective(currentWindowAdaptiveInfoV2())
    val canShowTwoPanes = directive.maxHorizontalPartitions > 1
    val hingeBounds = directive.excludedBounds.firstOrNull()
    return remember(canShowTwoPanes, hingeBounds, activeKey) {
        TwoPaneDetailSceneStrategy(
            canShowTwoPanes = canShowTwoPanes,
            hingeBounds = hingeBounds,
            activeKey = activeKey,
        )
    }
}
