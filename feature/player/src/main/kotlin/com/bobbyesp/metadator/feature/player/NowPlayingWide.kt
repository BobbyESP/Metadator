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
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Fullscreen
import androidx.compose.material.icons.rounded.FullscreenExit
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Lyrics
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material.icons.rounded.ViewAgenda
import androidx.compose.material.icons.rounded.ViewColumn
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuDefaults
import androidx.compose.material3.SelectableDropdownMenuItem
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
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
import com.bobbyesp.metadator.core.designsystem.component.PopupMenu
import com.bobbyesp.metadator.core.designsystem.component.PopupMenuGroup
import com.bobbyesp.metadator.core.designsystem.theme.Spacing
import com.bobbyesp.metadator.core.domain.lyrics.TrackLyrics
import com.bobbyesp.metadator.core.model.ImmersiveLyricsInfo
import com.bobbyesp.metadator.core.model.Track
import com.bobbyesp.metadator.core.ui.R as CoreUiR
import com.bobbyesp.metadator.lyrics.api.SongLyrics
import com.bobbyesp.metadator.player.api.PlaybackState
import com.bobbyesp.metadator.player.api.PlayerController
import kotlin.math.roundToInt

/**
 * The player, full screen, where the window is wider than it is tall: the song on the left, and on
 * the right its lyrics or what plays next. When playing synced lyrics on the Lyrics tab, player
 * chrome and system bars calmly dissolve away after inactivity (or via the fullscreen toggle).
 * Depending on [immersiveLyricsInfo], the cover, title and artist stay vertically centered beside
 * the lyrics ([ImmersiveLyricsInfo.Side]), appear as a subtle header above centered lyrics
 * ([ImmersiveLyricsInfo.Top]), or hide completely ([ImmersiveLyricsInfo.Hidden]).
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
    immersiveLyricsInfo: ImmersiveLyricsInfo = ImmersiveLyricsInfo.Side,
    onImmersiveLyricsInfoChange: (ImmersiveLyricsInfo) -> Unit = {},
    initialImmersive: Boolean = false,
) {
    // What floating controls and progressive edge blur sample: the backdrop (zIndex 0) and the
    // scrollable lyrics or queue (zIndex 1). Both are recorded as siblings of every Haze consumer.
    val source = rememberBlurSource()
    var pane by rememberSaveable { mutableStateOf(SidePane.Lyrics) }
    var lyricsFollowing by remember { mutableStateOf(true) }
    var layoutMenuOpen by remember { mutableStateOf(false) }

    val hasSyncedLyrics =
        lyrics is TrackLyrics.Available &&
            lyrics.lyrics is SongLyrics.Synced &&
            (lyrics.lyrics as SongLyrics.Synced).lines.isNotEmpty()
    val canAutoImmersive =
        settled &&
            pane == SidePane.Lyrics &&
            hasSyncedLyrics &&
            playback.isPlaying &&
            lyricsFollowing &&
            !layoutMenuOpen
    val canManualImmersive = settled && pane == SidePane.Lyrics && hasSyncedLyrics

    val immersive =
        rememberImmersiveController(
            eligible = canAutoImmersive,
            initialImmersive = initialImmersive,
        )
    LaunchedEffect(immersiveExitSignal) {
        if (immersiveExitSignal > 0 && immersive.isImmersive) immersive.wake()
    }
    LaunchedEffect(settled, pane, hasSyncedLyrics) {
        if (!canManualImmersive && immersive.isImmersive) immersive.wake()
    }
    LaunchedEffect(immersive.isImmersive) {
        if (immersive.isImmersive) layoutMenuOpen = false
        onImmersiveChanged(immersive.isImmersive)
    }

    ImmersiveSystemBars(immersive = immersive.isImmersive)

    val motion = MaterialTheme.motionScheme
    val immersiveProgress =
        animateFloatAsState(
            targetValue = if (immersive.isImmersive) 1f else 0f,
            animationSpec = motion.slowSpatialSpec(),
            label = "WideImmersive",
        )
    val chromePresence = remember(immersiveProgress) { { 1f - immersiveProgress.value } }
    val immersivePresence = remember(immersiveProgress) { { immersiveProgress.value } }
    val keepSongColumn = immersiveLyricsInfo == ImmersiveLyricsInfo.Side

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
                .wakeOnPointerActivity(controller = immersive, enabled = settled)
                .wakeOnTapWhenImmersive(controller = immersive, enabled = settled)
        ) {
            PlayerBackdrop(
                track = track,
                isPlaying = playback.isPlaying,
                immersive = immersive.isImmersive,
                modifier = Modifier.matchParentSize().blurSource(source, zIndex = 0f),
            )
            WideTwoPaneLayout(
                immersiveProgress = immersiveProgress,
                keepSongColumn = keepSongColumn,
                compact = compact,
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
                        immersiveProgress = immersiveProgress,
                        chromePresence = chromePresence,
                        keepInfoVisible = keepSongColumn,
                        interactive = !immersive.isImmersive,
                        onClose = onClose,
                        onEdit = { onEdit(track.ref.uri) },
                        modifier =
                            Modifier.fillMaxSize()
                                .then(
                                    if (keepSongColumn) Modifier
                                    else Modifier.dissolved(chromePresence)
                                ),
                        topBarModifier = topBarModifier,
                        artworkShape = artworkShape,
                        artworkModifier = artworkModifier,
                        playButtonModifier = playButtonModifier,
                    )
                },
                sidePane = {
                    SidePanel(
                        track = track,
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
                        isImmersive = immersive.isImmersive,
                        immersiveProgress = immersiveProgress,
                        chromePresence = chromePresence,
                        immersivePresence = immersivePresence,
                        immersiveLyricsInfo = immersiveLyricsInfo,
                        onImmersiveLyricsInfoChange = { info ->
                            onImmersiveLyricsInfoChange(info)
                            immersive.bumpActivity()
                        },
                        layoutMenuOpen = layoutMenuOpen,
                        onLayoutMenuOpenChange = { open ->
                            layoutMenuOpen = open
                            immersive.bumpActivity()
                        },
                        onEnterFullscreen = immersive::enter,
                        onExitFullscreen = immersive::wake,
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
 * Measures [songPane] and [sidePane] across split and immersive fullscreen modes. When
 * [keepSongColumn] is false, [songPane] keeps its split width while sliding and dissolving away and
 * [sidePane] expands to full width. When [keepSongColumn] is true, [songPane] smoothly narrows
 * slightly to give lyrics extra room while keeping artwork, title and artist beside them. Reads
 * [immersiveProgress] strictly in the Layout phase for zero-recomposition transitions.
 */
