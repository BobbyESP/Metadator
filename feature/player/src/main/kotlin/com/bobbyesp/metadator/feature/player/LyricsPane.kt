/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.feature.player

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.interaction.DragInteraction
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Lyrics
import androidx.compose.material.icons.rounded.VerticalAlignCenter
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MotionScheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.util.lerp
import com.bobbyesp.metadator.core.designsystem.blur.BlurSource
import com.bobbyesp.metadator.core.designsystem.blur.blurSource
import com.bobbyesp.metadator.core.designsystem.blur.frosted
import com.bobbyesp.metadator.core.designsystem.blur.outOfFocus
import com.bobbyesp.metadator.core.designsystem.component.PlaceholderCard
import com.bobbyesp.metadator.core.designsystem.theme.LocalDarkTheme
import com.bobbyesp.metadator.core.designsystem.theme.Spacing
import com.bobbyesp.metadator.core.designsystem.theme.resizedTo
import com.bobbyesp.metadator.core.domain.lyrics.TrackLyrics
import com.bobbyesp.metadator.core.ui.R as CoreUiR
import com.bobbyesp.metadator.lyrics.api.SongLyrics
import com.bobbyesp.metadator.lyrics.api.TimedLine
import com.bobbyesp.metadator.lyrics.api.TimedWord
import com.bobbyesp.metadator.player.api.PlaybackState
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest

/**
 * The lyrics of the song that is playing, as its file has them: following the song with a calm
 * frame-synchronous staggered spring cascade and signed depth-of-field blur where they are timed,
 * sweeping word by word with dual-layer optical bloom where each word is timed, and as plain text
 * to read where they are not.
 *
 * @param lyrics null while they are being read
 * @param displayMode chooses type scale and vertical rhythm for compact, split, or immersive views
 * @param bottomClearance the room whatever floats over the bottom of the pane takes
 * @param blurSource shared source recording backdrop + lyrics for frosted controls that float over
 *   this pane; only attached when a frosted surface actually needs it
 * @param settled whether the player sheet is at rest, open (Haze frost activates only at rest)
 * @param textScale optional Draw-phase zoom factor for silky transitions between split and
 *   fullscreen typography without re-measuring every line
 * @param allowLineClick whether tapping a timed lyric line seeks to it (disabled while immersive so
 *   tapping anywhere wakes controls instead of jumping in the song)
 * @param onFollowingChanged notified when the user starts or stops manually scrolling the lyrics
 * @param onBackgroundTap called when the user taps empty space around the lyrics (e.g. to wake
 *   hidden fullscreen controls)
 * @param onEdit asked to open the editor, which is where lyrics are added or looked up
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun LyricsPane(
    lyrics: TrackLyrics?,
    playback: PlaybackState,
    positionMs: () -> Long,
    onSeek: (Long) -> Unit,
    onEdit: () -> Unit,
    displayMode: LyricsDisplayMode,
    bottomClearance: Dp,
    modifier: Modifier = Modifier,
    blurSource: BlurSource? = null,
    settled: Boolean = true,
    textScale: () -> Float = DefaultTextScale,
    allowLineClick: Boolean = true,
    onFollowingChanged: (Boolean) -> Unit = {},
    onBackgroundTap: (() -> Unit)? = null,
) {
    Crossfade(
        targetState = lyrics,
        animationSpec = MaterialTheme.motionScheme.defaultEffectsSpec(),
        modifier = modifier,
        label = "Lyrics",
    ) { shown ->
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            when (shown) {
                null -> LoadingIndicator()
                TrackLyrics.None ->
                    Notice(bottomClearance) {
                        PlaceholderCard(
                            title = stringResource(R.string.no_lyrics),
                            description = stringResource(R.string.no_lyrics_description),
                            icon = Icons.Rounded.Lyrics,
                            actionText = stringResource(CoreUiR.string.edit_tags),
                            actionIcon = Icons.Rounded.Edit,
                            onAction = onEdit,
                        )
                    }

                TrackLyrics.Unreadable ->
                    Notice(bottomClearance) {
                        PlaceholderCard(
                            title = stringResource(R.string.lyrics_unreadable),
                            description = stringResource(R.string.lyrics_unreadable_description),
                            icon = Icons.Rounded.ErrorOutline,
                            isError = true,
                        )
                    }

                is TrackLyrics.Available ->
                    when (val song = shown.lyrics) {
                        is SongLyrics.Plain ->
                            PlainLyrics(
                                text = song.text,
                                displayMode = displayMode,
                                bottomClearance = bottomClearance,
                                blurSource = blurSource,
                                onBackgroundTap = onBackgroundTap,
                            )

                        is SongLyrics.Synced ->
                            SyncedLyrics(
                                lines = song.lines,
                                playback = playback,
                                positionMs = positionMs,
                                onSeek = onSeek,
                                displayMode = displayMode,
                                bottomClearance = bottomClearance,
                                blurSource = blurSource,
                                settled = settled,
                                textScale = textScale,
                                allowLineClick = allowLineClick,
                                onFollowingChanged = onFollowingChanged,
                                onBackgroundTap = onBackgroundTap,
                            )
                    }
            }
        }
    }
}

/** Scrolls, because a card with a button is taller than a phone on its side. */
@Composable
private fun Notice(bottomClearance: Dp, content: @Composable () -> Unit) {
    Box(
        Modifier.fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(top = Spacing.large, bottom = Spacing.large + bottomClearance),
        contentAlignment = Alignment.Center,
    ) {
        content()
    }
}

@Composable
private fun PlainLyrics(
    text: String,
    displayMode: LyricsDisplayMode,
    bottomClearance: Dp,
    blurSource: BlurSource?,
    onBackgroundTap: (() -> Unit)?,
) {
    val style =
        when (displayMode) {
            LyricsDisplayMode.Compact -> MaterialTheme.typography.titleMedium
            LyricsDisplayMode.Standard -> MaterialTheme.typography.titleLarge
            LyricsDisplayMode.Immersive -> MaterialTheme.typography.headlineSmall
        }
    val currentBackgroundTap by rememberUpdatedState(onBackgroundTap)
    Box(
        Modifier.fillMaxSize().pointerInput(Unit) {
            detectTapGestures(onTap = { currentBackgroundTap?.invoke() })
        }
    ) {
        Text(
            text,
            style = style,
            color = MaterialTheme.colorScheme.onSurface,
            modifier =
                Modifier.fillMaxSize()
                    .then(
                        if (blurSource != null) Modifier.blurSource(blurSource, zIndex = 1f)
                        else Modifier
                    )
                    .fadingEdges()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = Spacing.large)
                    .padding(top = Spacing.huge, bottom = Spacing.huge * 2 + bottomClearance),
        )
    }
}

/**
 * Timed lyrics with Apple Music-style calm fluidity:
 * - The active line rests near the upper third; switching lines glides every visible item through a
 *   frame-synchronous staggered spring wave ([LyricWaveCoordinator]) starting immediately on frame
 *   1 with zero initial jump.
 * - Inactive lines step back in opacity, scale, and signed depth-of-field blur (past lines receding
 *   softer than upcoming lines, plus gentle optical defocus at viewport edges), sharpening
 *   immediately when the user scrolls to browse.
 * - Active vocals render with crisp near-white cores (dark) or vibrant accent (light) over a true
 *   dual-layer optical bloom aligned to the exact line layout.
 * - Long intros and instrumental breaks show luminous breathing dots ([InterludeDots]).
 */
