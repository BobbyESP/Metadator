/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.feature.player

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.SharedTransitionLayout
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.rememberTransition
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.computedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.keepScreenOn
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.bobbyesp.metadator.analytics.api.LyricsLayout
import com.bobbyesp.metadator.core.designsystem.blur.BlurDefaults
import com.bobbyesp.metadator.core.designsystem.blur.BlurSource
import com.bobbyesp.metadator.core.designsystem.theme.MetadatorAccentTheme
import com.bobbyesp.metadator.core.domain.lyrics.TrackLyrics
import com.bobbyesp.metadator.core.model.ImmersiveLyricsInfo
import com.bobbyesp.metadator.feature.player.bar.MiniPlayerBar
import com.bobbyesp.metadator.feature.player.bar.RequestNotificationsOnFirstPlay
import com.bobbyesp.metadator.feature.player.components.LocalCoverGlow
import com.bobbyesp.metadator.feature.player.sheet.BAR_GONE_BY
import com.bobbyesp.metadator.feature.player.sheet.BarHalo
import com.bobbyesp.metadator.feature.player.sheet.BarShadow
import com.bobbyesp.metadator.feature.player.sheet.PAUSED_COVER_SCALE
import com.bobbyesp.metadator.feature.player.sheet.PlayerPlayback
import com.bobbyesp.metadator.feature.player.sheet.PlayerSheetState
import com.bobbyesp.metadator.feature.player.sheet.PlayerSheetValue
import com.bobbyesp.metadator.feature.player.sheet.SCREEN_BY
import com.bobbyesp.metadator.feature.player.sheet.SCREEN_FROM
import com.bobbyesp.metadator.feature.player.sheet.SheetEffects
import com.bobbyesp.metadator.feature.player.sheet.barPlace
import com.bobbyesp.metadator.feature.player.sheet.bounce
import com.bobbyesp.metadator.feature.player.sheet.rememberCoverGlow
import com.bobbyesp.metadator.feature.player.sheet.rememberPlayerPlayback
import com.bobbyesp.metadator.feature.player.sheet.rememberPlayerSheetState
import com.bobbyesp.metadator.feature.player.sheet.rememberSheetPieces
import com.bobbyesp.metadator.feature.player.stacked.NowPlayingContent
import com.bobbyesp.metadator.feature.player.wide.NowPlayingWideContent
import com.bobbyesp.metadator.player.api.PlayerController
import org.koin.androidx.compose.koinViewModel
import org.koin.compose.koinInject

/** The room the collapsed player takes at the bottom, for whatever must stay clear of it. */
object PlayerSheetDefaults {
    val CollapsedClearance: Dp = 112.dp
}

/**
 * The player, over everything else: a bar while browsing, the whole screen when opened. Both are
 * one surface. Tapping the bar opens it; so does dragging it up, and then the bar's edges follow
 * the finger out to the edges of the screen, its corners straightening on the way.
 *
 * It is a shared element transition between the two contents of an `AnimatedContent`:
 * - The bar's surface and the screen's are one `sharedBounds`: the container. Its bounds are what
 *   animates, and what is inside either is laid out once, as it will be at rest, and clipped by it.
 * - The cover is a `sharedElement`: the same picture in both, so only one of them is drawn.
 * - The play button is tied too, and of the two only the one the sheet is going to is ever drawn,
 *   from the first frame. They are the same button laid out again in the same bounds, so that swap
 *   does not show: it reads as one button that moves and grows. Never both at once, one fading into
 *   the other: each has a bounds animation of its own, and seeked as this transition is they are
 *   not in step, so the two show apart, as a double image.
 * - Both move at the container's pace: each stays where it is in the surface, in proportion, so
 *   neither gets ahead of an edge and is cut by it.
 * - Nothing else is tied. The song's name in particular is beside the cover in the bar and under it
 *   on the screen, and the growing cover would pass over it on the way.
 * - What only one of the two has goes through focus instead
 *   ([com.bobbyesp.metadator.core.designsystem.blur.dissolved]): the bar's is gone early on the way
 *   up, the screen's comes in once the surface covers most of the window.
 *
 * All of it is a function of how far open the sheet is, the same going up as coming down, since a
 * finger can stop it anywhere and turn back. The transition is seekable, which is what lets a drag
 * hold it halfway; [PlayerSheetState] is what moves it, and
 * [com.bobbyesp.metadator.feature.player.sheet.SheetPieces] what it ties.
 *
 * The whole sheet, bar included, takes its colors from the cover of the song: it is one surface,
 * and a color that differed between its two sizes would change halfway through the transition.
 *
 * @param visible whether the player belongs on the screen under it; the bar hides where it doesn't
 * @param onEdit asked to open the editor for the playing song, by its URI
 * @param layout how the full player is laid out, which the shell decides from the window
 * @param expansion told how far open the sheet is, for the shell to step back what is behind it
 * @param backdrop what is recorded of the screens under the player, which the bar is lifted off
 *   with a blur halo; without it, or where the device cannot draw one, with a shadow
 */
