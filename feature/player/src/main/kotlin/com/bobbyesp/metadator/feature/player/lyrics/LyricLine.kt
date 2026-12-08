/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.feature.player.lyrics

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.computedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import com.bobbyesp.metadator.core.designsystem.blur.outOfFocus
import com.bobbyesp.metadator.core.designsystem.blur.withRoom
import com.bobbyesp.metadator.core.designsystem.theme.Spacing
import com.bobbyesp.metadator.feature.player.lyrics.motion.EDGE_OPTICAL_BLUR_DP
import com.bobbyesp.metadator.feature.player.lyrics.motion.LyricFocusEnterSpring
import com.bobbyesp.metadator.feature.player.lyrics.motion.LyricFocusExitSpring
import com.bobbyesp.metadator.feature.player.lyrics.motion.MAX_LYRIC_BLUR_DP
import com.bobbyesp.metadator.feature.player.lyrics.motion.lyricBlurDp
import com.bobbyesp.metadator.feature.player.lyrics.motion.lyricRestAlpha
import com.bobbyesp.metadator.feature.player.lyrics.motion.smoothBlurDp
import com.bobbyesp.metadator.feature.player.lyrics.render.BloomPaints
import com.bobbyesp.metadator.feature.player.lyrics.render.GlowReach
import com.bobbyesp.metadator.feature.player.lyrics.render.LineBloomCache
import com.bobbyesp.metadator.feature.player.lyrics.render.SweepScratch
import com.bobbyesp.metadator.feature.player.lyrics.render.drawLineBloom
import com.bobbyesp.metadator.feature.player.lyrics.render.drawSweep
import com.bobbyesp.metadator.lyrics.api.TimedLine

/**
 * One synced line. Being sung, it comes forward with a small bump and lights up, word by word where
 * its words are timed. Leaving, it steps back without a bounce and fades from where the voice left
 * it. The others are smaller, fainter and out of focus by how far they are from it, and sharp while
 * the user scrolls.
 *
 * @param signedDistance how many rows it is below the line being sung, negative above it
 * @param following whether the list follows the song, rather than the user's finger
 */
@Composable
internal fun LyricLine(
    index: Int,
    line: TimedLine,
    active: Boolean,
    signedDistance: Int,
    following: Boolean,
    frame: LyricsFrame,
    allowClick: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val motion = MaterialTheme.motionScheme
    val palette = frame.palette
    val style = frame.style
    val isWordByWord = line.words.isNotEmpty()
    val focus =
        animateFloatAsState(
            targetValue = if (active) 1f else 0f,
            animationSpec = if (active) LyricFocusEnterSpring else LyricFocusExitSpring,
            label = "LyricFocus",
        )
    // A line timed by word goes straight to how unsung words look, without passing through fully
    // opaque on the way, which would flash.
    val restAlpha =
        animateFloatAsState(
            targetValue =
                if (active && isWordByWord) WAITING_ALPHA
                else lyricRestAlpha(signedDistance, following),
            animationSpec = motion.defaultEffectsSpec(),
            label = "LyricAlpha",
        )
    val blurDp =
        animateFloatAsState(
            targetValue = lyricBlurDp(signedDistance, following),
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
    val paints = remember(palette.dark) { BloomPaints(palette.dark) }
    val lineBloom = remember(line) { LineBloomCache() }
    val sweep = remember(line) { SweepScratch() }
    val latch = remember(line) { PositionLatch() }

    // Exactly zero once the line is sharp, which is what takes the blur layer away.
    val blurRadius =
        remember(blurDp, frame, index, signedDistance, following) {
            {
                val base = blurDp.value
                if ((signedDistance == 0 || !following) && smoothBlurDp(base) <= 0f) {
                    0.dp
                } else {
                    val edgeBlur =
                        if (following && signedDistance != 0) {
                            frame.edgeFactor(index) * EDGE_OPTICAL_BLUR_DP
                        } else {
                            0f
                        }
                    smoothBlurDp((base + edgeBlur).coerceAtMost(MAX_LYRIC_BLUR_DP)).dp
                }
            }
        }

    // The blur's layer is the size of the text, and a line arriving or leaving glows while blurred.
    val glowing =
        remember(focus, active) { computedStateOf { active || focus.value > FOCUS_EPSILON } }
    val glowRoom = remember(glowing) { { if (glowing.value) GlowReach else 0.dp } }

    Text(
        line.text,
        style = style.text,
        color = palette.text,
        onTextLayout = { measured ->
            layout = measured
            if (isWordByWord) {
                sweep.places.measure(measured, line.words)
                sweep.rowLayouts.prepare(measured, style.text, frame.measurer)
            }
        },
        modifier =
            modifier
                .fillMaxWidth()
                // The line growing and the song jumping to it are the response; a ripple is not.
                .clickable(
                    enabled = allowClick,
                    interactionSource = interactions,
                    indication = null,
                    onClick = onClick,
                )
                // Padded before it is scaled, so it scales from the text's own leading edge and
                // does not move sideways as it grows.
                .padding(horizontal = Spacing.large, vertical = Spacing.small)
                .graphicsLayer {
                    val rawFocus = focus.value
                    // Kept opaque while it glows, since a layer's alpha would dim the glow twice
                    // and cut it at the layer's edge.
                    alpha = if (active || rawFocus > FOCUS_EPSILON) 1f else restAlpha.value
                    val scale =
                        lerp(style.restScale, 1f, rawFocus.coerceIn(0f, 1.03f)) *
                            frame.textScale() *
                            pressScale.value
                    scaleX = scale
                    scaleY = scale
                    translationY = frame.waveOffset(index)
                    transformOrigin = TransformOrigin(0f, 0.5f)
                }
                .withRoom(glowRoom) { outOfFocus(bounded = false, radius = blurRadius) }
                .drawWithContent {
                    val measured = layout
                    val f = focus.value.coerceIn(0f, 1f)
                    if (active) latch.positionMs = frame.clock.positionMs
                    when {
                        measured == null || (!active && f <= FOCUS_EPSILON) -> drawContent()
                        isWordByWord -> {
                            val rest =
                                palette.text.copy(alpha = palette.text.alpha * restAlpha.value)
                            drawSweep(
                                layout = measured,
                                words = line.words,
                                paints = paints,
                                scratch = sweep,
                                positionMs =
                                    if (active) frame.clock.positionMs else latch.positionMs,
                                exitFocus = if (active) 1f else f,
                                unsungAlpha = restAlpha.value,
                                lit = if (active) palette.lit else lerp(rest, palette.lit, f),
                                palette = palette,
                            )
                        }
                        else ->
                            drawLineBloom(
                                layout = measured,
                                paints = paints,
                                cache = lineBloom,
                                focus = f,
                                restAlpha = restAlpha.value,
                                palette = palette,
                            )
                    }
                },
    )
}

/** Where the song was the last time this line was drawn being sung. */
private class PositionLatch {
    var positionMs: Long = 0L
}

/** Below this a line leaving is at rest, and drawn as plain text again. */
private const val FOCUS_EPSILON = 0.001f

private const val PRESSED_LINE_SCALE = 0.97f

/** How opaque the part of the line being sung that has not been sung yet is. */
private const val WAITING_ALPHA = 0.38f