@Composable
private fun SyncedLyrics(
    lines: List<TimedLine>,
    playback: PlaybackState,
    positionMs: () -> Long,
    onSeek: (Long) -> Unit,
    displayMode: LyricsDisplayMode,
    bottomClearance: Dp,
    blurSource: BlurSource?,
    settled: Boolean,
    textScale: () -> Float,
    allowLineClick: Boolean,
    onFollowingChanged: (Boolean) -> Unit,
    onBackgroundTap: (() -> Unit)?,
) {
    val slots = remember(lines) { buildLyricsTimeline(lines) }
    val clock = rememberPlaybackClock(playback, positionMs)
    // Derived so a clock ticking every frame recomposes only when the active slot changes.
    val activeSlotIndex by
        remember(slots, clock) { derivedStateOf { slots.activeSlotIndexAt(clock.positionMs) } }
    val listState = rememberLazyListState()
    val wave = remember(lines) { LyricWaveCoordinator() }
    val motion = MaterialTheme.motionScheme
    val colors = MaterialTheme.colorScheme
    val dark = LocalDarkTheme.current
    val textColor = colors.onSurface
    // Crisp Apple Music-style active palette: near-white core on dark backdrops so glyphs stay
    // razor legible over the wide accent aura, pure accent on light surfaces for strong contrast.
    val litColor = if (dark) lerp(Color.White, colors.primary, 0.10f) else colors.primary
    val coreGlowColor = if (dark) Color.White else colors.primary
    val outerGlowColor = colors.primary
    val measurer = rememberTextMeasurer()
    var following by remember(lines) { mutableStateOf(true) }
    var initializedForSong by remember(lines) { mutableStateOf(false) }
    // Track height only (avoiding BoxWithConstraints subcomposition) so animating column width in
    // NowPlayingWide never triggers a subcomposition pass across all visible lyrics.
    var viewportHeightPx by remember { mutableIntStateOf(0) }

    LaunchedEffect(following) { onFollowingChanged(following) }

    // Single lightweight physics loop for all visible lines; steps immediately on frame 1 and
    // suspends completely once every spring settles.
    LaunchedEffect(wave, wave.isActive) {
        if (!wave.isActive) return@LaunchedEffect
        while (withFrameNanos { wave.stepFrame(it) }) {
            // Advances immediately on frame 1 until all springs settle.
        }
    }

    LaunchedEffect(listState, wave) {
        listState.interactionSource.interactions.collectLatest { interaction ->
            when (interaction) {
                is DragInteraction.Start -> {
                    following = false
                    wave.cancel()
                }
                is DragInteraction.Stop,
                is DragInteraction.Cancel -> {
                    delay(RESUME_FOLLOWING_MS.milliseconds)
                    following = true
                }
            }
        }
    }

    LaunchedEffect(slots, activeSlotIndex, following) {
        if (!following || slots.isEmpty()) return@LaunchedEffect
        val target = activeSlotIndex.coerceAtLeast(0)
        if (!initializedForSong) {
            initializedForSong = true
            listState.scrollToItem(target)
            return@LaunchedEffect
        }
        val maxWaveJumpPx = viewportHeightPx * MAX_WAVE_JUMP_FRACTION
        val visibleItems = listState.layoutInfo.visibleItemsInfo
        val onScreen = visibleItems.firstOrNull { it.index == target }
        // An item's offset is relative to where content starts below contentPadding: offset 0 is
        // the resting line.
        if (onScreen != null && abs(onScreen.offset) <= maxWaveJumpPx) {
            val needed = onScreen.offset.toFloat()
            if (abs(needed) >= 1f) {
                val consumed = listState.scrollBy(needed)
                if (abs(consumed) >= 1f) {
                    val afterVisible = listState.layoutInfo.visibleItemsInfo
                    val avgItemPx =
                        if (afterVisible.isNotEmpty()) {
                            (afterVisible.sumOf { it.size }.toFloat() / afterVisible.size)
                                .coerceAtLeast(MIN_AVG_ITEM_PX)
                        } else {
                            DEFAULT_AVG_ITEM_PX
                        }
                    // Scale buffer by how many items the jump spanned so lines newly entering the
                    // viewport always participate in the wave without popping into place.
                    val extraItems =
                        (abs(consumed) / avgItemPx + WAVE_BUFFER_ITEMS)
                            .toInt()
                            .coerceIn(WAVE_BUFFER_ITEMS, MAX_WAVE_BUFFER_ITEMS)
                    val firstIdx =
                        ((afterVisible.firstOrNull()?.index ?: target) - extraItems).coerceAtLeast(
                            0
                        )
                    val lastIdx =
                        ((afterVisible.lastOrNull()?.index ?: target) + extraItems).coerceAtMost(
                            slots.lastIndex
                        )
                    wave.trigger(
                        visibleRange = firstIdx..lastIdx,
                        anchorIndex = target,
                        deltaY = consumed,
                        forward = consumed >= 0f,
                    )
                }
            }
        } else {
            wave.cancel()
            listState.animateScrollToItem(target)
        }
    }

    // Measure at the active (larger) font size and scale down while inactive so long lines already
    // wrap at their active line breaks and never re-wrap, clip horizontally, or jump height
    // mid-animation.
    val typography = MaterialTheme.typography
    val style =
        remember(displayMode, typography) {
            when (displayMode) {
                LyricsDisplayMode.Compact ->
                    typography.headlineSmallEmphasized.resizedTo(COMPACT_ACTIVE_SIZE)
                LyricsDisplayMode.Standard ->
                    typography.headlineMediumEmphasized.resizedTo(STANDARD_ACTIVE_SIZE)
                LyricsDisplayMode.Immersive ->
                    typography.headlineLargeEmphasized.resizedTo(IMMERSIVE_ACTIVE_SIZE)
            }
        }
    val itemSpacing =
        when (displayMode) {
            LyricsDisplayMode.Compact -> Spacing.extraSmall
            LyricsDisplayMode.Standard -> Spacing.small
            LyricsDisplayMode.Immersive -> Spacing.medium
        }
    val restScale =
        when (displayMode) {
            LyricsDisplayMode.Compact -> COMPACT_REST_SCALE
            LyricsDisplayMode.Standard -> STANDARD_REST_SCALE
            LyricsDisplayMode.Immersive -> IMMERSIVE_REST_SCALE
        }
    val density = LocalDensity.current
    val viewportHeightDp = with(density) { viewportHeightPx.toDp() }

    val currentBackgroundTap by rememberUpdatedState(onBackgroundTap)
    Box(
        Modifier.fillMaxSize()
            .onSizeChanged { size ->
                if (viewportHeightPx != size.height) viewportHeightPx = size.height
            }
            .pointerInput(Unit) { detectTapGestures(onTap = { currentBackgroundTap?.invoke() }) }
    ) {
        LazyColumn(
            state = listState,
            modifier =
                Modifier.fillMaxSize()
                    .then(
                        if (blurSource != null) Modifier.blurSource(blurSource, zIndex = 1f)
                        else Modifier
                    )
                    .fadingEdges(),
            contentPadding =
                PaddingValues(
                    top = viewportHeightDp * RESTING_FRACTION,
                    bottom = viewportHeightDp * (1f - RESTING_FRACTION) + bottomClearance,
                ),
            verticalArrangement = Arrangement.spacedBy(itemSpacing),
        ) {
            itemsIndexed(
                slots,
                key = { _, slot -> slot.key },
                contentType = { _, slot ->
                    when (slot) {
                        is LyricSlot.Line -> "line"
                        is LyricSlot.Interlude -> "interlude"
                    }
                },
            ) { index, slot ->
                val active = index == activeSlotIndex
                val signedDistance = if (activeSlotIndex < 0) index else index - activeSlotIndex
                when (slot) {
                    is LyricSlot.Line ->
                        LyricLine(
                            index = index,
                            line = slot.line,
                            active = active,
                            signedDistance = signedDistance,
                            following = following,
                            listState = listState,
                            clock = clock,
                            wave = wave,
                            style = style,
                            restScale = restScale,
                            textColor = textColor,
                            litColor = litColor,
                            coreGlowColor = coreGlowColor,
                            outerGlowColor = outerGlowColor,
                            dark = dark,
                            measurer = measurer,
                            motion = motion,
                            textScale = textScale,
                            allowClick = allowLineClick,
                            onClick = {
                                following = true
                                onSeek(slot.line.startMs)
                            },
                        )

                    is LyricSlot.Interlude ->
                        InterludeDots(
                            index = index,
                            startMs = slot.startMs,
                            endMs = slot.endMs,
                            active = active,
                            clock = clock,
                            wave = wave,
                            color = litColor,
                            glowColor = outerGlowColor,
                            dark = dark,
                            motion = motion,
                            large = displayMode == LyricsDisplayMode.Immersive,
                        )
                }
            }
        }

        AnimatedVisibility(
            visible = !following,
            enter =
                scaleIn(motion.fastSpatialSpec(), initialScale = 0.85f) +
                    fadeIn(motion.fastEffectsSpec()),
            exit =
                scaleOut(motion.fastEffectsSpec(), targetScale = 0.85f) +
                    fadeOut(motion.fastEffectsSpec()),
            modifier =
                Modifier.align(Alignment.BottomCenter)
                    .padding(bottom = Spacing.large + bottomClearance),
        ) {
            BackToCurrentLinePill(
                blurSource = blurSource.takeIf { settled },
                onClick = { following = true },
            )
        }
    }
}

