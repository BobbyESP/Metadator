/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.feature.player

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Fullscreen
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Lyrics
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import com.bobbyesp.metadator.core.designsystem.blur.BlurSource
import com.bobbyesp.metadator.core.designsystem.blur.blurSource
import com.bobbyesp.metadator.core.designsystem.blur.dissolved
import com.bobbyesp.metadator.core.designsystem.blur.frosted
import com.bobbyesp.metadator.core.designsystem.blur.rememberBlurSource
import com.bobbyesp.metadator.core.designsystem.component.Choice
import com.bobbyesp.metadator.core.designsystem.component.ConnectedChoices
import com.bobbyesp.metadator.core.designsystem.theme.Spacing
import com.bobbyesp.metadator.core.domain.lyrics.TrackLyrics
import com.bobbyesp.metadator.core.model.Track
import com.bobbyesp.metadator.core.ui.R as CoreUiR
import com.bobbyesp.metadator.lyrics.api.SongLyrics
import com.bobbyesp.metadator.player.api.PlaybackState
import com.bobbyesp.metadator.player.api.PlayerController
import kotlin.math.roundToInt

/**
 * The player, full screen, where the window is wider than it is tall: the song on the left, and on
 * the right its lyrics or what plays next. When playing synced lyrics on the Lyrics tab, the left
 * player column, top switcher, floating bar, and system bars calmly dissolve away after inactivity
 * (or via the fullscreen toggle) so the lyrics expand into a centered cinema-style fullscreen view.
 *
 * @param compact whether the controls do not fit under the cover and float over the lyrics instead
 * @param settled whether the sheet is at rest, open. Only then are Haze effects active or immersive
 *   mode allowed: while the sheet moves its content draws in the transition overlay.
 * @param immersiveExitSignal incremented by [PlayerSheet] when Back should exit immersive mode
 * @param onImmersiveChanged reports whether immersive fullscreen is currently active
 * @param ownContentPresence how much of what only this has is there, as in [NowPlayingContent]
 */