@Composable
private fun WideTwoPaneLayout(
    immersiveProgress: State<Float>,
    keepSongColumn: Boolean,
    compact: Boolean,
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

        val splitSongWidth =
            ((totalWidth - gapPx) * SONG_COLUMN_WEIGHT).roundToInt().coerceAtLeast(0)
        val splitSideWidth = (totalWidth - gapPx - splitSongWidth).coerceAtLeast(0)

        val songWidth: Int
        val sideWidth: Int
        val songX: Int
        val sideX: Int
        if (keepSongColumn) {
            val targetWeight =
                if (compact) COMPACT_SIDE_IMMERSIVE_SONG_WEIGHT else SIDE_IMMERSIVE_SONG_WEIGHT
            val targetSongWidth =
                ((totalWidth - gapPx) * targetWeight).roundToInt().coerceAtLeast(0)
            songWidth = lerp(splitSongWidth, targetSongWidth, p).coerceAtLeast(0)
            sideWidth = (totalWidth - gapPx - songWidth).coerceAtLeast(0)
            songX = 0
            sideX = songWidth + gapPx
        } else {
            songWidth = splitSongWidth
            sideWidth = lerp(splitSideWidth, totalWidth, p).coerceAtLeast(0)
            // Slide gently left while dissolving; keep placed so shared-element anchors stay valid.
            songX = (-splitSongWidth * SONG_EXIT_SLIDE_FRACTION * p).roundToInt()
            sideX = lerp(splitSongWidth + gapPx, 0, p)
        }

        val songPlaceable = measurables[0].measure(Constraints.fixed(songWidth, totalHeight))
        val sidePlaceable = measurables[1].measure(Constraints.fixed(sideWidth, totalHeight))

        layout(totalWidth, totalHeight) {
            songPlaceable.placeRelative(songX, 0)
            sidePlaceable.placeRelative(sideX, 0)
        }
    }
}