/**
 * Floating "Back to the current line" button: frosted glass over the lyrics when a settled
 * [blurSource] is available, falling back cleanly to a tonal button otherwise.
 */
@Composable
private fun BackToCurrentLinePill(blurSource: BlurSource?, onClick: () -> Unit) {
    if (blurSource != null) {
        val container = MaterialTheme.colorScheme.surfaceContainerHigh
        val content = MaterialTheme.colorScheme.onSurface
        Row(
            modifier =
                Modifier.frosted(
                        source = blurSource,
                        containerColor = container,
                        shape = CircleShape,
                        containerOpacity = PILL_FROST_OPACITY,
                    )
                    .clip(CircleShape)
                    .clickable(onClick = onClick)
                    .padding(horizontal = Spacing.large, vertical = Spacing.medium),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(ButtonDefaults.IconSpacing),
        ) {
            Icon(
                Icons.Rounded.VerticalAlignCenter,
                contentDescription = null,
                tint = content,
                modifier = Modifier.size(ButtonDefaults.IconSize),
            )
            Text(
                stringResource(R.string.back_to_current_line),
                style = MaterialTheme.typography.labelLargeEmphasized,
                color = content,
            )
        }
    } else {
        FilledTonalButton(onClick = onClick, shapes = ButtonDefaults.shapes()) {
            Icon(
                Icons.Rounded.VerticalAlignCenter,
                contentDescription = null,
                modifier = Modifier.size(ButtonDefaults.IconSize),
            )
            Text(
                stringResource(R.string.back_to_current_line),
                modifier = Modifier.padding(start = ButtonDefaults.IconSpacing),
            )
        }
    }
}

/**
 * One lyric line. The active line bumps briskly forward with an energetic arrival spring and
 * luminous dual-layer optical bloom behind sung vocals; departing lines recede calmly on a
 * critically damped spring while preserving their swept state. Surrounding lines step back in
 * opacity, scale, and signed depth-of-field blur (deepening subtly at viewport edges), sharpening
 * immediately when the user scrolls to browse.
 */
@Composable
private fun LyricLine(
    index: Int,
    line: TimedLine,
    active: Boolean,
    signedDistance: Int,
    following: Boolean,
    listState: LazyListState,
    clock: PlaybackClock,
    wave: LyricWaveCoordinator,
    style: TextStyle,
    restScale: Float,
    textColor: Color,
    litColor: Color,
    coreGlowColor: Color,
    outerGlowColor: Color,
    dark: Boolean,
    measurer: TextMeasurer,
    motion: MotionScheme,
    textScale: () -> Float,
    allowClick: Boolean,
    onClick: () -> Unit,
) {
    val isWordByWord = line.words.isNotEmpty()
    val focus =
        animateFloatAsState(
            targetValue = if (active) 1f else 0f,
            animationSpec = if (active) LyricFocusEnterSpring else LyricFocusExitSpring,
            label = "LyricFocus",
        )
    // For an active word-by-word line, target WAITING_ALPHA directly so unsung words ease
    // monotonically from their resting alpha with zero upward white flash.
    val restAlpha =
        animateFloatAsState(
            targetValue =
                if (active && isWordByWord) WAITING_ALPHA
                else lyricRestAlpha(signedDistance = signedDistance, following = following),
            animationSpec = motion.defaultEffectsSpec(),
            label = "LyricAlpha",
        )
    // Incoming active lines sharpen quickly so word 0 is crisp immediately; leaving lines soften
    // calmly into the background.
    val blurDp =
        animateFloatAsState(
            targetValue = lyricBlurDp(signedDistance = signedDistance, following = following),
            animationSpec =
                if (signedDistance == 0 || !following) motion.fastEffectsSpec()
                else motion.defaultEffectsSpec(),
            label = "LyricBlur",
        )
    val interactions = remember { MutableInteractionSource() }
    val pressed by interactions.collectIsPressedAsState()
    val pressScale =
        animateFloatAsState(
            targetValue = if (pressed) PRESSED_LINE_SCALE else 1f,
            animationSpec = motion.fastSpatialSpec(),
            label = "LyricPress",
        )

    var layout by remember(line) { mutableStateOf<TextLayoutResult?>(null) }
    val places = remember(line) { WordPlaces() }
    val rowLayouts = remember(line) { LineRowLayouts() }
    val bloomPaints = remember(dark) { BloomPaints(dark) }
    val lineBloomCache = remember(line) { LineBloomCache() }
    val sweepScratch = remember(line) { SweepScratch() }
    val positionLatch = remember(line) { ActivePositionLatch() }

    // Computed strictly in Draw phase: returns 0.dp immediately on sharp lines so outOfFocus
    // detaches its RenderEffect layer completely (zero offscreen overhead, crisp subpixel glyphs,
    // unclipped outer bloom), and adds O(1) viewport-edge optical defocus on receding lines.
    val blurRadius =
        remember(blurDp, listState, index, signedDistance, following) {
            {
                val base = blurDp.value
                if ((signedDistance == 0 || !following) && smoothBlurDp(base) <= 0f) {
                    0.dp
                } else {
                    val edgeBlur =
                        if (following && signedDistance != 0) {
                            viewportEdgeFactor(listState, index) * EDGE_OPTICAL_BLUR_DP
                        } else {
                            0f
                        }
                    smoothBlurDp((base + edgeBlur).coerceAtMost(MAX_LYRIC_BLUR_DP)).dp
                }
            }
        }

    Text(
        line.text,
        style = style,
        color = textColor,
        onTextLayout = { measured ->
            layout = measured
            if (isWordByWord) {
                places.measure(measured, line.words)
                rowLayouts.prepare(measured, style, measurer)
            }
        },
        modifier =
            Modifier.fillMaxWidth()
                // No ripple: tactile scale feedback + jumping the song there is the response.
                .clickable(
                    enabled = allowClick,
                    interactionSource = interactions,
                    indication = null,
                    onClick = onClick,
                )
                // Pad before scaling so TransformOrigin(0f, 0.5f) sits at the text's exact leading
                // edge and lines never wobble horizontally as they grow into focus.
                .padding(horizontal = Spacing.large, vertical = Spacing.small)
                .graphicsLayer {
                    val rawFocus = focus.value
                    // Keep alpha at 1f while active or settling so bloom never gets double-alpha
                    // modulated or clipped by an offscreen alpha buffer; resting lines have no
                    // bloom and modulate cleanly in a single pass.
                    alpha = if (active || rawFocus > FOCUS_EPSILON) 1f else restAlpha.value
                    val scale =
                        lerp(restScale, 1f, rawFocus.coerceIn(0f, 1.03f)) *
                            textScale() *
                            pressScale.value
                    scaleX = scale
                    scaleY = scale
                    translationY = wave.offsetFor(index)
                    // From the edge the text starts at, so lines stay aligned as they bump.
                    transformOrigin = TransformOrigin(0f, 0.5f)
                }
                .outOfFocus(bounded = false, radius = blurRadius)
                .drawWithContent {
                    val measured = layout
                    val f = focus.value.coerceIn(0f, 1f)
                    if (active) {
                        positionLatch.lastPositionMs = clock.positionMs
                    }
                    when {
                        measured == null || (!active && f <= FOCUS_EPSILON) -> drawContent()
                        isWordByWord -> {
                            // Continue drawing via drawSweep on departure using the latched active
                            // timestamp so color, bloom, and lift dissolve seamlessly from the
                            // exact swept state with zero white flash or vertical snap.
                            val exitFocus = if (active) 1f else f
                            val drawPositionMs =
                                if (active) clock.positionMs else positionLatch.lastPositionMs
                            val restColor =
                                textColor.copy(alpha = textColor.alpha * restAlpha.value)
                            val effectiveLit =
                                if (active) litColor else lerp(restColor, litColor, f)
                            drawSweep(
                                layout = measured,
                                rowLayouts = rowLayouts,
                                words = line.words,
                                places = places,
                                bloomPaints = bloomPaints,
                                scratch = sweepScratch,
                                positionMs = drawPositionMs,
                                exitFocus = exitFocus,
                                unsungAlpha = restAlpha.value,
                                lit = effectiveLit,
                                waiting = textColor,
                                coreGlowColor = coreGlowColor,
                                outerGlowColor = outerGlowColor,
                                dark = dark,
                            )
                        }
                        else ->
                            drawLineBloom(
                                layout = measured,
                                bloomPaints = bloomPaints,
                                cache = lineBloomCache,
                                focus = f,
                                restAlpha = restAlpha.value,
                                textColor = textColor,
                                litColor = litColor,
                                coreGlowColor = coreGlowColor,
                                outerGlowColor = outerGlowColor,
                                dark = dark,
                            )
                    }
                },
    )
}