@Composable
internal fun NowPlayingWideContent(
    track: Track,
    playback: PlaybackState,
    positionMs: () -> Long,
    player: PlayerController,
    lyrics: TrackLyrics?,
    compact: Boolean,
    settled: Boolean,
    onClose: () -> Unit,
    onEdit: (String) -> Unit,
    modifier: Modifier = Modifier,
    topBarModifier: Modifier = Modifier,
    artworkShape: Shape = MaterialTheme.shapes.extraLarge,
    artworkModifier: Modifier = Modifier,
    playButtonModifier: Modifier = Modifier,
    ownContentPresence: () -> Float = { 1f },
    immersiveExitSignal: Int = 0,
    onImmersiveChanged: (Boolean) -> Unit = {},
    initialImmersive: Boolean = false,
) {
    // What floating controls and progressive edge blur sample: the backdrop (zIndex 0) and the
    // scrollable lyrics or queue (zIndex 1). Both are recorded as siblings of every Haze consumer.
    val source = rememberBlurSource()
    var pane by rememberSaveable { mutableStateOf(SidePane.Lyrics) }
    var lyricsFollowing by remember { mutableStateOf(true) }

    val hasSyncedLyrics =
        lyrics is TrackLyrics.Available &&
            lyrics.lyrics is SongLyrics.Synced &&
            (lyrics.lyrics as SongLyrics.Synced).lines.isNotEmpty()
    val canAutoImmersive =
        settled &&
            pane == SidePane.Lyrics &&
            hasSyncedLyrics &&
            playback.isPlaying &&
            lyricsFollowing
    val canManualImmersive = settled && pane == SidePane.Lyrics && hasSyncedLyrics

    val immersive = rememberImmersiveController(eligible = canAutoImmersive)
    LaunchedEffect(initialImmersive) {
        if (initialImmersive) immersive.enter()
    }
    LaunchedEffect(immersiveExitSignal) {
        if (immersiveExitSignal > 0 && immersive.isImmersive) immersive.wake()
    }
    LaunchedEffect(settled, pane, hasSyncedLyrics) {
        if (!canManualImmersive && immersive.isImmersive) immersive.wake()
    }
    LaunchedEffect(immersive.isImmersive) { onImmersiveChanged(immersive.isImmersive) }

    ImmersiveSystemBars(immersive = immersive.isImmersive)

    val motion = MaterialTheme.motionScheme
    val immersiveProgress =
        animateFloatAsState(
            targetValue = if (immersive.isImmersive) 1f else 0f,
            animationSpec = motion.slowSpatialSpec(),
            label = "WideImmersive",
        )
    val chromePresence = remember(immersiveProgress) { { 1f - immersiveProgress.value } }

    // Keep safe-drawing padding stable while system bars hide so the lyrics column never jumps.
    val liveInsets = WindowInsets.safeDrawing.asPaddingValues()
    val direction = LocalLayoutDirection.current
    val stableInsets = remember { StablePadding() }
    if (!immersive.isImmersive) {
        stableInsets.top = liveInsets.calculateTopPadding()
        stableInsets.bottom = liveInsets.calculateBottomPadding()
        stableInsets.start = liveInsets.calculateStartPadding(direction)
        stableInsets.end = liveInsets.calculateEndPadding(direction)
    }

    val density = LocalDensity.current
    val gapPx = with(density) { Spacing.extraLarge.roundToPx() }
    val horizontalPad = Spacing.extraLarge

    Surface(modifier = modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surface) {
        Box(
            Modifier.fillMaxSize()
                .wakeOnPointerActivity(
                    controller = immersive,
                    enabled = settled,
                )
        ) {
            PlayerBackdrop(
                track = track,
                isPlaying = playback.isPlaying,
                immersive = immersive.isImmersive,
                modifier = Modifier.matchParentSize().blurSource(source, zIndex = 0f),
            )
            WideTwoPaneLayout(
                immersiveProgress = immersiveProgress,
                gapPx = gapPx,
                modifier =
                    Modifier.fillMaxSize()
                        // Over the backdrop, which is the surface and stays as it is.
                        .dissolved(ownContentPresence)
                        .padding(
                            start = stableInsets.start + horizontalPad,
                            end = stableInsets.end + horizontalPad,
                            top = stableInsets.top,
                            bottom = stableInsets.bottom,
                        ),
                songPane = {
                    SongColumn(
                        track = track,
                        playback = playback,
                        positionMs = positionMs,
                        player = player,
                        withControls = !compact,
                        settled = settled,
                        onClose = onClose,
                        onEdit = { onEdit(track.ref.uri) },
                        modifier = Modifier.fillMaxSize().dissolved(chromePresence),
                        topBarModifier = topBarModifier,
                        artworkShape = artworkShape,
                        artworkModifier = artworkModifier,
                        playButtonModifier = playButtonModifier,
                    )
                },
                sidePane = {
                    SidePanel(
                        pane = pane,
                        onPaneChange = {
                            pane = it
                            immersive.bumpActivity()
                        },
                        playback = playback,
                        positionMs = positionMs,
                        player = player,
                        lyrics = lyrics,
                        compact = compact,
                        settled = settled,
                        source = source,
                        canEnterFullscreen = canManualImmersive,
                        immersiveProgress = immersiveProgress,
                        chromePresence = chromePresence,
                        onEnterFullscreen = immersive::enter,
                        onWakeImmersive = {
                            if (immersive.isImmersive) immersive.wake()
                            else immersive.bumpActivity()
                        },
                        onFollowingChanged = { following ->
                            lyricsFollowing = following
                            if (!following && immersive.isImmersive) immersive.wake()
                        },
                        onEdit = { onEdit(track.ref.uri) },
                        topBarModifier = topBarModifier,
                        playButtonModifier = playButtonModifier,
                        modifier = Modifier.fillMaxSize(),
                    )
                },
            )
        }
    }
}

/**
 * Measures [songPane] at its fixed split width so its cover and controls never reflow while
 * dissolving out, while [sidePane] smoothly expands from its split share to the full width. Reads
 * [immersiveProgress] strictly in the Layout phase for zero-recomposition transitions.
 */
