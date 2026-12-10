/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.core.designsystem.theme

import android.content.Context
import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialExpressiveTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MotionScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import com.bobbyesp.metadator.core.designsystem.blur.BlurLevel
import com.bobbyesp.metadator.core.designsystem.blur.ProvideBlurLevel
import com.bobbyesp.metadator.core.designsystem.blur.rememberBlurLevel
import com.bobbyesp.metadator.core.model.BlurPreference
import com.bobbyesp.metadator.core.model.PaletteStyle
import com.bobbyesp.metadator.core.model.ThemeMode
import com.bobbyesp.metadator.core.model.UserSettings
import com.materialkolor.PaletteStyle as KolorPaletteStyle
import com.materialkolor.blend.Blend
import com.materialkolor.dynamicColorScheme
import com.materialkolor.dynamiccolor.ColorSpec
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Whether the theme currently shown is dark, for screens that draw their own surfaces. It follows
 * the color scheme on screen rather than the setting, so the two never disagree while a new scheme
 * is still being built.
 */
val LocalDarkTheme = staticCompositionLocalOf { false }

@Composable
fun ThemeMode.isDark(): Boolean =
    when (this) {
        ThemeMode.FollowSystem -> isSystemInDarkTheme()
        ThemeMode.Light -> false
        ThemeMode.Dark -> true
    }

fun isDynamicColorSupported(): Boolean = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S

/**
 * Root Material 3 Expressive theme with the expressive motion scheme, colored from wallpaper
 * dynamic colors or the user's seed color.
 *
 * Because changing a color scheme recomposes the whole tree, schemes are built off the main thread
 * only when inputs change and cached in an LRU cache. The initial scheme (needed for the first
 * frame) and cached hits resolve synchronously during composition to avoid a one-frame delay.
 */
@Composable
fun MetadatorTheme(settings: UserSettings = UserSettings(), content: @Composable () -> Unit) {
    val isDark = settings.themeMode.isDark()
    val cache = remember { ColorSchemeCache() }
    val built =
        rememberColorScheme(
            source =
                ColorSchemeSource(
                    isDark = isDark,
                    useWallpaperColors = settings.useDynamicColor,
                    seedColor = settings.seedColor,
                    paletteStyle = settings.paletteStyle,
                    pureBlack = settings.pureBlack,
                ),
            cache = cache,
        )

    val motionScheme = remember { MotionScheme.expressive() }
    val themeColors = remember(built, cache) { ThemeColors(built, cache) }

    CompositionLocalProvider(
        LocalDarkTheme provides built.source.isDark,
        LocalThemeColors provides themeColors,
    ) {
        ProvideBlurLevel(rememberBlurLevel(preferred = settings.blur.toBlurLevel())) {
            MaterialExpressiveTheme(
                colorScheme = built.scheme,
                motionScheme = motionScheme,
                typography = MetadatorTypography,
                content = content,
            )
        }
    }
}

/**
 * Nested destination theme seeded from [accent] (typically extracted from artwork) and harmonized
 * with the app's primary color. Only [content] recomposes; the outer app theme is untouched. Until
 * the accent scheme is built, [content] uses the app's scheme.
 *
 * @param pending Optional placeholder shown until the accent scheme is first ready, avoiding a
 *   double-compose frame drop on heavy screens. Pass it once [accent] is known (`null` while
 *   loading). Only gates the initial reveal; subsequent accent changes recolor [content] directly.
 */
@Composable
fun MetadatorAccentTheme(
    accent: Color?,
    pending: (@Composable () -> Unit)? = null,
    content: @Composable () -> Unit,
) {
    val appScheme = MaterialTheme.colorScheme
    val themeColors = LocalThemeColors.current
    val scheme =
        if (accent != null && themeColors != null) {
            val primary = themeColors.built.scheme.primary
            val seed =
                remember(accent, primary) { Blend.harmonize(accent.toArgb(), primary.toArgb()) }
            rememberColorScheme(
                    source =
                        themeColors.built.source.copy(useWallpaperColors = false, seedColor = seed),
                    cache = themeColors.cache,
                    placeholder = appScheme,
                )
                .scheme
        } else appScheme
    // Plain flag rather than snapshot state because it only mutates during an active composition.
    val revealed = remember { BooleanArray(1) }
    val ready = accent == null || themeColors == null || scheme !== appScheme
    if (ready && pending != null) revealed[0] = true
    if (pending != null && !revealed[0]) {
        pending()
        return
    }

    MaterialExpressiveTheme(
        colorScheme = scheme,
        motionScheme = MaterialTheme.motionScheme,
        shapes = MaterialTheme.shapes,
        typography = MaterialTheme.typography,
        content = content,
    )
}