/**
 * How far item [index]'s vertical center penetrates the top or bottom [EDGE_FADE] band of the
 * viewport, in `0f..1f`. Runs in `O(1)` via direct offset indexing into [LazyListState.layoutInfo]
 * so reading it during Draw never scans the visible list.
 */
private fun viewportEdgeFactor(listState: LazyListState, index: Int): Float {
    val info = listState.layoutInfo
    val visible = info.visibleItemsInfo
    val firstIdx = visible.firstOrNull()?.index ?: return 0f
    val item = visible.getOrNull(index - firstIdx) ?: return 0f
    if (item.index != index) return 0f
    val span = (info.viewportEndOffset - info.viewportStartOffset).toFloat()
    if (span <= 1f) return 0f
    val center = (item.offset + item.size * 0.5f) - info.viewportStartOffset
    val band = span * EDGE_FADE
    val distFromEdge = minOf(center, span - center)
    return (1f - distFromEdge / band).coerceIn(0f, 1f)
}

/**
 * Calm three-dot indicator shown during intros and instrumental interludes. Sits quietly as a
 * natural stanza break when inactive and scales smoothly into three luminous breathing dots with a
 * soft pre-cached radial bloom halo so interludes feel cohesive with active glowing vocals. Reads
 * [PlaybackClock.positionMs] strictly in Draw phase with zero per-frame allocations.
 */
@Composable
private fun InterludeDots(
    index: Int,
    startMs: Long,
    endMs: Long,
    active: Boolean,
    clock: PlaybackClock,
    wave: LyricWaveCoordinator,
    color: Color,
    glowColor: Color,
    dark: Boolean,
    motion: MotionScheme,
    large: Boolean,
) {
    val presenceAlpha =
        animateFloatAsState(
            targetValue = if (active) 1f else 0f,
            animationSpec = motion.defaultEffectsSpec(),
            label = "InterludeAlpha",
        )
    val presenceScale =
        animateFloatAsState(
            targetValue = if (active) 1f else 0f,
            animationSpec = if (active) LyricFocusEnterSpring else LyricFocusExitSpring,
            label = "InterludeScale",
        )
    val baseRadius = if (large) 6.dp else 5.dp
    val dotGap = if (large) 12.dp else 10.dp

    Box(
        Modifier.fillMaxWidth()
            .height(InterludeSlotHeight)
            .graphicsLayer { translationY = wave.offsetFor(index) }
            .padding(horizontal = Spacing.large)
            .drawWithCache {
                val radiusPx = baseRadius.toPx()
                val stepPx = radiusPx * 2f + dotGap.toPx()
                val haloRadiusPx = radiusPx * INTERLUDE_HALO_RADIUS_MULTIPLIER
                val haloPeak = if (dark) DARK_INTERLUDE_HALO_ALPHA else LIGHT_INTERLUDE_HALO_ALPHA
                val haloBlend = if (dark) BlendMode.Screen else BlendMode.SrcOver
                // Pre-built unit-centered radial halo so breathing frames allocate zero Brushes.
                val haloBrush =
                    Brush.radialGradient(
                        0f to glowColor.copy(alpha = haloPeak),
                        0.42f to glowColor.copy(alpha = haloPeak * 0.36f),
                        1f to Color.Transparent,
                        center = Offset.Zero,
                        radius = haloRadiusPx,
                    )
                onDrawBehind {
                    val alphaP = presenceAlpha.value.coerceIn(0f, 1f)
                    if (alphaP <= 0.005f) return@onDrawBehind
                    val scaleP = lerp(INTERLUDE_ENTER_SCALE, 1f, presenceScale.value)
                    val duration = (endMs - startMs).coerceAtLeast(1L).toFloat()
                    val progress = ((clock.positionMs - startMs) / duration).coerceIn(0f, 1f)
                    val breathPhase =
                        (clock.positionMs % INTERLUDE_BREATH_MS) / INTERLUDE_BREATH_MS.toFloat()
                    val cy = size.height * 0.5f

                    for (dot in 0 until INTERLUDE_DOT_COUNT) {
                        val slotStart = dot / INTERLUDE_DOT_COUNT.toFloat()
                        val slotEnd = (dot + 1) / INTERLUDE_DOT_COUNT.toFloat()
                        val dotFill =
                            ((progress - slotStart) / (slotEnd - slotStart)).coerceIn(0f, 1f)
                        val waveBreath =
                            sin((breathPhase - dot * 0.16f) * 2.0 * PI).toFloat() * 0.5f + 0.5f
                        val dotScale =
                            lerp(0.78f, 1.08f, dotFill) * lerp(0.92f, 1.05f, waveBreath) * scaleP
                        val dotAlpha = lerp(0.28f, 0.96f, dotFill) * alphaP
                        val haloAlpha =
                            lerp(0.18f, 1f, dotFill) * lerp(0.82f, 1.12f, waveBreath) * alphaP
                        val cx = radiusPx + dot * stepPx

                        if (haloAlpha > 0.01f) {
                            translate(left = cx, top = cy) {
                                scale(scale = dotScale, pivot = Offset.Zero) {
                                    drawCircle(
                                        brush = haloBrush,
                                        radius = haloRadiusPx,
                                        center = Offset.Zero,
                                        alpha = haloAlpha.coerceIn(0f, 1f),
                                        blendMode = haloBlend,
                                    )
                                }
                            }
                        }
                        drawCircle(
                            color = color.copy(alpha = dotAlpha),
                            radius = radiusPx * dotScale,
                            center = Offset(cx, cy),
                        )
                    }
                }
            }
    )
}

/**
 * Draws a line-by-line active (or settling) lyric with true dual-layer optical bloom behind crisp
 * foreground text:
 * 1. Outer atmospheric accent halo ([OuterLineGlowBlur])
 * 2. Tight luminous inner corona ([InnerLineGlowBlur])
 *
 * Both layers composite together through [BloomPaints.bloomLayer] (`Screen` in dark mode, `SrcOver`
 * in light mode) inside bounds expanded past the outer blur radius so bloom never clips at text
 * edges. All `Rect` and `Shadow` objects are cached in [cache] for zero allocations once settled.
 */