/**
 * The song: its cover and its name, and under them its controls where they fit. When
 * [keepInfoVisible] is true, chrome (close button, album chip, playback controls) dissolves away in
 * immersive mode while cover, title and artist glide into vertical center beside the lyrics.
 */
@Composable
private fun SongColumn(
    track: Track,
    playback: PlaybackState,
    positionMs: () -> Long,
    player: PlayerController,
    withControls: Boolean,
    settled: Boolean,
    immersiveProgress: State<Float>,
    chromePresence: () -> Float,
    keepInfoVisible: Boolean,
    interactive: Boolean,
    onClose: () -> Unit,
    onEdit: () -> Unit,
    modifier: Modifier,
    topBarModifier: Modifier,
    artworkShape: Shape,
    artworkModifier: Modifier,
    playButtonModifier: Modifier,
) {
    val density = LocalDensity.current
    val gapPx = with(density) { Spacing.large.roundToPx() }
    val bottomPadPx = with(density) { Spacing.extraLarge.roundToPx() }
    val verticalBreathPx = with(density) { Spacing.extraLarge.roundToPx() }
    val maxWidthPx = with(density) { SongColumnMaxWidth.roundToPx() }
    val sideImmersiveMaxWidthPx = with(density) { SideImmersiveColumnMaxWidth.roundToPx() }
    val albumReservedPx = with(density) { (Spacing.small + AssistChipDefaults.Height).roundToPx() }
    val topBarSlidePx = with(density) { Spacing.large.toPx() }
    val controlsSlidePx = with(density) { Spacing.huge.toPx() }
    val hasAlbum = track.album != null

    Layout(
        modifier = modifier,
        content = {
            // 0: Close bar — the drag handle for collapsing the sheet in split mode.
            Row(
                Modifier.fillMaxWidth()
                    .then(topBarModifier)
                    .padding(vertical = Spacing.small)
                    .then(if (keepInfoVisible) Modifier.dissolved(chromePresence) else Modifier)
            ) {
                IconButton(
                    onClick = { if (interactive) onClose() },
                    shapes = IconButtonDefaults.shapes(),
                ) {
                    Icon(Icons.Rounded.KeyboardArrowDown, stringResource(CoreUiR.string.close))
                }
            }
            // 1: Cover — carries the sheet's shared-element modifier.
            Cover(
                track = track,
                shape = artworkShape,
                sharedModifier = artworkModifier,
                modifier = Modifier.fillMaxSize(),
            )
            // 2: Title, artist, and album chip (album dissolves out in side immersive mode).
            TrackName(
                track = track,
                settled = settled,
                albumPresence = if (keepInfoVisible) chromePresence else FullPresence,
            )
            // 3: Playback controls when height allows.
            if (withControls) {
                Column(
                    modifier =
                        if (keepInfoVisible) Modifier.dissolved(chromePresence) else Modifier,
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(Spacing.large),
                ) {
                    SeekBar(
                        playback = playback,
                        positionMs = positionMs,
                        onSeek = player::seekTo,
                        interactive = interactive,
                    )
                    TransportControls(playback, player, playButtonModifier)
                    SecondaryControls(playback, player, onEdit)
                }
            }
        },
    ) { measurables, constraints ->
        val totalWidth = constraints.maxWidth
        val totalHeight = constraints.maxHeight
        val p = immersiveProgress.value.coerceIn(0f, 1f)

        val loose = Constraints(maxWidth = totalWidth, maxHeight = totalHeight)
        val topPlaceable = measurables[0].measure(loose)

        val normalInnerWidth = minOf(totalWidth, maxWidthPx)
        val immersiveInnerWidth = minOf(totalWidth, sideImmersiveMaxWidthPx)
        val innerWidth =
            if (keepInfoVisible) lerp(normalInnerWidth, immersiveInnerWidth, p)
            else normalInnerWidth
        val innerConstraints = Constraints(maxWidth = innerWidth, maxHeight = totalHeight)

        val textPlaceable = measurables[2].measure(innerConstraints)
        val ctrlPlaceable = measurables.getOrNull(3)?.measure(innerConstraints)

        val normalAvailHeight = (totalHeight - topPlaceable.height - bottomPadPx).coerceAtLeast(0)
        val ctrlBlockHeight = if (ctrlPlaceable != null) ctrlPlaceable.height + gapPx else 0
        val maxCoverNormal =
            (normalAvailHeight - textPlaceable.height - gapPx - ctrlBlockHeight).coerceAtLeast(0)
        val coverNormalSide = minOf(normalInnerWidth, maxCoverNormal)

        val albumSpacePx = if (hasAlbum) albumReservedPx else 0
        val coreTextHeight = (textPlaceable.height - albumSpacePx).coerceAtLeast(0)
        val maxCoverImmersive =
            (totalHeight - verticalBreathPx * 2 - coreTextHeight - gapPx).coerceAtLeast(0)
        val coverImmersiveSide = minOf(immersiveInnerWidth, maxCoverImmersive)

        val coverSide =
            if (keepInfoVisible) lerp(coverNormalSide, coverImmersiveSide, p).coerceAtLeast(0)
            else coverNormalSide
        val coverPlaceable = measurables[1].measure(Constraints.fixed(coverSide, coverSide))

        val normalGroupHeight = coverNormalSide + gapPx + textPlaceable.height + ctrlBlockHeight
        val normalCoverY =
            topPlaceable.height + ((normalAvailHeight - normalGroupHeight) / 2).coerceAtLeast(0)
        val immersiveCoreHeight = coverImmersiveSide + gapPx + coreTextHeight
        val immersiveCoverY =
            ((totalHeight - immersiveCoreHeight) / 2).coerceAtLeast(verticalBreathPx)

        val coverY = if (keepInfoVisible) lerp(normalCoverY, immersiveCoverY, p) else normalCoverY
        val textY = coverY + coverSide + gapPx
        val topBarY = if (keepInfoVisible) (-topBarSlidePx * p).roundToInt() else 0
        val controlsY =
            textY +
                textPlaceable.height +
                gapPx +
                if (keepInfoVisible) (controlsSlidePx * p).roundToInt() else 0

        val coverX = (totalWidth - coverSide) / 2
        val textX = (totalWidth - textPlaceable.width) / 2

        layout(totalWidth, totalHeight) {
            topPlaceable.placeRelative(0, topBarY)
            coverPlaceable.placeRelative(coverX, coverY)
            textPlaceable.placeRelative(textX, textY)
            ctrlPlaceable?.placeRelative(
                (totalWidth - ctrlPlaceable.width) / 2,
                controlsY,
            )
        }
    }
}

