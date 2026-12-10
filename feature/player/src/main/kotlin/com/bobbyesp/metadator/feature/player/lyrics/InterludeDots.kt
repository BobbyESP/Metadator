/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.feature.player.lyrics

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import com.bobbyesp.metadator.core.designsystem.theme.Spacing
import com.bobbyesp.metadator.feature.player.lyrics.motion.LyricFocusEnterSpring
import com.bobbyesp.metadator.feature.player.lyrics.motion.LyricFocusExitSpring
import kotlin.math.PI
import kotlin.math.sin

/**
 * Three dots for an intro or an instrumental break. At rest they are a gap between verses; while
 * the break plays they grow in, fill one after the other as it goes, and breathe with a soft glow
 * like the line being sung.
 *
 * @param large whether the lyrics fill the screen, where the dots are a little larger
 */
@Composable
internal fun InterludeDots(
    index: Int,
    startMs: Long,
    endMs: Long,
    active: Boolean,
    frame: LyricsFrame,
    large: Boolean,
    modifier: Modifier = Modifier,
) {
    val presenceAlpha =
        animateFloatAsState(
            targetValue = if (active) 1f else 0f,
            animationSpec = MaterialTheme.motionScheme.defaultEffectsSpec(),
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
    val palette = frame.palette
    val clock = frame.clock

    Box(
        modifier
            .fillMaxWidth()
            .height(InterludeSlotHeight)
            .graphicsLayer { translationY = frame.waveOffset(index) }
            .padding(horizontal = Spacing.large)
            .drawWithCache {
                val radiusPx = baseRadius.toPx()
                val stepPx = radiusPx * 2f + dotGap.toPx()
                val haloRadiusPx = radiusPx * HALO_RADIUS_MULTIPLIER
                val haloPeak = if (palette.dark) DARK_HALO_ALPHA else LIGHT_HALO_ALPHA
                val haloBlend = if (palette.dark) BlendMode.Screen else BlendMode.SrcOver
                // Build the halo brush once at the origin and translate per dot so breathing
                // allocates nothing.
                val haloBrush =
                    Brush.radialGradient(
                        0f to palette.outerGlow.copy(alpha = haloPeak),
                        0.42f to palette.outerGlow.copy(alpha = haloPeak * 0.36f),
                        1f to Color.Transparent,
                        center = Offset.Zero,
                        radius = haloRadiusPx,
                    )
                onDrawBehind {
                    val alphaP = presenceAlpha.value.coerceIn(0f, 1f)
                    if (alphaP <= 0.005f) return@onDrawBehind
                    val scaleP = lerp(ENTER_SCALE, 1f, presenceScale.value)
                    val duration = (endMs - startMs).coerceAtLeast(1L).toFloat()
                    val progress = ((clock.positionMs - startMs) / duration).coerceIn(0f, 1f)
                    val breathPhase = (clock.positionMs % BREATH_MS) / BREATH_MS.toFloat()
                    val cy = size.height * 0.5f

                    for (dot in 0 until DOT_COUNT) {
                        val slotStart = dot / DOT_COUNT.toFloat()
                        val slotEnd = (dot + 1) / DOT_COUNT.toFloat()
                        val dotFill =
                            ((progress - slotStart) / (slotEnd - slotStart)).coerceIn(0f, 1f)
                        val breath =
                            sin((breathPhase - dot * 0.16f) * 2.0 * PI).toFloat() * 0.5f + 0.5f
                        val dotScale =
                            lerp(0.78f, 1.08f, dotFill) * lerp(0.92f, 1.05f, breath) * scaleP
                        val dotAlpha = lerp(0.28f, 0.96f, dotFill) * alphaP
                        val haloAlpha =
                            lerp(0.18f, 1f, dotFill) * lerp(0.82f, 1.12f, breath) * alphaP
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
                            color = palette.lit.copy(alpha = dotAlpha),
                            radius = radiusPx * dotScale,
                            center = Offset(cx, cy),
                        )
                    }
                }
            }
    )
}

private const val DOT_COUNT = 3
private const val BREATH_MS = 2_600L
private const val ENTER_SCALE = 0.68f
private const val HALO_RADIUS_MULTIPLIER = 2.6f
private const val DARK_HALO_ALPHA = 0.52f
private const val LIGHT_HALO_ALPHA = 0.22f

private val InterludeSlotHeight = 36.dp
