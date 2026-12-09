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
 * The app's theme: Material 3 Expressive with the expressive motion scheme, colored from the
 * wallpaper or from the user's seed color.
 *
 * A new color scheme recomposes everything under the theme, so schemes are built only when their
 * inputs change, off the main thread, and kept in a cache. Two exceptions run in composition: the
 * very first scheme, because the first frame needs it, and any scheme already in the cache, which
 * is used in the same frame instead of waiting for the next one.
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
 * A theme for a single destination, seeded from [accent] (typically a color taken from a cover) and
 * harmonized with the app's primary color. Only the content inside recomposes; the app's theme is
 * unaffected. Until the accent's scheme is ready, the content keeps the app's scheme.
 *
 * @param pending shown instead of [content] until the accent's scheme is first ready, for a screen
 *   heavy enough that composing it in the app's colors and again in the accent's costs a visible
 *   frame. Pass it once the accent is known (null while the screen loads it). Only the first time:
 *   a new accent later on recolors what is shown.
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
    // A plain flag, not state: it only changes in a composition that is already running.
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
 * The system's dark scheme on a pure black background. The platform has no pure black variant, so
 * it is built here by turning black the same roles MaterialKolor turns black for a seeded scheme:
 * "pure black" must mean the same with wallpaper colors as with a seed color. Containers keep their
 * tones; otherwise nothing would stand out from the background.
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

    // A scheme already in the cache is shown in this frame, not one frame later through the
    // effect. Built from the same cached instance, it equals what the effect then stores, so that
    // store triggers no further recomposition.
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
 * The most recently used color schemes, so switching back to a theme or an accent is instant. Only
 * touched on the main thread: schemes are built off it, but stored and read back on it.
 */
internal class ColorSchemeCache :
    LinkedHashMap<ColorSchemeSource, ColorScheme>(CACHED_SCHEMES, 0.75f, true) {
    override fun removeEldestEntry(
        eldest: MutableMap.MutableEntry<ColorSchemeSource, ColorScheme>
    ) = size > CACHED_SCHEMES
}

private const val CACHED_SCHEMES = 8