@Composable
fun PlayerSheet(
    visible: Boolean,
    onEdit: (String) -> Unit,
    modifier: Modifier = Modifier,
    layout: PlayerLayout = PlayerLayout.Stacked,
    expansion: PlayerSheetExpansion? = null,
    backdrop: BlurSource? = null,
) {
    val player: PlayerController = koinInject()
    val playback = rememberPlayerPlayback(player)
    val track = playback.current
    RequestNotificationsOnFirstPlay(active = playback.isActive)

    val sheet = rememberPlayerSheetState()
    val available = visible && track != null
    var wideImmersive by remember { mutableStateOf(false) }
    var immersiveExitSignal by remember { mutableIntStateOf(0) }
    var showPortraitLyrics by rememberSaveable { mutableStateOf(false) }

    val expanded by remember(sheet) { computedStateOf { sheet.isExpanded } }
    LaunchedEffect(expanded) {
        if (!expanded) {
            wideImmersive = false
            showPortraitLyrics = false
        }
    }
    LaunchedEffect(layout) {
        if (layout == PlayerLayout.Stacked) wideImmersive = false
    }

    val interceptBack =
        expanded && (wideImmersive || (layout == PlayerLayout.Stacked && showPortraitLyrics))
    SheetEffects(
        sheet = sheet,
        available = available,
        expansion = expansion,
        interceptBack = interceptBack,
        onInterceptBack = {
            if (wideImmersive) immersiveExitSignal++
            else if (showPortraitLyrics) showPortraitLyrics = false
        },
    )

    val viewModel: NowPlayingViewModel = koinViewModel()
    val nowPlaying by viewModel.state.collectAsStateWithLifecycle()
    // Read on every new song and each time the player opens, since the song's tags may have been
    // edited from the editor one tap away.
    LaunchedEffect(track?.ref, expanded) {
        if (track != null && (expanded || nowPlaying.ref != track.ref)) {
            viewModel.onIntent(NowPlayingIntent.Show(track))
        }
    }

    val lyricsLayout =
        when {
            !expanded || track == null -> null
            layout != PlayerLayout.Stacked -> LyricsLayout.SideBySide
            showPortraitLyrics -> LyricsLayout.Stacked
            else -> null
        }
    LaunchedEffect(lyricsLayout) {
        viewModel.onIntent(NowPlayingIntent.LyricsShown(lyricsLayout))
    }

    val barHeight = remember { mutableIntStateOf(0) }

    Box(
        modifier
            .fillMaxSize()
            .then(if (playback.isPlaying) Modifier.keepScreenOn() else Modifier)
            .onSizeChanged { sheet.travel = it.height.toFloat() }
            .bounce(sheet)
    ) {
        BarHalo(
            sheet = sheet,
            available = available,
            backdrop = backdrop,
            barHeight = barHeight.intValue,
            modifier = Modifier.align(Alignment.BottomCenter),
        )
        MetadatorAccentTheme(accent = nowPlaying.accent?.let(::Color)) {
            SharedTransitionLayout(Modifier.fillMaxSize()) {
                CompositionLocalProvider(
                    LocalCoverGlow provides rememberCoverGlow(sheet, playback.isPlaying)
                ) {
                    SheetContent(
                        sheet = sheet,
                        playback = playback,
                        player = player,
                        available = available,
                        haloed = backdrop != null && BlurDefaults.isHaloAvailable,
                        lyrics = nowPlaying.lyrics.takeIf { nowPlaying.ref == track?.ref },
                        layout = layout,
                        showPortraitLyrics = showPortraitLyrics,
                        onShowPortraitLyricsChange = { showPortraitLyrics = it },
                        immersiveExitSignal = immersiveExitSignal,
                        onWideImmersiveChanged = { wideImmersive = it },
                        immersiveLyricsInfo = nowPlaying.immersiveLyricsInfo,
                        onImmersiveLyricsInfoChange = {
                            viewModel.onIntent(NowPlayingIntent.SetImmersiveLyricsInfo(it))
                        },
                        onEdit = onEdit,
                        onBarHeight = { barHeight.intValue = it },
                    )
                }
            }
        }
    }
}

