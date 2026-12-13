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

/** Bottom clearance reserved for the collapsed mini player bar. */
object PlayerSheetDefaults {
    val CollapsedClearance: Dp = 112.dp
}

/**
 * The player overlay, rendered as a mini bar while browsing and expanding to full screen when
 * tapped or dragged up. Both states share a single surface whose edges and corners track the user's
 * drag.
 *
 * The transition runs as a seekable shared-element transition inside an `AnimatedContent` driven by
 * [PlayerSheetState] and wired through [com.bobbyesp.metadator.feature.player.sheet.SheetPieces]:
 * - The bar and full-screen surfaces share one `sharedBounds` container so inner content lays out
 *   once at its resting size and clips smoothly to the animating bounds.
 * - The cover uses `sharedElement` so only one image is drawn.
 * - The play button is also shared, drawing only the target state's button from the first frame.
 *   Both states render the same button inside the same bounds so the swap looks seamless; drawing
 *   both simultaneously while cross-fading would show a double image because their seeked bounds
 *   animations would drift out of sync.
 * - Both shared elements move at the container's pace so neither outruns and clips against the
 *   surface edge.
 * - Other elements are not shared because their positions rearrange relative to the cover (for
 *   example, the track name moves from beside the cover to beneath it). Instead, they transition
 *   through focus with [com.bobbyesp.metadator.core.designsystem.blur.dissolved], fading bar-only
 *   content out early and bringing screen-only content in once the surface fills most of the
 *   window.
 *
 * Everything is computed purely from the sheet's expansion fraction so a drag can stop or reverse
 * at any point. The entire sheet—including the bar—takes its accent color from the track's cover so
 * the surface color stays continuous across the transition.
 *
 * @param visible whether the player belongs on the underlying screen; hides the bar when false
 * @param onEdit opens the tag editor for the playing track URI
 * @param layout full-player layout chosen by the shell for the current window size
 * @param expansion reports the sheet's expansion fraction so the shell can step back background
 *   content
 * @param backdrop background blur source used to lift the bar with a blur halo, falling back to a
 *   shadow when absent or unsupported
 */
@Composable
fun PlayerSheet(
    visible: Boolean,
    onEdit: (String) -> Unit,
    onEditLyrics: (String) -> Unit = onEdit,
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
    // Reload whenever the track changes or the player expands, since its tags may have been edited
    // while the player was collapsed.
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
                        onEditLyrics = onEditLyrics,
                        onBarHeight = { barHeight.intValue = it },
                    )
                }
            }
        }
    }
}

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
    onEditLyrics: (String) -> Unit,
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
                val editLyrics = { uri: String ->
                    sheet.collapse()
                    onEditLyrics(uri)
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
                        onEditLyrics = editLyrics,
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
                        onEditLyrics = editLyrics,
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
