/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.core.designsystem.blur

import android.os.Build
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.bobbyesp.metadator.core.designsystem.blur.BlurDefaults.HaloDropFraction

/**
 * Blur tokens and defaults that replace elevation shadows where surfaces float over moving content.
 * Frosting what lies behind a surface separates layers without darkening them and keeps underlying
 * colors visible while preserving the surface's Material color role.
 *
 * Three modifiers cover the app's blur roles:
 * - **Frosted surfaces** ([frosted]) for bars, search fields, and menus over content recorded with
 *   [blurSource].
 * - **Halos** ([blurHalo]) for softening content around a floating element instead of casting a
 *   dark shadow.
 * - **Out-of-focus content** ([outOfFocus]) for the screen behind a sheet or dialog.
 *
 * Every modifier adapts automatically to the current [BlurLevel].
 */
object BlurDefaults {

    /**
     * Blur radius behind a frosted surface, strong enough to make underlying text unreadable
     * without turning its colors to mud.
     */
    val SurfaceRadius: Dp = 24.dp

    /**
     * Blur radius for the screen behind a sheet or dialog, keeping the underlying context
     * recognizable.
     */
    val BehindOverlayRadius: Dp = 12.dp

    /**
     * Distance a [blurHalo] extends past its element. Wider than the shadow it replaces because
     * blur only shows over visual detail and needs extra room to read clearly.
     */
    val HaloSpread: Dp = 32.dp

    /**
     * Halo spread for menus, wider than [HaloSpread] because a menu overlaps more content and
     * relies solely on the halo for separation.
     */
    val MenuHaloSpread: Dp = 36.dp

    /**
     * Maximum blur radius for [dissolved] content, leaving shapes recognizable as they sharpen into
     * place.
     */
    val DissolveRadius: Dp = 12.dp

    /**
     * Scrim opacities for out-of-focus content. A light scrim suffices when blur is active; without
     * blur, Material's darker scrim provides the separation.
     */
    internal const val BlurredScrimOpacity = 0.16f
    internal const val SharpScrimOpacity = 0.48f

    /**
     * Maximum blur radius at a halo's inner edge, easing to zero across its spread. Softens nearby
     * content without smearing it so the halo reads as depth rather than a heavy effect.
     */
    val HaloRadius: Dp = 12.dp

    /**
     * Extra downward reach of a halo as a fraction of its spread, matching Material's downward
     * key-light shadow direction.
     */
    private const val HaloDropFraction = 0.25f

    /** Extra margin past spread + drop so Haze's downsampled blur never clips non-zero pixels. */
    private val HaloEdgePadding: Dp = 8.dp

    /** Vertical downward offset applied to a halo of [spread]; see [HaloDropFraction]. */
    fun haloDrop(spread: Dp): Dp = spread * HaloDropFraction

    /** Total margin required on each side for a halo of [spread]. */
    fun haloMargin(spread: Dp = HaloSpread): Dp = spread + haloDrop(spread) + HaloEdgePadding

    /**
     * Whether [blurHalo] can render on this device. Requires [BlurLevel.Full] and Android 13+,
     * where Haze supports variable-radius blur; elsewhere, elements keep their elevation shadows.
     */
    val isHaloAvailable: Boolean
        @Composable
        @ReadOnlyComposable
        get() =
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                LocalBlurLevel.current == BlurLevel.Full

    /**
     * Subtle surface-color tint blended over the halo so floating elements retain a faint rim even
     * over flat backgrounds where blur alone has no effect. Kept low so it does not read as a hard
     * band.
     */
    internal const val HaloVeilOpacity = 0.18f

    /**
     * Subtle grain for halos to prevent color banding across a narrower blur, like [NoiseFactor].
     */
    internal const val HaloNoiseFactor = 0.04f

    /**
     * Container tint opacities over a frosted blur, tuned to preserve foreground contrast over any
     * scrolling content. Dark containers need higher opacity because light content bleeds through
     * more strongly.
     */
    internal const val LightContainerOpacity = 0.76f
    internal const val DarkContainerOpacity = 0.82f

    /**
     * Near-opaque container opacity used for frosted surfaces when blur is disabled, blocking
     * underlying text while preserving the surface's visual identity.
     */
    internal const val FallbackOpacity = 0.96f

    /**
     * Subtle grain that prevents banding when blurring flat colors. Lower than Haze's default
     * because Material surfaces are flat and higher values look textured.
     */
    internal const val NoiseFactor = 0.06f
}
