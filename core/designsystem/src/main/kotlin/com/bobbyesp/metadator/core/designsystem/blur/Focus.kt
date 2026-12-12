/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.core.designsystem.blur

import androidx.compose.runtime.Composable
import androidx.compose.runtime.computedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.BlurredEdgeTreatment
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.blur.BlurRadiusSpec
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.offset
import kotlin.math.roundToInt

/*
 * Non-surface blur modifiers for dimming screens behind overlays and dissolving content during
 * surface transitions. Every modifier follows LocalBlurLevel automatically and reads animated
 * values during the draw phase.
 */

/**
 * Screen-wide blur source recorded by the app shell for elements floating above the entire screen,
 * such as popup menus and the player bar. Individual screens should never provide this.
 *
 * Null when nothing is recorded (previews, the player, or separate windows), causing menus to fall
 * back to Material's container and shadow. Never use this to frost elements drawn inside the screen
 * itself because it would create a self-blur cycle; use a screen-local [BlurSource] instead.
 */
val LocalBackdropSource = staticCompositionLocalOf<BlurSource?> { null }

/**
 * Blurs and dims this content with [scrim] in step with [fraction], from 0 (untouched) to 1, as an
 * overlay opens over it. Below [BlurLevel.Full] it omits the blur and uses a stronger scrim.
 *
 * @param fraction Overlay progress read during the draw phase so gestures drive it without
 *   recomposing.
 */
@Composable
fun Modifier.outOfFocus(fraction: () -> Float, scrim: Color): Modifier {
    val scrimOpacity =
        if (LocalBlurLevel.current == BlurLevel.Full) BlurDefaults.BlurredScrimOpacity
        else BlurDefaults.SharpScrimOpacity
    return outOfFocus { BlurDefaults.BehindOverlayRadius * fraction().coerceIn(0f, 1f) }
        .drawWithContent {
            drawContent()
            val dim = fraction().coerceIn(0f, 1f) * scrimOpacity
            if (dim > 0f) drawRect(scrim, alpha = dim)
        }
}

/**
 * Fades and blurs this content in step with [presence], from 0 (hidden and blurred) to 1 (opaque
 * and sharp). Useful for elements unique to one side of a surface transition where a plain fade
 * would look translucent over the remaining content. Falls back to a plain fade when blur is
 * unavailable.
 *
 * Uses `Modifier.blur` instead of Haze so it can run during shared-element transitions while shared
 * elements stay sharp in the transition overlay.
 *
 * @param presence Visibility progress read during the draw phase so gestures drive it without
 *   recomposing.
 */
@Composable
fun Modifier.dissolved(presence: () -> Float): Modifier {
    // Detach the RenderEffect blur when completely hidden (alpha == 0) as well as when settled
    // (alpha == 1), avoiding offscreen blur passes on invisible layers during sheet drags.
    val absence =
        remember(presence) {
            {
                val p = presence().coerceIn(0f, 1f)
                if (p <= 0f || p >= 1f) 0f else 1f - p
            }
        }
    return defocused(absence).graphicsLayer { alpha = presence().coerceIn(0f, 1f) }
}

/**
 * Blurs this content by [amount], from 0 (sharp) to 1, while keeping it fully opaque. Intended for
 * content being replaced that must not become see-through during the transition. No-op below
 * [BlurLevel.Full].
 *
 * @param amount Blur intensity read during the draw phase so animations do not recompose.
 * @param bounded Whether the blur clips to the element's bounds (`true` for rectangular content
 *   such as images; `false` for non-rectangular shapes like pills or text so corners do not clip).
 */
@Composable
fun Modifier.defocused(amount: () -> Float, bounded: Boolean = false): Modifier {
    if (LocalBlurLevel.current != BlurLevel.Full) return this

    val blurring by remember(amount) { computedStateOf { amount() > 0f } }
    if (!blurring) return this
    return blur {
        val raw = BlurDefaults.DissolveRadius.value * amount().coerceIn(0f, 1f)
        val stepped = ((raw * 2f).roundToInt() / 2f).dp
        blurRadiusSpec = BlurRadiusSpec.uniform(stepped)
        edgeTreatment =
            if (bounded) BlurredEdgeTreatment.Rectangle else BlurredEdgeTreatment.Unbounded
    }
}

/**
 * Expands the layer bounds available to [effect] by [room] on every side without changing this
 * element's layout size or position. Prevents blurs, fades, or glows from clipping at the element's
 * own layer bounds.
 *
 * @param room Extra padding read during layout so the larger layer is only requested when needed.
 */
@Composable
fun Modifier.withRoom(room: () -> Dp, effect: @Composable Modifier.() -> Modifier): Modifier =
    layout { measurable, constraints ->
        val px = room().roundToPx()
        val placeable = measurable.measure(constraints.offset(2 * px, 2 * px))
        layout(
            (placeable.width - 2 * px).coerceAtLeast(0),
            (placeable.height - 2 * px).coerceAtLeast(0),
        ) {
            placeable.place(-px, -px)
        }
    }
    .effect()
    .layout { measurable, constraints ->
        val px = room().roundToPx()
        val placeable = measurable.measure(constraints.offset(-2 * px, -2 * px))
        layout(placeable.width + 2 * px, placeable.height + 2 * px) { placeable.place(px, px) }
    }