private fun DrawScope.drawLineBloom(
    layout: TextLayoutResult,
    bloomPaints: BloomPaints,
    cache: LineBloomCache,
    focus: Float,
    restAlpha: Float,
    textColor: Color,
    litColor: Color,
    coreGlowColor: Color,
    outerGlowColor: Color,
    dark: Boolean,
) {
    val outerBlurPx = OuterLineGlowBlur.toPx()
    val innerBlurPx = InnerLineGlowBlur.toPx()
    val outerAlpha = (if (dark) DARK_OUTER_LINE_GLOW_ALPHA else LIGHT_OUTER_LINE_GLOW_ALPHA) * focus
    val innerAlpha = (if (dark) DARK_INNER_LINE_GLOW_ALPHA else LIGHT_INNER_LINE_GLOW_ALPHA) * focus

    if (outerAlpha > 0.005f || innerAlpha > 0.005f) {
        val pad = outerBlurPx * BLOOM_BOUNDS_PAD_MULTIPLIER
        val bounds = cache.bounds(size.width, size.height, pad)
        val outerShadow = cache.outerShadow(outerGlowColor, outerAlpha, outerBlurPx)
        val innerShadow = cache.innerShadow(coreGlowColor, innerAlpha, innerBlurPx)

        drawIntoCanvas { canvas ->
            canvas.saveLayer(bounds, bloomPaints.bloomLayer)
            try {
                if (outerAlpha > 0.005f) {
                    drawText(
                        layout,
                        color = outerGlowColor.copy(alpha = outerAlpha * BLOOM_FILL_RATIO),
                        shadow = outerShadow,
                    )
                }
                if (innerAlpha > 0.005f) {
                    drawText(
                        layout,
                        color = coreGlowColor.copy(alpha = innerAlpha * INNER_BLOOM_FILL_RATIO),
                        shadow = innerShadow,
                    )
                }
            } finally {
                canvas.restore()
            }
        }
    }

    val textAlpha = lerp(restAlpha, 1f, focus)
    val activeTextColor = lerp(textColor, litColor, focus).copy(alpha = textColor.alpha * textAlpha)
    drawText(layout, color = activeTextColor)
}

/**
 * Draws an active (or smoothly departing) word-by-word line in two passes using the exact line
 * layout (zero kerning or baseline drift, zero `TextMeasurer.measure` calls during draw):
 * 1. **Per-row dual-layer optical bloom**: one offscreen `Screen`/`SrcOver` layer per actively
 *    glowing row, drawing outer atmospheric accent bloom + tight luminous inner corona from the
 *    row's exact layout (zero horizontal or vertical blur clipping), sculpted smoothly across
 *    decayed, sustained, and sweeping words with a continuous `DstIn` horizontal feather mask.
 * 2. **Batched crisp per-word sweep & lift**: contiguous unsung words and contiguous settled-lit
 *    words each collapse into a single `drawText` call, while actively sweeping words render in one
 *    seamless `Brush.horizontalGradient` pass with zero pop at `progress = 1f`.
 */