@Composable
private fun WideTwoPaneLayout(
    immersiveProgress: State<Float>,
    gapPx: Int,
    modifier: Modifier,
    songPane: @Composable () -> Unit,
    sidePane: @Composable () -> Unit,
) {
    Layout(
        content = {
            songPane()
            sidePane()
        },
        modifier = modifier,
    ) { measurables, constraints ->
        val totalWidth = constraints.maxWidth
        val totalHeight = constraints.maxHeight
        val p = immersiveProgress.value.coerceIn(0f, 1f)

        val songWidth = ((totalWidth - gapPx) * SONG_COLUMN_WEIGHT).roundToInt().coerceAtLeast(0)
        val splitSideWidth = (totalWidth - gapPx - songWidth).coerceAtLeast(0)
        val sideWidth = lerp(splitSideWidth, totalWidth, p).coerceAtLeast(0)
        val sideX = lerp(songWidth + gapPx, 0, p)

        val songPlaceable = measurables[0].measure(Constraints.fixed(songWidth, totalHeight))
        val sidePlaceable = measurables[1].measure(Constraints.fixed(sideWidth, totalHeight))

        layout(totalWidth, totalHeight) {
            // Slide gently left while dissolving; keep placed so shared-element anchors stay valid.
            val songX = (-songWidth * SONG_EXIT_SLIDE_FRACTION * p).roundToInt()
            songPlaceable.placeRelative(songX, 0)
            sidePlaceable.placeRelative(sideX, 0)
        }
    }
}

/** The song: its cover and its name, and under them its controls where they fit. */
@Composable
private fun SongColumn(
    track: Track,
    playback: PlaybackState,
    positionMs: () -> Long,
    player: PlayerController,
    withControls: Boolean,
    settled: Boolean,
    onClose: () -> Unit,
    onEdit: () -> Unit,
    modifier: Modifier,
    topBarModifier: Modifier,
    artworkShape: Shape,
    artworkModifier: Modifier,
    playButtonModifier: Modifier,
) {
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        // The whole row is the handle the sheet is dragged down by, as the app bar is when stacked.
        Row(Modifier.fillMaxWidth().then(topBarModifier).padding(vertical = Spacing.small)) {
            IconButton(onClick = onClose, shapes = IconButtonDefaults.shapes()) {
                Icon(Icons.Rounded.KeyboardArrowDown, stringResource(CoreUiR.string.close))
            }
        }
        Column(
            modifier =
                Modifier.weight(1f)
                    .widthIn(max = SongColumnMaxWidth)
                    .fillMaxWidth()
                    .padding(bottom = Spacing.extraLarge),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(Spacing.large, Alignment.CenterVertically),
        ) {
            // The cover takes what height the rest leaves, and is as wide as it is tall.
            Cover(
                track = track,
                shape = artworkShape,
                sharedModifier = artworkModifier,
                modifier = Modifier.weight(1f, fill = false).aspectRatio(1f),
            )
            TrackName(track, settled)
            if (withControls) {
                SeekBar(playback, positionMs, onSeek = player::seekTo)
                TransportControls(playback, player, playButtonModifier)
                SecondaryControls(playback, player, onEdit)
            }
        }
    }
}

private enum class SidePane {
    Lyrics,
    UpNext,
}

/**
 * The lyrics or the queue, whichever is chosen, with floating top switcher and compact bottom
 * controls that dissolve cleanly out of the way in immersive fullscreen mode.
 */
