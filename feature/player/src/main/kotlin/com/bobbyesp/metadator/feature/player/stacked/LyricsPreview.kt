/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.feature.player.stacked

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterExitState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.isSpecified
import androidx.compose.ui.unit.sp
import com.bobbyesp.metadator.core.designsystem.blur.dissolved
import com.bobbyesp.metadator.core.designsystem.blur.withRoom
import com.bobbyesp.metadator.core.designsystem.component.RolledIn
import com.bobbyesp.metadator.core.designsystem.theme.Spacing
import com.bobbyesp.metadator.core.designsystem.theme.resizedTo
import com.bobbyesp.metadator.core.domain.lyrics.TrackLyrics
import com.bobbyesp.metadator.feature.player.R
import com.bobbyesp.metadator.feature.player.lyrics.InterludeDots
import com.bobbyesp.metadator.feature.player.lyrics.LyricLine
import com.bobbyesp.metadator.feature.player.lyrics.LyricsFrame
import com.bobbyesp.metadator.feature.player.lyrics.LyricsStyle
import com.bobbyesp.metadator.feature.player.lyrics.following.PlaybackClock
import com.bobbyesp.metadator.feature.player.lyrics.motion.LyricSlot
import com.bobbyesp.metadator.feature.player.lyrics.motion.activeSlotIndexAt
import com.bobbyesp.metadator.feature.player.lyrics.motion.buildLyricsTimeline
import com.bobbyesp.metadator.feature.player.lyrics.rememberHasSyncedLines
import com.bobbyesp.metadator.feature.player.lyrics.render.GlowReach
import com.bobbyesp.metadator.feature.player.lyrics.render.rememberLyricsPalette
import com.bobbyesp.metadator.feature.player.lyrics.syncedLines
import com.bobbyesp.metadator.lyrics.api.TimedLine

/**
 * The preview's place under the song's name, which only a song with synced lyrics has. While the
 * next song's lyrics are read it stays as it was, empty, so that between two songs with them
 * nothing under it moves; otherwise it opens or closes once it is known which the next one is.
 *
 * @param clock null for a song without synced lyrics
 */
@Composable
internal fun LyricsPreviewSlot(
    lyrics: TrackLyrics?,
    clock: PlaybackClock?,
    onOpen: () -> Unit,
    held: String?,
    slotModifier: @Composable (slot: LyricSlot, shown: Boolean) -> Modifier,
    modifier: Modifier = Modifier,
) {
    val motion = MaterialTheme.motionScheme
    // Retain the previous clock while the preview animates out.
    var lastClock by remember { mutableStateOf(clock) }
    SideEffect { if (clock != null) lastClock = clock }
    val shownClock = clock ?: lastClock
    AnimatedVisibility(
        visible = rememberHasSyncedLines(lyrics),
        // Do not clip the expand/shrink transition because a lyric line's glow extends past its
        // bounds.
        enter = expandVertically(motion.defaultSpatialSpec(), clip = false),
        exit = shrinkVertically(motion.defaultSpatialSpec(), clip = false),
    ) {
        // Drive alpha through `dissolved` with extra room instead of a transition fade, whose layer
        // would clip the glow.
        val presence =
            transition.animateFloat(
                transitionSpec = {
                    if (targetState == EnterExitState.Visible) motion.slowEffectsSpec()
                    else motion.fastEffectsSpec()
                },
                label = "PreviewPresence",
            ) {
                if (it == EnterExitState.Visible) 1f else 0f
            }
        if (shownClock != null) {
            LyricsPreview(
                lines = lyrics.syncedLines?.lines.orEmpty(),
                clock = shownClock,
                onOpen = onOpen,
                modifier = modifier.withRoom({ GlowReach }) { dissolved { presence.value } },
                held = held,
                slotModifier = slotModifier,
            )
        }
    }
}

/**
 * The line being sung, under the song's name, drawn as the lyrics draw it. A new line rolls in as
 * the last one leaves; before the first, the first waits out of focus. Tapping it opens the lyrics,
 * which the arrow at its end says.
 *
 * It always takes two rows, and a longer line is drawn smaller to fit, so that the controls under
 * it never move as the song goes on.
 *
 * @param held the key of a line to keep showing, whatever is sung meanwhile
 * @param slotModifier for each line drawn, given whether it is the one shown rather than one
 *   leaving, which is how it is tied to the same line in the list
 */