private fun DrawScope.drawSweep(
    layout: TextLayoutResult,
    rowLayouts: LineRowLayouts,
    words: List<TimedWord>,
    places: WordPlaces,
    bloomPaints: BloomPaints,
    scratch: SweepScratch,
    positionMs: Long,
    exitFocus: Float,
    unsungAlpha: Float,
    lit: Color,
    waiting: Color,
    coreGlowColor: Color,
    outerGlowColor: Color,
    dark: Boolean,
) {
    if (layout.layoutInput.text.isEmpty()) return
    places.measure(layout, words)
    val count = places.rows.size
    if (count == 0) {
        drawText(layout, color = waiting.copy(alpha = waiting.alpha * unsungAlpha.coerceIn(0f, 1f)))
        return
    }

    val rows = places.rows
    val lefts = places.lefts
    val rights = places.rights
    val unsung = waiting.copy(alpha = waiting.alpha * unsungAlpha.coerceIn(0f, 1f))
    val featherPx = SweepFeather.toPx()
    val minFeatherPx = MinSweepFeather.toPx()
    val risePx = WordRise.toPx()
    val outerBlurPx = OuterWordGlowBlur.toPx()
    val innerBlurPx = InnerWordGlowBlur.toPx()
    val outerPeakAlpha = if (dark) DARK_OUTER_WORD_GLOW_ALPHA else LIGHT_OUTER_WORD_GLOW_ALPHA
    val innerPeakAlpha = if (dark) DARK_INNER_WORD_GLOW_ALPHA else LIGHT_INNER_WORD_GLOW_ALPHA
    val bloomPad = outerBlurPx * BLOOM_BOUNDS_PAD_MULTIPLIER

    // Pass 1: Per-row dual-layer optical bloom painted cleanly behind crisp sweep glyphs.
    val tailPx = (outerBlurPx * 0.55f).coerceAtLeast(minFeatherPx)
    for (row in 0 until layout.lineCount) {
        val rowLayout = rowLayouts.layoutFor(layout, row) ?: continue
        var rowWordCount = 0
        var peakStrength = 0f
        var uniformFullRow = true
        var maxRowRise = 0f

        for (i in 0 until count) {
            if (rows[i] != row) continue
            scratch.ensureWordCapacity(rowWordCount + 1)
            scratch.rowWordIndices[rowWordCount++] = i
            val strength = words[i].wordGlowAt(positionMs) * exitFocus
            val progress = words[i].sweepProgressAt(positionMs)
            val wordRiseNorm = words[i].wordRiseAt(positionMs)
            if (wordRiseNorm > maxRowRise) maxRowRise = wordRiseNorm
            if (strength > 0.005f && progress > 0f) {
                if (strength > peakStrength) peakStrength = strength
                if (progress < 1f) uniformFullRow = false
            } else {
                uniformFullRow = false
            }
        }
        if (rowWordCount == 0 || peakStrength <= 0.005f) continue

        if (uniformFullRow) {
            for (k in 0 until rowWordCount) {
                val idx = scratch.rowWordIndices[k]
                val rel = (words[idx].wordGlowAt(positionMs) * exitFocus) / peakStrength
                if (rel < 0.96f) {
                    uniformFullRow = false
                    break
                }
            }
        }

        // Anchor the row's soft bloom to a monotonic rise envelope capped at WORD_REST_RISE so it
        // glides up once as the row enters and never dips vertically when a new word starts at 0.
        val bloomRise = risePx * minOf(maxRowRise, WORD_REST_RISE) * exitFocus
        val rowOriginX = rowLayouts.leftFor(layout, row)
        val rowOriginY = rowLayouts.topFor(layout, row) - bloomRise
        val rowLeft = layout.getLineLeft(row)
        val rowRight = layout.getLineRight(row)
        val rowTop = layout.getLineTop(row) - bloomRise
        val rowBottom = layout.getLineBottom(row) - bloomRise
        val layerLeft = rowLeft - bloomPad
        val layerRight = rowRight + bloomPad
        val layerWidth = (layerRight - layerLeft).coerceAtLeast(1f)
        val layerBounds =
            scratch.bounds(
                left = layerLeft,
                top = rowTop - bloomPad,
                right = layerRight,
                bottom = rowBottom + bloomPad,
            )

        val outerAlpha = outerPeakAlpha * peakStrength
        val innerAlpha = innerPeakAlpha * peakStrength
        val outerShadow = scratch.outerShadow(outerGlowColor, outerAlpha, outerBlurPx)
        val innerShadow = scratch.innerShadow(coreGlowColor, innerAlpha, innerBlurPx)

        // Build continuous per-word DstIn mask stops across the row so the bloom glides seamlessly
        // across word boundaries without dark valleys or hard cuts at inter-word spaces.
        val maskStops = scratch.maskStops
        if (!uniformFullRow) {
            maskStops.clear()
            var lastStop = 0f
            fun addStop(x: Float, alpha: Float) {
                val t = ((x - layerLeft) / layerWidth).coerceIn(lastStop, 1f)
                lastStop = t
                maskStops.add(t to Color.Black.copy(alpha = alpha.coerceIn(0f, 1f)))
            }

            val firstIdx = scratch.rowWordIndices[0]
            val firstRel =
                ((words[firstIdx].wordGlowAt(positionMs) * exitFocus) / peakStrength).coerceIn(
                    0f,
                    1f,
                )
            val firstProgress = words[firstIdx].sweepProgressAt(positionMs)
            val firstLeading =
                if (firstProgress >= 1f) {
                    firstRel
                } else if (firstProgress > 0f) {
                    val wL = minOf(lefts[firstIdx], rights[firstIdx])
                    val wR = maxOf(lefts[firstIdx], rights[firstIdx])
                    val wWidth = (wR - wL).coerceAtLeast(1f)
                    val effF =
                        minOf(featherPx, wWidth * SWEEP_FEATHER_RATIO).coerceAtLeast(minFeatherPx)
                    val bloomF = minOf(effF * 0.65f, outerBlurPx).coerceAtLeast(minFeatherPx)
                    val sFront = lerp(wL, wR + bloomF, firstProgress)
                    firstRel * ((sFront - wL) / bloomF).coerceIn(0f, 1f)
                } else {
                    0f
                }
            addStop(layerLeft, firstLeading)

            var prevLitEndX = layerLeft
            var prevLitEndAlpha = 0f

            for (k in 0 until rowWordCount) {
                val idx = scratch.rowWordIndices[k]
                val wLeft = minOf(lefts[idx], rights[idx])
                val wRight = maxOf(lefts[idx], rights[idx])
                val strength = words[idx].wordGlowAt(positionMs) * exitFocus
                val progress = words[idx].sweepProgressAt(positionMs)
                val rel = (strength / peakStrength).coerceIn(0f, 1f)
                val tailFromPrev =
                    if (prevLitEndAlpha > 0f) {
                        val dist = (wLeft - prevLitEndX).coerceAtLeast(0f)
                        prevLitEndAlpha * (1f - dist / tailPx).coerceIn(0f, 1f)
                    } else {
                        0f
                    }
                val prevTailEndX = (prevLitEndX + tailPx).coerceAtMost(layerRight)

                when {
                    progress <= 0f || strength <= 0.005f -> {
                        if (tailFromPrev > 0f) {
                            addStop(wLeft, tailFromPrev)
                            if (prevTailEndX > wLeft) {
                                addStop(prevTailEndX, 0f)
                            }
                            if (wRight > prevTailEndX) {
                                addStop(wRight, 0f)
                            }
                        } else {
                            if (prevLitEndAlpha > 0f && prevTailEndX < wLeft) {
                                addStop(prevTailEndX, 0f)
                            }
                            addStop(wLeft, 0f)
                            addStop(wRight, 0f)
                        }
                        prevLitEndAlpha = 0f
                    }
                    progress >= 1f -> {
                        addStop(wLeft, maxOf(rel, tailFromPrev))
                        addStop(wRight, rel)
                        prevLitEndX = wRight
                        prevLitEndAlpha = rel
                    }
                    else -> {
                        val wWidth = (wRight - wLeft).coerceAtLeast(1f)
                        val effFeather =
                            minOf(featherPx, wWidth * SWEEP_FEATHER_RATIO)
                                .coerceAtLeast(minFeatherPx)
                        val bloomFeather =
                            minOf(effFeather * 0.65f, outerBlurPx).coerceAtLeast(minFeatherPx)
                        val sweepFront = lerp(wLeft, wRight + bloomFeather, progress)
                        val startFactor = ((sweepFront - wLeft) / bloomFeather).coerceIn(0f, 1f)
                        val gradStart = (sweepFront - bloomFeather).coerceAtLeast(wLeft)
                        // Reaches wLeft at progress = 0 (matching prevTailEndX) and wRight + tailPx
                        // at progress = 1 (matching a finished word's tail), with zero jump.
                        val sweepTailEnd = gradStart + tailPx * startFactor
                        val gradEnd =
                            maxOf(sweepTailEnd, if (prevLitEndAlpha > 0f) prevTailEndX else wLeft)
                                .coerceAtMost(layerRight)
                        addStop(wLeft, maxOf(rel * startFactor, tailFromPrev))
                        if (gradStart > wLeft) {
                            addStop(gradStart, rel)
                        }
                        // Only drop to 0 at gradEnd when the next word isn't already lit.
                        val nextAlreadyLit =
                            k + 1 < rowWordCount &&
                                words[scratch.rowWordIndices[k + 1]].sweepProgressAt(positionMs) >
                                    0f
                        if (!nextAlreadyLit) {
                            addStop(gradEnd, 0f)
                            prevLitEndAlpha = 0f
                        } else {
                            prevLitEndX = gradStart
                            prevLitEndAlpha = rel
                        }
                    }
                }
            }

            val lastIdx = scratch.rowWordIndices[rowWordCount - 1]
            val lastProgress = words[lastIdx].sweepProgressAt(positionMs)
            val lastRel =
                ((words[lastIdx].wordGlowAt(positionMs) * exitFocus) / peakStrength).coerceIn(
                    0f,
                    1f,
                )
            addStop(layerRight, if (lastProgress >= 1f) lastRel else 0f)
        }

        drawIntoCanvas { canvas ->
            canvas.saveLayer(layerBounds, bloomPaints.bloomLayer)
            try {
                val topLeft = Offset(rowOriginX, rowOriginY)
                if (outerAlpha > 0.005f) {
                    drawText(
                        rowLayout,
                        color = outerGlowColor.copy(alpha = outerAlpha * BLOOM_FILL_RATIO),
                        topLeft = topLeft,
                        shadow = outerShadow,
                    )
                }
                if (innerAlpha > 0.005f) {
                    drawText(
                        rowLayout,
                        color = coreGlowColor.copy(alpha = innerAlpha * INNER_BLOOM_FILL_RATIO),
                        topLeft = topLeft,
                        shadow = innerShadow,
                    )
                }
                if (!uniformFullRow && maskStops.size >= 2) {
                    drawRect(
                        brush =
                            Brush.horizontalGradient(
                                *maskStops.toTypedArray(),
                                startX = layerLeft,
                                endX = layerRight,
                            ),
                        topLeft = layerBounds.topLeft,
                        size = layerBounds.size,
                        blendMode = BlendMode.DstIn,
                    )
                }
            } finally {
                canvas.restore()
            }
        }
    }

    // Pass 2: Batched crisp per-word sweep text painted cleanly on top of the optical bloom.
    val settledRiseNorm = WORD_REST_RISE * exitFocus
    val latestRow =
        words.indexOfLast { it.startMs <= positionMs }.let { if (it < 0) -1 else rows[it] }
    for (row in 0 until layout.lineCount) {
        val rowTop = layout.getLineTop(row)
        val rowBottom = layout.getLineBottom(row)
        // Give overhanging diacritics and descenders generous vertical clearance on outer rows.
        val clipTop = if (row == 0) rowTop - risePx * 2f else rowTop
        val clipBottom = if (row == layout.lineCount - 1) rowBottom + risePx * 2f else rowBottom

        var previous = -1
        var batchType = BATCH_NONE
        var batchLeft = 0f
        var batchRight = 0f

        fun flushBatch() {
            when (batchType) {
                BATCH_UNSUNG ->
                    clipRect(batchLeft, clipTop, batchRight, clipBottom) {
                        drawText(layout, color = unsung)
                    }
                BATCH_SETTLED_LIT ->
                    translate(top = -risePx * settledRiseNorm) {
                        clipRect(batchLeft, clipTop, batchRight, clipBottom) {
                            drawText(layout, color = lit)
                        }
                    }
            }
            batchType = BATCH_NONE
        }

        for (i in 0 until count) {
            if (rows[i] != row) continue
            var next = i + 1
            while (next < count && rows[next] != row) next++
            val rawLeft = if (previous < 0) 0f else (rights[previous] + lefts[i]) * 0.5f
            val rawRight = if (next >= count) size.width else (rights[i] + lefts[next]) * 0.5f
            val partLeft = minOf(rawLeft, rawRight)
            val partRight = maxOf(rawLeft, rawRight)
            val progress = words[i].sweepProgressAt(positionMs)
            val riseNorm = words[i].wordRiseAt(positionMs) * exitFocus

            val kind =
                when {
                    progress <= 0f && riseNorm <= 0.001f -> BATCH_UNSUNG
                    progress >= 1f && abs(riseNorm - settledRiseNorm) < 0.005f -> BATCH_SETTLED_LIT
                    else -> BATCH_NONE
                }

            if (kind != BATCH_NONE) {
                val contiguous =
                    batchType == kind && partLeft <= batchRight + 1f && partRight >= batchLeft - 1f
                if (contiguous) {
                    batchLeft = minOf(batchLeft, partLeft)
                    batchRight = maxOf(batchRight, partRight)
                } else {
                    flushBatch()
                    batchType = kind
                    batchLeft = partLeft
                    batchRight = partRight
                }
            } else {
                flushBatch()
                translate(top = -risePx * riseNorm) {
                    clipRect(partLeft, clipTop, partRight, clipBottom) {
                        when {
                            progress <= 0f -> drawText(layout, color = unsung)
                            progress >= 1f -> drawText(layout, color = lit)
                            else -> {
                                val wLeft = minOf(lefts[i], rights[i])
                                val wRight = maxOf(lefts[i], rights[i])
                                val wordWidth = (wRight - wLeft).coerceAtLeast(1f)
                                val effectiveFeather =
                                    minOf(featherPx, wordWidth * SWEEP_FEATHER_RATIO)
                                        .coerceAtLeast(minFeatherPx)
                                // Sweeping up to wordRight + effectiveFeather makes gradStart reach
                                // wordRight smoothly at progress = 1f, eliminating the end-of-word
                                // pop while TileMode.Clamp paints the whole word in a single pass.
                                val sweepFront = lerp(wLeft, wRight + effectiveFeather, progress)
                                drawText(
                                    layout,
                                    brush =
                                        Brush.horizontalGradient(
                                            0f to lit,
                                            1f to unsung,
                                            startX = sweepFront - effectiveFeather,
                                            endX = sweepFront,
                                        ),
                                )
                            }
                        }
                    }
                }
            }
            previous = i
        }
        flushBatch()

        if (previous < 0) {
            clipRect(top = clipTop, bottom = clipBottom) {
                drawText(layout, color = if (row <= latestRow) lit else unsung)
            }
        }
    }
}