@Composable
private fun SidePanel(
    pane: SidePane,
    onPaneChange: (SidePane) -> Unit,
    playback: PlaybackState,
    positionMs: () -> Long,
    player: PlayerController,
    lyrics: TrackLyrics?,
    compact: Boolean,
    settled: Boolean,
    source: BlurSource,
    canEnterFullscreen: Boolean,
    immersiveProgress: State<Float>,
    chromePresence: () -> Float,
    onEnterFullscreen: () -> Unit,
    onWakeImmersive: () -> Unit,
    onFollowingChanged: (Boolean) -> Unit,
    onEdit: () -> Unit,
    topBarModifier: Modifier,
    playButtonModifier: Modifier,
    modifier: Modifier,
) {
    val motion = MaterialTheme.motionScheme
    val lyricsLabel = stringResource(R.string.lyrics)
    val upNextLabel = stringResource(R.string.up_next)
    val panes =
        remember(lyricsLabel, upNextLabel) {
            listOf(
                Choice(SidePane.Lyrics, lyricsLabel, Icons.Rounded.Lyrics),
                Choice(SidePane.UpNext, upNextLabel, Icons.AutoMirrored.Rounded.QueueMusic),
            )
        }
    val bottomClearance = if (compact) FloatingControlsClearance else 0.dp
    val density = LocalDensity.current
    val topBarSlidePx = with(density) { Spacing.large.toPx() }
    val bottomBarSlidePx = with(density) { Spacing.huge.toPx() }
    val readingMaxWidthPx = with(density) { ImmersiveReadingMaxWidth.roundToPx() }
    val textScale =
        remember(compact, immersiveProgress) {
            {
                val p = immersiveProgress.value.coerceIn(0f, 1f)
                if (compact) lerp(1f, COMPACT_IMMERSIVE_SCALE, p) else lerp(SPLIT_TEXT_SCALE, 1f, p)
            }
        }

    Box(modifier) {
        AnimatedContent(
            targetState = pane,
            transitionSpec = {
                fadeIn(motion.defaultEffectsSpec()) togetherWith fadeOut(motion.fastEffectsSpec())
            },
            modifier = Modifier.fillMaxSize(),
            label = "SidePane",
        ) { shown ->
            when (shown) {
                SidePane.Lyrics ->
                    Box(
                        Modifier.fillMaxSize().layout { measurable, constraints ->
                            val p = immersiveProgress.value.coerceIn(0f, 1f)
                            val colWidth =
                                if (constraints.maxWidth > readingMaxWidthPx) {
                                    lerp(constraints.maxWidth, readingMaxWidthPx, p)
                                } else {
                                    constraints.maxWidth
                                }
                            val placeable =
                                measurable.measure(
                                    constraints.copy(minWidth = colWidth, maxWidth = colWidth)
                                )
                            // Left-aligned in split view; smoothly glides to center in fullscreen.
                            val x = ((constraints.maxWidth - colWidth) * 0.5f * p).roundToInt()
                            layout(constraints.maxWidth, constraints.maxHeight) {
                                placeable.placeRelative(x, 0)
                            }
                        }
                    ) {
                        LyricsPane(
                            lyrics = lyrics,
                            playback = playback,
                            positionMs = positionMs,
                            onSeek = player::seekTo,
                            onEdit = onEdit,
                            displayMode =
                                if (compact) LyricsDisplayMode.Compact
                                else LyricsDisplayMode.Immersive,
                            bottomClearance = bottomClearance,
                            blurSource = source,
                            settled = settled,
                            textScale = textScale,
                            onFollowingChanged = onFollowingChanged,
                            onBackgroundTap = onWakeImmersive,
                            modifier = Modifier.fillMaxSize(),
                        )
                    }

                SidePane.UpNext ->
                    UpNextPane(
                        playback = playback,
                        player = player,
                        topClearance = TopBarClearance,
                        bottomClearance = bottomClearance,
                        modifier = Modifier.fillMaxSize().blurSource(source, zIndex = 1f),
                    )
            }
        }

        // Top switcher floats over the lyrics so hiding it in fullscreen never shifts lyrics;
        // spans the full panel width with topBarModifier so dragging down closes the sheet from
        // either side of the wide player.
        Row(
            modifier =
                Modifier.fillMaxWidth()
                    .align(Alignment.TopCenter)
                    .then(topBarModifier)
                    .padding(vertical = Spacing.small)
                    .dissolved(chromePresence)
                    .graphicsLayer {
                        translationY = -topBarSlidePx * immersiveProgress.value.coerceIn(0f, 1f)
                    },
            horizontalArrangement = Arrangement.spacedBy(Spacing.small, Alignment.End),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (canEnterFullscreen) {
                FilledTonalIconButton(
                    onClick = onEnterFullscreen,
                    shapes = IconButtonDefaults.shapes(),
                ) {
                    Icon(
                        Icons.Rounded.Fullscreen,
                        stringResource(R.string.enter_fullscreen),
                    )
                }
            }
            if (compact) {
                FilledTonalIconButton(onClick = onEdit, shapes = IconButtonDefaults.shapes()) {
                    Icon(Icons.Rounded.Edit, stringResource(CoreUiR.string.edit_tags))
                }
            }
            ConnectedChoices(
                choices = panes,
                selected = pane,
                onSelect = onPaneChange,
            )
        }

        if (compact) {
            val floatingVisible by
                remember(immersiveProgress) { derivedStateOf { immersiveProgress.value < 0.99f } }
            FloatingControls(
                playback = playback,
                positionMs = positionMs,
                player = player,
                source = source,
                frost = settled && floatingVisible,
                playButtonModifier = playButtonModifier,
                modifier =
                    Modifier.align(Alignment.BottomCenter)
                        .padding(bottom = Spacing.medium)
                        .dissolved(chromePresence)
                        .graphicsLayer {
                            translationY =
                                bottomBarSlidePx * immersiveProgress.value.coerceIn(0f, 1f)
                        },
            )
        }
    }
}

