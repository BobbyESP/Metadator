/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.feature.player.sheet

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.computedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import com.bobbyesp.metadator.core.designsystem.blur.BlurDefaults
import com.bobbyesp.metadator.core.designsystem.blur.BlurSource
import com.bobbyesp.metadator.core.designsystem.blur.blurHalo
import com.bobbyesp.metadator.core.designsystem.theme.Spacing

/**
 * The bar rests at the bottom, clear of the navigation bar, as wide as the window up to
 * [BarMaxWidth]. The bar and its halo both take this place, so they cannot disagree on it.
 */
internal fun Modifier.barPlace(): Modifier =
    navigationBarsPadding()
        .padding(bottom = Spacing.medium)
        .widthIn(max = BarMaxWidth)
        .fillMaxWidth()
        .padding(horizontal = Spacing.medium)

private val BarShape = RoundedCornerShape(BarCorner)

/**
 * Lifts the bar off what is behind it by taking that out of focus around it. It is a sibling behind
 * the sheet, not part of the bar, for two reasons:
 * - Haze lays its effect out against the window. Inside the bar it would be moved and kept alive by
 *   the shared element transition, which draws the bar in an overlay and keeps it around as it
 *   leaves, so a halo there could be left behind or drawn twice when the sheet is let go halfway
 *   and turned back.
 * - It follows the bar's place, not the bar, so it takes no part in the bar's enter and exit
 *   animations, which would scale, slide and clip it. Its strength is animated instead.
 *
 * It shows only while the bar is at rest and fades as soon as the sheet moves.
 *
 * @param barHeight the bar's height at rest, in pixels, or 0 while it has not been laid out
 * @param backdrop what is recorded of the screens under the player; without it there is no halo
 */
@Composable
internal fun BarHalo(
    sheet: PlayerSheetState,
    available: Boolean,
    backdrop: BlurSource?,
    barHeight: Int,
    modifier: Modifier = Modifier,
) {
    if (backdrop == null || !BlurDefaults.isHaloAvailable) return

    val wanted by rememberUpdatedState(available && barHeight > 0)
    val atRest by remember(sheet) { computedStateOf { sheet.fraction == 0f } }
    val active = wanted && atRest
    val strength =
        animateFloatAsState(
            targetValue = if (active) 1f else 0f,
            animationSpec =
                if (active) MaterialTheme.motionScheme.defaultEffectsSpec()
                else MaterialTheme.motionScheme.fastEffectsSpec(),
            label = "BarHalo",
        )
    // Detach the halo as soon as it fades out on drag/expansion so the shell BlurSource stops
    // recording the screen behind the player.
    val drawn by remember(active) { computedStateOf { active || strength.value > 0f } }
    if (!drawn) return

    val height = with(LocalDensity.current) { barHeight.toDp() }
    Box(
        modifier
            .barPlace()
            .height(height)
            .blurHalo(source = backdrop, shape = BarShape, strength = { strength.value })
    )
}