/**
 * Reusable [Paint] instances per lyric line so optical bloom compositing allocates zero [Paint]
 * objects during 60–120 fps frames.
 */
private class BloomPaints(dark: Boolean) {
    /**
     * Composites optical bloom via [BlendMode.Screen] on dark backdrops (luminous additive aura
     * with no dark muddy halo) and [BlendMode.SrcOver] on light surfaces (where Screen washes out).
     */
    val bloomLayer = Paint().apply { blendMode = if (dark) BlendMode.Screen else BlendMode.SrcOver }
}

/**
 * Caches expanded bloom bounds and dual-layer [Shadow] objects for line-by-line active lyrics so
 * steady-state frames allocate zero objects.
 */
private class LineBloomCache {
    private var lastW = Float.NaN
    private var lastH = Float.NaN
    private var lastPad = Float.NaN
    private var cachedBounds = Rect.Zero

    private var outerColor = Color.Unspecified
    private var outerAlpha = Float.NaN
    private var outerBlur = Float.NaN
    private var cachedOuterShadow = Shadow.None

    private var innerColor = Color.Unspecified
    private var innerAlpha = Float.NaN
    private var innerBlur = Float.NaN
    private var cachedInnerShadow = Shadow.None

    fun bounds(width: Float, height: Float, pad: Float): Rect {
        if (width != lastW || height != lastH || pad != lastPad) {
            lastW = width
            lastH = height
            lastPad = pad
            cachedBounds = Rect(-pad, -pad, width + pad, height + pad)
        }
        return cachedBounds
    }

    fun outerShadow(color: Color, alpha: Float, blurPx: Float): Shadow {
        if (color != outerColor || alpha != outerAlpha || blurPx != outerBlur) {
            outerColor = color
            outerAlpha = alpha
            outerBlur = blurPx
            cachedOuterShadow = Shadow(color.copy(alpha = alpha), Offset.Zero, blurPx)
        }
        return cachedOuterShadow
    }

    fun innerShadow(color: Color, alpha: Float, blurPx: Float): Shadow {
        if (color != innerColor || alpha != innerAlpha || blurPx != innerBlur) {
            innerColor = color
            innerAlpha = alpha
            innerBlur = blurPx
            cachedInnerShadow = Shadow(color.copy(alpha = alpha), Offset.Zero, blurPx)
        }
        return cachedInnerShadow
    }
}

/**
 * Reusable scratch buffers and shadow/bounds cache for [drawSweep] so hot 120 fps frames avoid
 * repeated array, list, and [Shadow] churn.
 */
private class SweepScratch {
    var rowWordIndices = IntArray(16)
        private set

    val maskStops = ArrayList<Pair<Float, Color>>(32)

    private var boundsL = Float.NaN
    private var boundsT = Float.NaN
    private var boundsR = Float.NaN
    private var boundsB = Float.NaN
    private var cachedBounds = Rect.Zero

    private var outerColor = Color.Unspecified
    private var outerAlpha = Float.NaN
    private var outerBlur = Float.NaN
    private var cachedOuterShadow = Shadow.None

    private var innerColor = Color.Unspecified
    private var innerAlpha = Float.NaN
    private var innerBlur = Float.NaN
    private var cachedInnerShadow = Shadow.None

    fun ensureWordCapacity(required: Int) {
        if (rowWordIndices.size < required) {
            rowWordIndices = rowWordIndices.copyOf(maxOf(required, rowWordIndices.size * 2))
        }
    }

    fun bounds(left: Float, top: Float, right: Float, bottom: Float): Rect {
        if (left != boundsL || top != boundsT || right != boundsR || bottom != boundsB) {
            boundsL = left
            boundsT = top
            boundsR = right
            boundsB = bottom
            cachedBounds = Rect(left, top, right, bottom)
        }
        return cachedBounds
    }

    fun outerShadow(color: Color, alpha: Float, blurPx: Float): Shadow {
        if (color != outerColor || alpha != outerAlpha || blurPx != outerBlur) {
            outerColor = color
            outerAlpha = alpha
            outerBlur = blurPx
            cachedOuterShadow = Shadow(color.copy(alpha = alpha), Offset.Zero, blurPx)
        }
        return cachedOuterShadow
    }

    fun innerShadow(color: Color, alpha: Float, blurPx: Float): Shadow {
        if (color != innerColor || alpha != innerAlpha || blurPx != innerBlur) {
            innerColor = color
            innerAlpha = alpha
            innerBlur = blurPx
            cachedInnerShadow = Shadow(color.copy(alpha = alpha), Offset.Zero, blurPx)
        }
        return cachedInnerShadow
    }
}

/**
 * Pre-splits multi-line wrapped word-by-word lyrics into per-row [TextLayoutResult]s during
 * `onTextLayout` (never inside `drawWithContent`) so each wrapped row can draw unclipped dual-layer
 * optical bloom aligned to exact kerning and baseline coordinates. Single-row lyrics reuse the
 * original [TextLayoutResult] directly with zero extra measurement.
 */