@Composable
private fun UpNextPane(
    playback: PlaybackState,
    player: PlayerController,
    topClearance: Dp,
    bottomClearance: Dp,
    modifier: Modifier = Modifier,
) {
    if (!playback.hasUpNext) {
        Box(
            modifier.padding(top = topClearance, bottom = bottomClearance),
            Alignment.Center,
        ) {
            Text(
                stringResource(R.string.queue_empty),
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
        }
        return
    }
    LazyColumn(
        modifier = modifier,
        contentPadding =
            PaddingValues(
                top = topClearance + Spacing.small,
                bottom = Spacing.extraLarge + bottomClearance,
            ),
        verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap),
    ) {
        upNextItems(playback, player)
    }
}

/**
 * The controls as one bar floating over the lyrics, frosted: what is beneath shows through it,
 * blurred. Shared by compact landscape and portrait lyrics mode.
 *
 * @param frost whether to frost it now; otherwise it is its container color, solid
 * @param showSecondary whether to include shuffle and repeat buttons (omitted on narrow portrait)
 */
@Composable
internal fun FloatingControls(
    playback: PlaybackState,
    positionMs: () -> Long,
    player: PlayerController,
    source: BlurSource,
    frost: Boolean,
    playButtonModifier: Modifier,
    modifier: Modifier = Modifier,
    showSecondary: Boolean = true,
) {
    val container = MaterialTheme.colorScheme.surfaceContainerHigh
    val shape = MaterialTheme.shapes.extraLarge
    Row(
        modifier =
            modifier
                .fillMaxWidth()
                .then(
                    if (frost)
                        Modifier.frosted(
                            source,
                            containerColor = container,
                            shape = shape,
                            containerOpacity = FLOATING_CONTROLS_OPACITY,
                        )
                    else Modifier.clip(shape).background(container)
                )
                .padding(horizontal = Spacing.small, vertical = Spacing.extraSmall),
        horizontalArrangement = Arrangement.spacedBy(Spacing.extraSmall),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton(onClick = player::skipToPrevious, shapes = IconButtonDefaults.shapes()) {
            Icon(Icons.Rounded.SkipPrevious, stringResource(R.string.previous))
        }
        PlayPauseButton(
            isPlaying = playback.isPlaying,
            onToggle = player::togglePlayPause,
            // The sheet's modifier first: it is what sizes the button on the way here.
            modifier = playButtonModifier.size(PlayPauseButtonDefaults.CompactSize),
        )
        IconButton(
            onClick = player::skipToNext,
            enabled = playback.hasNext,
            shapes = IconButtonDefaults.shapes(),
        ) {
            Icon(Icons.Rounded.SkipNext, stringResource(R.string.next))
        }
        SeekBar(
            playback = playback,
            positionMs = positionMs,
            onSeek = player::seekTo,
            modifier = Modifier.weight(1f).padding(horizontal = Spacing.small),
            showTimes = false,
        )
        if (showSecondary) {
            ShuffleButton(playback, player)
            RepeatButton(playback, player)
        }
    }
}

/** Plain holder caching the last safe-drawing insets before system bars hide in fullscreen. */
private class StablePadding {
    var top: Dp = 0.dp
    var bottom: Dp = 0.dp
    var start: Dp = 0.dp
    var end: Dp = 0.dp
}

private const val SONG_COLUMN_WEIGHT = 0.42f
private const val SONG_EXIT_SLIDE_FRACTION = 0.28f
private val SongColumnMaxWidth = 440.dp

/** Comfortable max reading width for centered fullscreen lyrics on tablets and desktops. */
private val ImmersiveReadingMaxWidth = 780.dp

/** Space reserved above queue items so they clear the floating top switcher bar. */
private val TopBarClearance = 56.dp

/** The room the floating controls take at the bottom of what scrolls beneath them. */
internal val FloatingControlsClearance = 80.dp

/**
 * In standard wide split mode, `headlineLargeEmphasized` (32 sp) is drawn at 0.88x (~28 sp) and
 * glides smoothly to 1.0x (32 sp) as the screen enters fullscreen without re-measuring any text.
 */
private const val SPLIT_TEXT_SCALE = 0.88f
private const val COMPACT_IMMERSIVE_SCALE = 1.06f

/**
 * How much of the controls' container covers what they float over: less than a bar's default, or
 * the frost is too faint to tell from a solid one over a backdrop this smooth.
 */
private const val FLOATING_CONTROLS_OPACITY = 0.6f