private enum class SidePane {
    Lyrics,
    UpNext,
}

/**
 * The lyrics or the queue, whichever is chosen, with floating top switcher, immersive layout
 * header/exit affordance, and compact bottom controls.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun SidePanel(
    track: Track,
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
    isImmersive: Boolean,
    immersiveProgress: State<Float>,
    chromePresence: () -> Float,
    immersivePresence: () -> Float,
    immersiveLyricsInfo: ImmersiveLyricsInfo,
    onImmersiveLyricsInfoChange: (ImmersiveLyricsInfo) -> Unit,
    layoutMenuOpen: Boolean,
    onLayoutMenuOpenChange: (Boolean) -> Unit,
    onEnterFullscreen: () -> Unit,
    onExitFullscreen: () -> Unit,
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
    val topHeaderClearancePx = with(density) { TopHeaderClearance.roundToPx() }
    val keepSongColumn = immersiveLyricsInfo == ImmersiveLyricsInfo.Side
    val hasTopHeader = immersiveLyricsInfo == ImmersiveLyricsInfo.Top
    val chromeVisible by
        remember(immersiveProgress) { derivedStateOf { immersiveProgress.value < 0.99f } }
    val immersiveVisible by
        remember(immersiveProgress) { derivedStateOf { immersiveProgress.value > 0.01f } }
    val textScale =
        remember(compact, keepSongColumn, immersiveProgress) {
            {
                val p = immersiveProgress.value.coerceIn(0f, 1f)
                when {
                    compact && keepSongColumn ->
                        lerp(COMPACT_SPLIT_TEXT_SCALE, COMPACT_SIDE_IMMERSIVE_SCALE, p)
                    compact -> lerp(COMPACT_SPLIT_TEXT_SCALE, 1f, p)
                    keepSongColumn -> lerp(SPLIT_TEXT_SCALE, SIDE_IMMERSIVE_TEXT_SCALE, p)
                    else -> lerp(SPLIT_TEXT_SCALE, 1f, p)
                }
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
                            val topInset =
                                if (hasTopHeader) (topHeaderClearancePx * p).roundToInt() else 0
                            val colWidth =
                                if (!keepSongColumn && constraints.maxWidth > readingMaxWidthPx) {
                                    lerp(constraints.maxWidth, readingMaxWidthPx, p)
                                } else {
                                    constraints.maxWidth
                                }
                            val colHeight = (constraints.maxHeight - topInset).coerceAtLeast(0)
                            val placeable =
                                measurable.measure(Constraints.fixed(colWidth, colHeight))
                            // Left-aligned in split and side modes; smoothly glides to center in
                            // top and lyrics-only fullscreen modes.
                            val x =
                                if (keepSongColumn) 0
                                else ((constraints.maxWidth - colWidth) * 0.5f * p).roundToInt()
                            layout(constraints.maxWidth, constraints.maxHeight) {
                                placeable.placeRelative(x, topInset)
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
                            allowLineClick = !isImmersive,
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

        // Top bar floats over the lyrics so hiding it in fullscreen never shifts lyrics; spans the
        // full panel width with topBarModifier so dragging down closes the sheet from either side.
        // Pane switcher leads; fullscreen and overflow actions trail as quiet standard icon buttons
        // matching the close button on the left.
        if (chromeVisible) {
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
                verticalAlignment = Alignment.CenterVertically,
            ) {
                ConnectedChoices(choices = panes, selected = pane, onSelect = onPaneChange)
                Spacer(Modifier.weight(1f))
                if (canEnterFullscreen) {
                    IconButton(
                        onClick = onEnterFullscreen,
                        shapes = IconButtonDefaults.shapes(),
                    ) {
                        Icon(Icons.Rounded.Fullscreen, stringResource(R.string.enter_fullscreen))
                    }
                    SidePanelOptionsMenuButton(
                        selected = immersiveLyricsInfo,
                        showEdit = compact,
                        expanded = layoutMenuOpen,
                        onExpandedChange = onLayoutMenuOpenChange,
                        onSelectLayout = onImmersiveLyricsInfoChange,
                        onEdit = onEdit,
                    )
                } else if (compact) {
                    IconButton(onClick = onEdit, shapes = IconButtonDefaults.shapes()) {
                        Icon(Icons.Rounded.Edit, stringResource(CoreUiR.string.edit_tags))
                    }
                }
            }
        }

        if (immersiveVisible) {
            if (hasTopHeader) {
                ImmersiveTopHeader(
                    track = track,
                    onExitFullscreen = onExitFullscreen,
                    modifier =
                        Modifier.align(Alignment.TopCenter)
                            .widthIn(max = ImmersiveReadingMaxWidth)
                            .fillMaxWidth()
                            .padding(horizontal = Spacing.large, vertical = Spacing.small)
                            .dissolved(immersivePresence)
                            .graphicsLayer {
                                translationY =
                                    -topBarSlidePx * (1f - immersiveProgress.value.coerceIn(0f, 1f))
                            },
                )
            } else {
                IconButton(
                    onClick = onExitFullscreen,
                    shapes = IconButtonDefaults.shapes(),
                    modifier =
                        Modifier.align(Alignment.TopEnd)
                            .padding(vertical = Spacing.small)
                            .dissolved(immersivePresence)
                            .graphicsLayer {
                                translationY =
                                    -topBarSlidePx * (1f - immersiveProgress.value.coerceIn(0f, 1f))
                            },
                ) {
                    Icon(
                        Icons.Rounded.FullscreenExit,
                        contentDescription = stringResource(R.string.exit_fullscreen),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }

        if (compact) {
            FloatingControls(
                playback = playback,
                positionMs = positionMs,
                player = player,
                source = source,
                frost = settled && chromeVisible,
                playButtonModifier = playButtonModifier,
                interactive = !isImmersive,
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

/**
 * Subtle song header shown at the top of centered fullscreen lyrics when [ImmersiveLyricsInfo.Top]
 * is active. Tapping either the header or the exit button returns to the normal player view.
 */