private class LineRowLayouts {
    private var source: TextLayoutResult? = null
    private var rows: Array<TextLayoutResult?> = emptyArray()
    private var rowLefts = FloatArray(0)
    private var rowTops = FloatArray(0)

    fun prepare(layout: TextLayoutResult, style: TextStyle, measurer: TextMeasurer) {
        if (source === layout) return
        source = layout
        val lineCount = layout.lineCount
        if (lineCount <= 1) {
            rows = emptyArray()
            rowLefts = FloatArray(0)
            rowTops = FloatArray(0)
            return
        }
        val text = layout.layoutInput.text.text
        val built = arrayOfNulls<TextLayoutResult>(lineCount)
        val lefts = FloatArray(lineCount)
        val tops = FloatArray(lineCount)
        for (r in 0 until lineCount) {
            val start = layout.getLineStart(r).coerceIn(0, text.length)
            val end = layout.getLineEnd(r, visibleEnd = true).coerceIn(start, text.length)
            if (end <= start) continue
            val rowResult = measurer.measure(text.substring(start, end), style, softWrap = false)
            built[r] = rowResult
            lefts[r] = layout.getLineLeft(r)
            // Align baselines rather than top boxes so custom lineHeight / font padding never
            // shifts the optical bloom vertically relative to the crisp foreground glyphs.
            tops[r] = layout.getLineBaseline(r) - rowResult.firstBaseline
        }
        rows = built
        rowLefts = lefts
        rowTops = tops
    }

    fun layoutFor(layout: TextLayoutResult, row: Int): TextLayoutResult? =
        if (layout.lineCount <= 1) layout else rows.getOrNull(row)

    fun leftFor(layout: TextLayoutResult, row: Int): Float =
        if (layout.lineCount <= 1) 0f else rowLefts.getOrElse(row) { layout.getLineLeft(row) }

    fun topFor(layout: TextLayoutResult, row: Int): Float =
        if (layout.lineCount <= 1) 0f else rowTops.getOrElse(row) { layout.getLineTop(row) }
}

/**
 * Latches the last playback position observed while a word-by-word line was active so departing
 * lines dissolve smoothly from their exact swept state into resting state.
 */
private class ActivePositionLatch {
    var lastPositionMs: Long = 0L
}

/**
 * Where each word of a line is in its layout: its row, and its left and right edges on it. Worked
 * out once per layout, not on each of the frames the line is drawn in.
 */
private class WordPlaces {
    private var measured: TextLayoutResult? = null

    var rows = IntArray(0)
        private set

    var lefts = FloatArray(0)
        private set

    var rights = FloatArray(0)
        private set

    fun measure(layout: TextLayoutResult, words: List<TimedWord>) {
        if (measured === layout && rows.size == words.size) return
        val textLength = layout.layoutInput.text.length
        if (textLength == 0 || words.isEmpty()) {
            rows = IntArray(0)
            lefts = FloatArray(0)
            rights = FloatArray(0)
            measured = layout
            return
        }
        val lastChar = textLength - 1
        val count = words.size
        val rows = IntArray(count)
        val lefts = FloatArray(count)
        val rights = FloatArray(count)
        for (i in 0 until count) {
            val first = words[i].start.coerceIn(0, lastChar)
            val last = (words[i].end - 1).coerceIn(first, lastChar)
            rows[i] = layout.getLineForOffset(first)
            lefts[i] = layout.getBoundingBox(first).left
            rights[i] =
                if (layout.getLineForOffset(last) == rows[i]) layout.getBoundingBox(last).right
                else layout.getLineRight(rows[i])
        }
        this.rows = rows
        this.lefts = lefts
        this.rights = rights
        measured = layout
    }
}

/** Lets what scrolls fade out smoothly at the top and bottom instead of clipping abruptly. */
private fun Modifier.fadingEdges(): Modifier = graphicsLayer {
    compositingStrategy = CompositingStrategy.Offscreen
}
    .drawWithCache {
        val fade =
            Brush.verticalGradient(
                0f to Color.Transparent,
                EDGE_FADE to Color.Black,
                1f - EDGE_FADE to Color.Black,
                1f to Color.Transparent,
            )
        onDrawWithContent {
            drawContent()
            drawRect(fade, blendMode = BlendMode.DstIn)
        }
    }

private val DefaultTextScale = { 1f }

private const val WAVE_BUFFER_ITEMS = 3
private const val MAX_WAVE_BUFFER_ITEMS = 10
private const val MIN_AVG_ITEM_PX = 32f
private const val DEFAULT_AVG_ITEM_PX = 64f

/** How far down the pane the line being sung rests. */
private const val RESTING_FRACTION = 0.28f

/** How long after the user lets go of the list it follows the song again. */
private const val RESUME_FOLLOWING_MS = 4_000L

/** Maximum fraction of viewport height scrolled via the staggered wave before falling back. */
private const val MAX_WAVE_JUMP_FRACTION = 0.9f

/** Threshold below which a settling line hands rendering cleanly back to resting [Text]. */
private const val FOCUS_EPSILON = 0.001f

/** Active lyric font sizes; inactive lines scale down from these so line wrapping stays stable. */
private val COMPACT_ACTIVE_SIZE = 28.sp
private val STANDARD_ACTIVE_SIZE = 32.sp
private val IMMERSIVE_ACTIVE_SIZE = 37.sp

/** Out-of-focus lines step back in scale; pressed lines dip gently for tactile feedback. */
private const val COMPACT_REST_SCALE = 0.80f
private const val STANDARD_REST_SCALE = 0.78f
private const val IMMERSIVE_REST_SCALE = 0.77f
private const val PRESSED_LINE_SCALE = 0.97f

/** The part of the line in focus that has not been sung yet. */
private const val WAITING_ALPHA = 0.38f

private const val DARK_OUTER_LINE_GLOW_ALPHA = 0.56f
private const val LIGHT_OUTER_LINE_GLOW_ALPHA = 0.24f
private const val DARK_INNER_LINE_GLOW_ALPHA = 0.42f
private const val LIGHT_INNER_LINE_GLOW_ALPHA = 0.18f

private const val DARK_OUTER_WORD_GLOW_ALPHA = 0.72f
private const val LIGHT_OUTER_WORD_GLOW_ALPHA = 0.30f
private const val DARK_INNER_WORD_GLOW_ALPHA = 0.52f
private const val LIGHT_INNER_WORD_GLOW_ALPHA = 0.22f

private const val BLOOM_FILL_RATIO = 0.20f
private const val INNER_BLOOM_FILL_RATIO = 0.28f
private const val BLOOM_BOUNDS_PAD_MULTIPLIER = 1.25f
private const val SWEEP_FEATHER_RATIO = 0.65f

private const val BATCH_NONE = 0
private const val BATCH_UNSUNG = 1
private const val BATCH_SETTLED_LIT = 2

/** How much of the pane, at its top and bottom, fades out and softly defocuses over. */
private const val EDGE_FADE = 0.14f

private const val PILL_FROST_OPACITY = 0.64f
private const val INTERLUDE_DOT_COUNT = 3
private const val INTERLUDE_BREATH_MS = 2_600L
private const val INTERLUDE_ENTER_SCALE = 0.68f
private const val INTERLUDE_HALO_RADIUS_MULTIPLIER = 2.6f
private const val DARK_INTERLUDE_HALO_ALPHA = 0.52f
private const val LIGHT_INTERLUDE_HALO_ALPHA = 0.22f

private val InterludeSlotHeight = 36.dp
private val OuterLineGlowBlur = 18.dp
private val InnerLineGlowBlur = 5.dp
private val OuterWordGlowBlur = 18.dp
private val InnerWordGlowBlur = 5.dp
private val WordRise = 2.5.dp
private val SweepFeather = 28.dp
private val MinSweepFeather = 8.dp
