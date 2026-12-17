/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.feature.library

import androidx.compose.animation.core.Animatable
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import com.bobbyesp.metadator.core.model.CollectionType
import com.bobbyesp.metadator.core.model.TrackCollection
import com.bobbyesp.metadator.core.navigation.motion.isDestinationLeaving
import com.bobbyesp.metadator.core.navigation.motion.sharedElementAcrossDestinations
import com.bobbyesp.metadator.core.navigation.pane.LocalPaneContext
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Names a collection's cover on the library and on its own page, for sharing it between both. */
internal fun coverKey(type: CollectionType, key: String): String = "collection-cover:$type:$key"

internal fun TrackCollection.coverKey(): String = coverKey(type, key)

/**
 * Ties a cover to the same cover on the other screen under [coverKey]. Beside another pane both
 * covers can be on screen at once, so it only shares when this destination has the window to
 * itself.
 */
@Composable
internal fun Modifier.sharedCover(coverKey: String): Modifier =
    if (LocalPaneContext.current.isSolePane) {
        sharedElementAcrossDestinations(coverKey)
    } else {
        this
    }

/**
 * The header end of [sharedCover]. Once the page starts leaving, the cover stays with the page so a
 * back gesture moves it as one piece instead of detaching the cover and flying it alone.
 */
@Composable
internal fun Modifier.sharedCoverUnlessLeaving(coverKey: String): Modifier =
    if (isDestinationLeaving()) this else sharedCover(coverKey)

/**
 * Moves a header image down at part of the list's speed so it trails the content as it scrolls
 * away. [offset] is read in the layer so scrolling does not recompose anything.
 */
internal fun Modifier.heroParallax(offset: () -> Float): Modifier = graphicsLayer {
    translationY = offset() * HeroParallax
}

private const val HeroParallax = 0.5f

/**
 * Whether the first rows of a page still play their entrance. Plain flag rather than Compose state
 * because rows only read it when they enter composition.
 */
internal class RowEntrance {
    var open = true
}

/** Lifts the first few rows into place one after another, once, as the page appears. */
@Composable
internal fun Modifier.rowEntrance(index: Int, entrance: RowEntrance): Modifier {
    if (!entrance.open || index >= EntranceRows) return this
    val motion = MaterialTheme.motionScheme
    val rise = remember { Animatable(0f) }
    val fade = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        delay(EntranceStep * index)
        launch { fade.animateTo(1f, motion.defaultEffectsSpec()) }
        rise.animateTo(1f, motion.defaultSpatialSpec())
    }
    return graphicsLayer {
        alpha = fade.value
        translationY = (1f - rise.value) * EntranceRise.toPx()
    }
}

internal val EntranceWindow = 1200.milliseconds
private val EntranceStep = 40.milliseconds
private val EntranceRise = 28.dp
private const val EntranceRows = 8