/** The two contents of the sheet, one over the other while the transition runs. */
@Composable
private fun SharedTransitionScope.SheetContent(
    sheet: PlayerSheetState,
    playback: PlayerPlayback,
    player: PlayerController,
    available: Boolean,
    haloed: Boolean,
    lyrics: TrackLyrics?,
    layout: PlayerLayout,
    showPortraitLyrics: Boolean,
    onShowPortraitLyricsChange: (Boolean) -> Unit,
    immersiveExitSignal: Int,
    onWideImmersiveChanged: (Boolean) -> Unit,
    immersiveLyricsInfo: ImmersiveLyricsInfo,
    onImmersiveLyricsInfoChange: (ImmersiveLyricsInfo) -> Unit,
    onEdit: (String) -> Unit,
    onBarHeight: (Int) -> Unit,
) {
    val motion = MaterialTheme.motionScheme
    val track = playback.current

    val pausedCoverScale =
        animateFloatAsState(
            targetValue = if (playback.isPlaying) 1f else PAUSED_COVER_SCALE,
            animationSpec = motion.slowSpatialSpec(),
            label = "CoverScale",
        )
    val barPresence = remember(sheet) { { 1f - sheet.fraction / BAR_GONE_BY } }
    val screenPresence =
        remember(sheet) { { (sheet.fraction - SCREEN_FROM) / (SCREEN_BY - SCREEN_FROM) } }
    val dragState = rememberDraggableState { delta -> sheet.dragBy(delta) }
    val dragToMove =
        Modifier.draggable(
            state = dragState,
            orientation = Orientation.Vertical,
            onDragStopped = { velocity -> sheet.settle(velocity) },
        )

    val transition = rememberTransition(sheet.transition, label = "PlayerSheet")
    transition.AnimatedContent(
        modifier = Modifier.fillMaxSize(),
        transitionSpec = {
            EnterTransition.None togetherWith ExitTransition.KeepUntilTransitionsFinished
        },
        contentAlignment = Alignment.BottomCenter,
    ) { value ->
        val pieces =
            rememberSheetPieces(this, value == PlayerSheetValue.Collapsed, sheet, pausedCoverScale)
        when (value) {
            PlayerSheetValue.Collapsed ->
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.BottomCenter) {
                    AnimatedVisibility(
                        visible = available,
                        modifier = Modifier.barPlace(),
                        enter =
                            slideInVertically(motion.defaultSpatialSpec()) { it * 2 } +
                                fadeIn(motion.defaultEffectsSpec()),
                        exit =
                            slideOutVertically(motion.fastSpatialSpec()) { it * 2 } +
                                fadeOut(motion.fastEffectsSpec()),
                    ) {
                        if (track != null) {
                            MiniPlayerBar(
                                track = track,
                                playback = playback.state.value,
                                progress = playback.progress,
                                player = player,
                                onOpen = sheet::open,
                                shape = pieces.shape,
                                artworkShape = pieces.artworkShape,
                                shadowElevation = if (haloed) 0.dp else BarShadow,
                                modifier = pieces.container.then(dragToMove),
                                contentModifier =
                                    pieces.barContent.onSizeChanged { onBarHeight(it.height) },
                                artworkModifier = pieces.artwork,
                                playButtonModifier = pieces.playButton,
                                ownContentPresence = barPresence,
                            )
                        }
                    }
                }

            PlayerSheetValue.Expanded -> {
                val edit = { uri: String ->
                    sheet.collapse()
                    onEdit(uri)
                }
                val content = pieces.container.then(pieces.screenContent)
                if (track == null || layout == PlayerLayout.Stacked) {
                    NowPlayingContent(
                        sharedScope = this@SheetContent,
                        playback = playback.state.value,
                        positionMs = playback.positionMs,
                        player = player,
                        settled = sheet.isSettledExpanded,
                        onClose = sheet::collapse,
                        onEdit = edit,
                        modifier = content,
                        lyrics = lyrics,
                        showLyrics = showPortraitLyrics,
                        onShowLyricsChange = onShowPortraitLyricsChange,
                        topBarModifier = dragToMove,
                        artworkShape = pieces.artworkShape,
                        artworkModifier = pieces.artwork,
                        artworkStepBack = pieces.artworkStepBack,
                        playButtonModifier = pieces.playButton,
                        ownContentPresence = screenPresence,
                    )
                } else {
                    NowPlayingWideContent(
                        track = track,
                        playback = playback.state.value,
                        positionMs = playback.positionMs,
                        player = player,
                        lyrics = lyrics,
                        compact = layout == PlayerLayout.SideBySideCompact,
                        settled = sheet.isSettledExpanded,
                        onClose = sheet::collapse,
                        onEdit = edit,
                        modifier = content,
                        topBarModifier = dragToMove,
                        artworkShape = pieces.artworkShape,
                        artworkModifier = pieces.artwork,
                        playButtonModifier = pieces.playButton,
                        ownContentPresence = screenPresence,
                        immersiveExitSignal = immersiveExitSignal,
                        onImmersiveChanged = onWideImmersiveChanged,
                        immersiveLyricsInfo = immersiveLyricsInfo,
                        onImmersiveLyricsInfoChange = onImmersiveLyricsInfoChange,
                    )
                }
            }
        }
    }
}
