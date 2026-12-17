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
import com.bobbyesp.metadator.core.model.TrackCollection
import com.bobbyesp.metadator.core.navigation.motion.sharedElementAcrossDestinations
import com.bobbyesp.metadator.core.navigation.pane.LocalPaneContext
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Names a collection's cover on the library and on its own page, for sharing it between both. */
internal fun TrackCollection.coverKey(): String = "collection-cover:$type:$key"

/**
 * Ties a collection's cover to the same cover on the other screen. Beside another pane both covers
 * can be on screen at once, so it only shares when this destination has the window to itself.
 */
@Composable
internal fun Modifier.sharedCover(collection: TrackCollection): Modifier =
    if (LocalPaneContext.current.isSolePane) {
        sharedElementAcrossDestinations(collection.coverKey())
    } else {
        this
    }

/**
 * Fades and shrinks a header cover as the list scrolls it away, reading [scrolled] (0 at rest, 1
 * once it is gone) in the layer so scrolling does not recompose anything.
 */
internal fun Modifier.coverScroll(scrolled: () -> Float): Modifier = graphicsLayer {
    val amount = scrolled()
    val scale = 1f - CoverShrink * amount
    scaleX = scale
    scaleY = scale
    alpha = 1f - CoverFade * amount
    translationY = size.height * CoverParallax * amount
}

private const val CoverShrink = 0.12f
private const val CoverFade = 0.6f
private const val CoverParallax = 0.25f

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