@Composable
private fun ImmersiveTopHeader(
    track: Track,
    onExitFullscreen: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier =
            modifier
                .clip(MaterialTheme.shapes.large)
                .clickable(
                    interactionSource = null,
                    indication = null,
                    onClick = onExitFullscreen,
                ),
        horizontalArrangement = Arrangement.spacedBy(Spacing.medium),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        TrackArtwork(
            track = track,
            shape = MaterialTheme.shapes.small,
            modifier = Modifier.size(TopHeaderArtworkSize),
        )
        Column(Modifier.weight(1f)) {
            TrackLine(track) { shown ->
                Text(
                    shown.title,
                    style = TrackNameDefaults.barTitleStyle,
                    maxLines = 1,
                    softWrap = false,
                    modifier = Modifier.basicMarquee(iterations = Int.MAX_VALUE),
                )
            }
            TrackLine(track, follows = true) { shown ->
                Text(
                    shown.artist ?: stringResource(CoreUiR.string.unknown_artist),
                    style = TrackNameDefaults.barArtistStyle,
                    color = TrackNameDefaults.artistColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        IconButton(onClick = onExitFullscreen, shapes = IconButtonDefaults.shapes()) {
            Icon(
                Icons.Rounded.FullscreenExit,
                contentDescription = stringResource(R.string.exit_fullscreen),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/**
 * Overflow menu for the wide player's top bar: full-screen lyrics layout choices as a selectable
 * group, plus "Edit tags" in a second group on compact landscape where [SecondaryControls] is
 * hidden.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun SidePanelOptionsMenuButton(
    selected: ImmersiveLyricsInfo,
    showEdit: Boolean,
    expanded: Boolean,
    onExpandedChange: (Boolean) -> Unit,
    onSelectLayout: (ImmersiveLyricsInfo) -> Unit,
    onEdit: () -> Unit,
) {
    val groupCount = if (showEdit) 2 else 1
    Box {
        IconButton(onClick = { onExpandedChange(true) }, shapes = IconButtonDefaults.shapes()) {
            Icon(
                Icons.Rounded.MoreVert,
                contentDescription = stringResource(CoreUiR.string.more_options),
            )
        }
        PopupMenu(expanded = expanded, onDismissRequest = { onExpandedChange(false) }) {
            PopupMenuGroup(index = 0, count = groupCount) {
                val entries = ImmersiveLyricsInfo.entries
                entries.forEachIndexed { index, option ->
                    SelectableDropdownMenuItem(
                        selected = option == selected,
                        onClick = {
                            onExpandedChange(false)
                            onSelectLayout(option)
                        },
                        text = { Text(stringResource(option.labelRes)) },
                        shapes = MenuDefaults.itemShape(index, entries.size),
                        leadingIcon = { Icon(option.icon, contentDescription = null) },
                        selectedLeadingIcon = {
                            Icon(Icons.Rounded.Check, contentDescription = null)
                        },
                    )
                }
            }
            if (showEdit) {
                Spacer(Modifier.height(MenuDefaults.GroupSpacing))
                PopupMenuGroup(index = 1, count = groupCount) {
                    DropdownMenuItem(
                        onClick = {
                            onExpandedChange(false)
                            onEdit()
                        },
                        text = { Text(stringResource(CoreUiR.string.edit_tags)) },
                        shape = MenuDefaults.itemShape(0, 1).shape,
                        leadingIcon = { Icon(Icons.Rounded.Edit, contentDescription = null) },
                    )
                }
            }
        }
    }
}

private val ImmersiveLyricsInfo.labelRes: Int
    get() =
        when (this) {
            ImmersiveLyricsInfo.Side -> CoreUiR.string.immersive_info_side
            ImmersiveLyricsInfo.Top -> CoreUiR.string.immersive_info_top
            ImmersiveLyricsInfo.Hidden -> CoreUiR.string.immersive_info_hidden
        }

private val ImmersiveLyricsInfo.icon: ImageVector
    get() =
        when (this) {
            ImmersiveLyricsInfo.Side -> Icons.Rounded.ViewColumn
            ImmersiveLyricsInfo.Top -> Icons.Rounded.ViewAgenda
            ImmersiveLyricsInfo.Hidden -> Icons.Rounded.Lyrics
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
 * @param interactive false while dissolved out in immersive mode so taps cannot trigger hidden
 *   controls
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
    interactive: Boolean = true,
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
        IconButton(
            onClick = { if (interactive) player.skipToPrevious() },
            shapes = IconButtonDefaults.shapes(),
        ) {
            Icon(Icons.Rounded.SkipPrevious, stringResource(R.string.previous))
        }
        PlayPauseButton(
            isPlaying = playback.isPlaying,
            onToggle = { if (interactive) player.togglePlayPause() },
            // The sheet's modifier first: it is what sizes the button on the way here.
            modifier = playButtonModifier.size(PlayPauseButtonDefaults.CompactSize),
        )
        IconButton(
            onClick = { if (interactive) player.skipToNext() },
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
            interactive = interactive,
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

private val FullPresence = { 1f }

private const val SONG_COLUMN_WEIGHT = 0.42f
private const val SIDE_IMMERSIVE_SONG_WEIGHT = 0.38f
private const val COMPACT_SIDE_IMMERSIVE_SONG_WEIGHT = 0.36f
private const val SONG_EXIT_SLIDE_FRACTION = 0.28f
private val SongColumnMaxWidth = 440.dp
private val SideImmersiveColumnMaxWidth = 360.dp

/** Comfortable max reading width for centered fullscreen lyrics on tablets and desktops. */
private val ImmersiveReadingMaxWidth = 780.dp

/** Space reserved above queue items so they clear the floating top switcher bar. */
private val TopBarClearance = 56.dp

/** Space reserved above centered lyrics when the subtle top song header is shown. */
private val TopHeaderClearance = 64.dp
private val TopHeaderArtworkSize = 44.dp

/** The room the floating controls take at the bottom of what scrolls beneath them. */
internal val FloatingControlsClearance = 80.dp

/**
 * Split modes draw below 1.0x and glide smoothly toward 1.0x in fullscreen without re-measuring any
 * text or overflowing the lyrics column width.
 */
private const val SPLIT_TEXT_SCALE = 0.88f
private const val SIDE_IMMERSIVE_TEXT_SCALE = 0.94f
private const val COMPACT_SPLIT_TEXT_SCALE = 0.92f
private const val COMPACT_SIDE_IMMERSIVE_SCALE = 0.96f

/**
 * How much of the controls' container covers what they float over: less than a bar's default, or
 * the frost is too faint to tell from a solid one over a backdrop this smooth.
 */
private const val FLOATING_CONTROLS_OPACITY = 0.6f