/** Everything a color scheme is built from. Also the key of [ColorSchemeCache]. */
@Immutable
internal data class ColorSchemeSource(
    val isDark: Boolean,
    val useWallpaperColors: Boolean,
    val seedColor: Int,
    val paletteStyle: PaletteStyle,
    val pureBlack: Boolean,
)

/**
 * A color scheme together with the source it was built from. Equal when the source is equal and the
 * scheme is the same instance, so rebuilding this wrapper around a cached scheme changes nothing.
 */
@Immutable
internal data class BuiltColorScheme(val source: ColorSchemeSource, val scheme: ColorScheme)

/**
 * The app's scheme and the shared cache, passed down so [MetadatorAccentTheme] can build on them.
 */
@Immutable internal class ThemeColors(val built: BuiltColorScheme, val cache: ColorSchemeCache)

private val LocalThemeColors = staticCompositionLocalOf<ThemeColors?> { null }

private fun ColorSchemeSource.build(context: Context): ColorScheme =
    if (useWallpaperColors && isDynamicColorSupported()) {
        when {
            !isDark -> dynamicLightColorScheme(context)
            pureBlack -> dynamicDarkColorScheme(context).pureBlack()
            else -> dynamicDarkColorScheme(context)
        }
    } else {
        dynamicColorScheme(
            seedColor = Color(seedColor),
            isDark = isDark,
            isAmoled = pureBlack,
            specVersion = ColorSpec.SpecVersion.SPEC_2025,
            style = paletteStyle.toKolor(),
        )
    }

/**
 * Adapts the system dark scheme to a pure black background. Because Android has no built-in pure
 * black dynamic variant, this overrides the same surface roles MaterialKolor overrides for seeded
 * schemes so "pure black" behaves consistently across both modes while keeping container tones
 * distinguishable.
 */
private fun ColorScheme.pureBlack(): ColorScheme =
    copy(
        background = Color.Black,
        onBackground = Color.White,
        surface = Color.Black,
        onSurface = Color.White,
    )

private fun BlurPreference.toBlurLevel(): BlurLevel =
    when (this) {
        BlurPreference.Automatic -> BlurLevel.Full
        BlurPreference.Light -> BlurLevel.Reduced
        BlurPreference.Off -> BlurLevel.Off
    }

private fun PaletteStyle.toKolor(): KolorPaletteStyle =
    when (this) {
        PaletteStyle.TonalSpot -> KolorPaletteStyle.TonalSpot
        PaletteStyle.Neutral -> KolorPaletteStyle.Neutral
        PaletteStyle.Vibrant -> KolorPaletteStyle.Vibrant
        PaletteStyle.Expressive -> KolorPaletteStyle.Expressive
        PaletteStyle.Rainbow -> KolorPaletteStyle.Rainbow
        PaletteStyle.FruitSalad -> KolorPaletteStyle.FruitSalad
        PaletteStyle.Monochrome -> KolorPaletteStyle.Monochrome
        PaletteStyle.Fidelity -> KolorPaletteStyle.Fidelity
        PaletteStyle.Content -> KolorPaletteStyle.Content
    }

/**
 * The color scheme for [source]. When it changes, the previous scheme stays on screen while the new
 * one is built in the background, unless the new one is already cached.
 *
 * @param placeholder what to show the first time, while the scheme is built in the background. If
 *   null, the first scheme is built synchronously in composition.
 */
@Composable
private fun rememberColorScheme(
    source: ColorSchemeSource,
    cache: ColorSchemeCache,
    placeholder: ColorScheme? = null,
): BuiltColorScheme {
    val context = LocalContext.current
    var built by
        remember(cache) {
            val scheme =
                cache[source] ?: placeholder ?: source.build(context).also { cache[source] = it }
            mutableStateOf(BuiltColorScheme(source, scheme))
        }

    // Return a cached scheme on this frame instead of waiting for LaunchedEffect. Wrapping the
    // same cached instance makes the effect's subsequent assignment equal and avoids recomposing.
    val cached = if (built.source != source) cache[source] else null

    LaunchedEffect(cache, source) {
        val scheme =
            cache[source]
                ?: withContext(Dispatchers.Default) { source.build(context) }
                    .also { cache[source] = it }
        built = BuiltColorScheme(source, scheme)
    }

    return if (cached != null) BuiltColorScheme(source, cached) else built
}

/**
 * LRU cache of recently built color schemes so switching back to a theme or accent is instant.
 * Schemes are built off the main thread, but this map is read and written only on the main thread.
 */
internal class ColorSchemeCache :
    LinkedHashMap<ColorSchemeSource, ColorScheme>(CACHED_SCHEMES, 0.75f, true) {
    override fun removeEldestEntry(
        eldest: MutableMap.MutableEntry<ColorSchemeSource, ColorScheme>
    ) = size > CACHED_SCHEMES
}

private const val CACHED_SCHEMES = 8