@Composable
internal fun LyricsPreview(
    lines: List<TimedLine>,
    clock: PlaybackClock,
    onOpen: () -> Unit,
    modifier: Modifier = Modifier,
    held: String? = null,
    slotModifier: @Composable (slot: LyricSlot, shown: Boolean) -> Modifier = { _, _ -> Modifier },
) {
    val slots = remember(lines) { buildLyricsTimeline(lines) }
    val activeIndex by
        remember(slots, clock) { derivedStateOf { slots.activeSlotIndexAt(clock.positionMs) } }
    val palette = rememberLyricsPalette()
    val style = previewStyle()
    val measurer = rememberTextMeasurer()
    val frame =
        remember(clock, palette, style, measurer) { LyricsFrame(clock, palette, style, measurer) }
    val height = twoRows(style.text.lineHeight.takeIf { it.isSpecified } ?: style.text.fontSize)
    val shown =
        held?.let { key -> slots.firstOrNull { it.key == key } }
            ?: slots.getOrNull(activeIndex.coerceAtLeast(0))

    Row(
        modifier
            .fillMaxWidth()
            .bleed(Spacing.large)
            .height(height)
            .clickable(
                interactionSource = null,
                indication = null,
                onClickLabel = stringResource(R.string.lyrics),
                role = Role.Button,
                onClick = onOpen,
            ),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Spacing.small),
    ) {
        RolledIn(target = shown, modifier = Modifier.weight(1f), room = GlowReach) { slot ->
            val active = activeIndex >= 0
            // An outgoing line from the previous track is no longer present in `slots`.
            val index = slots.indexOf(slot).coerceAtLeast(0)
            Box(Modifier.fitHeight(height).then(slotModifier(slot, slot.key == shown?.key))) {
                when (slot) {
                    is LyricSlot.Line ->
                        LyricLine(
                            index = index,
                            line = slot.line,
                            active = active,
                            signedDistance = if (active) 0 else 1,
                            following = true,
                            frame = frame,
                            allowClick = false,
                            onClick = {},
                        )
                    is LyricSlot.Interlude ->
                        InterludeDots(
                            index = index,
                            startMs = slot.startMs,
                            endMs = slot.endMs,
                            active = active,
                            frame = frame,
                            large = false,
                        )
                }
            }
        }
        Icon(
            Icons.AutoMirrored.Rounded.KeyboardArrowRight,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = CHEVRON_ALPHA),
            modifier = Modifier.padding(end = Spacing.large).size(ChevronSize),
        )
    }
}

/** Smaller than the lyrics themselves, so that the line reads as part of the song's name block. */
@Composable
private fun previewStyle(): LyricsStyle {
    val typography = MaterialTheme.typography
    return remember(typography) {
        LyricsStyle(
            text = typography.titleLargeEmphasized.resizedTo(20.sp),
            spacing = Spacing.extraSmall,
            restScale = 0.80f,
        )
    }
}

@Composable
private fun twoRows(rowHeight: TextUnit): Dp =
    with(LocalDensity.current) { rowHeight.toDp() * 2 + Spacing.small }

/**
 * As wide again as [amount] on either side, so that the line's text, which a line keeps that much
 * room around for its glow, starts where the song's name does.
 */
private fun Modifier.bleed(amount: Dp): Modifier = layout { measurable, constraints ->
    val extra = amount.roundToPx() * 2
    val placeable =
        measurable.measure(
            constraints.copy(
                minWidth = constraints.minWidth + extra,
                maxWidth = constraints.maxWidth + extra,
            )
        )
    layout(placeable.width - extra, placeable.height) { placeable.placeRelative(-extra / 2, 0) }
}

private val ChevronSize = 20.dp
private const val CHEVRON_ALPHA = 0.6f

/** Draws what is taller than [max] smaller, from its start, rather than cutting it. */
private fun Modifier.fitHeight(max: Dp): Modifier = layout { measurable, constraints ->
    val maxPx = max.roundToPx()
    val placeable =
        measurable.measure(constraints.copy(minHeight = 0, maxHeight = Constraints.Infinity))
    val scale = if (placeable.height > maxPx) maxPx.toFloat() / placeable.height else 1f
    val origin = TransformOrigin(if (layoutDirection == LayoutDirection.Rtl) 1f else 0f, 0.5f)
    layout(placeable.width, minOf(placeable.height, maxPx)) {
        if (scale == 1f) {
            placeable.placeRelative(0, 0)
        } else {
            placeable.placeRelativeWithLayer(0, (maxPx - placeable.height) / 2) {
                scaleX = scale
                scaleY = scale
                transformOrigin = origin
            }
        }
    }
}
