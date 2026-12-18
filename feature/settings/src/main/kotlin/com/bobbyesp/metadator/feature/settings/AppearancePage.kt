/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.feature.settings

import android.os.Build
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.PolygonShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BlurLinear
import androidx.compose.material.icons.rounded.BlurOff
import androidx.compose.material.icons.rounded.BlurOn
import androidx.compose.material.icons.rounded.BrightnessAuto
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Contrast
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.LightMode
import androidx.compose.material.icons.rounded.Lyrics
import androidx.compose.material.icons.rounded.ViewAgenda
import androidx.compose.material.icons.rounded.ViewColumn
import androidx.compose.material.icons.rounded.Wallpaper
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.unit.dp
import com.bobbyesp.metadator.core.designsystem.component.SectionHeader
import com.bobbyesp.metadator.core.designsystem.component.input.Choice
import com.bobbyesp.metadator.core.designsystem.component.input.ConnectedChoices
import com.bobbyesp.metadator.core.designsystem.component.input.SwitchItem
import com.bobbyesp.metadator.core.designsystem.component.input.ToggleChip
import com.bobbyesp.metadator.core.designsystem.component.readableWidth
import com.bobbyesp.metadator.core.designsystem.theme.ExpressiveShapes
import com.bobbyesp.metadator.core.designsystem.theme.GroupShapes
import com.bobbyesp.metadator.core.designsystem.theme.Spacing
import com.bobbyesp.metadator.core.designsystem.theme.clipMorphing
import com.bobbyesp.metadator.core.designsystem.theme.isDynamicColorSupported
import com.bobbyesp.metadator.core.designsystem.theme.rememberMorphingShape
import com.bobbyesp.metadator.core.model.BlurPreference
import com.bobbyesp.metadator.core.model.ImmersiveLyricsInfo
import com.bobbyesp.metadator.core.model.PaletteStyle
import com.bobbyesp.metadator.core.model.ThemeMode
import com.bobbyesp.metadator.core.model.UserSettings
import com.bobbyesp.metadator.core.ui.R as CoreUiR

/** Preset theme seed colors offered when dynamic color is off, starting with the default. */
private val SeedColors =
    listOf(
        UserSettings.DEFAULT_SEED_COLOR,
        UserSettings.LEGACY_SEED_COLOR,
        0xFF6750A4.toInt(),
        0xFF006A6A.toInt(),
        0xFF8B5000.toInt(),
        0xFFB3261E.toInt(),
        0xFF386A20.toInt(),
        0xFF984061.toInt(),
        0xFF00639B.toInt(),
    )

internal fun LazyListScope.appearance(
    settings: UserSettings,
    update: ((UserSettings) -> UserSettings) -> Unit,
) {
    item(key = "theme-header", contentType = "header") {
        SectionHeader(stringResource(R.string.theme), Modifier.readableWidth())
    }
    item(key = "theme", contentType = "theme") {
        val system = stringResource(R.string.theme_system)
        val light = stringResource(R.string.theme_light)
        val dark = stringResource(R.string.theme_dark)
        val modes =
            remember(system, light, dark) {
                listOf(
                    Choice(ThemeMode.FollowSystem, system, Icons.Rounded.BrightnessAuto),
                    Choice(ThemeMode.Light, light, Icons.Rounded.LightMode),
                    Choice(ThemeMode.Dark, dark, Icons.Rounded.DarkMode),
                )
            }
        ConnectedChoices(
            choices = modes,
            selected = settings.themeMode,
            onSelect = { mode -> update { it.copy(themeMode = mode) } },
            fill = true,
            modifier = Modifier.readableWidth(),
        )
    }
    item(key = "colors-header", contentType = "header") {
        SectionHeader(stringResource(R.string.colors), Modifier.readableWidth())
    }
    item(key = "colors", contentType = "colors") {
        val dynamicAvailable = isDynamicColorSupported()
        Column(
            Modifier.readableWidth(),
            verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap),
        ) {
            SwitchItem(
                title = stringResource(R.string.dynamic_color),
                supportingText = stringResource(R.string.dynamic_color_description),
                icon = Icons.Rounded.Wallpaper,
                checked = settings.useDynamicColor && dynamicAvailable,
                enabled = dynamicAvailable,
                onCheckedChange = { checked -> update { it.copy(useDynamicColor = checked) } },
                shapes = GroupShapes.listItemShapes(0, 3),
            )
            SwitchItem(
                title = stringResource(R.string.pure_black),
                supportingText = stringResource(R.string.pure_black_description),
                icon = Icons.Rounded.Contrast,
                checked = settings.pureBlack,
                onCheckedChange = { checked -> update { it.copy(pureBlack = checked) } },
                shapes = GroupShapes.listItemShapes(1, 3),
            )
            SwitchItem(
                title = stringResource(R.string.color_from_cover),
                supportingText = stringResource(R.string.color_from_cover_description),
                icon = Icons.Rounded.Image,
                checked = settings.colorEditorFromArtwork,
                onCheckedChange = { checked ->
                    update { it.copy(colorEditorFromArtwork = checked) }
                },
                shapes = GroupShapes.listItemShapes(2, 3),
            )
        }
    }
    if (!settings.useDynamicColor || !isDynamicColorSupported()) {
        item(key = "seed-header", contentType = "header") {
            SectionHeader(stringResource(R.string.seed_color), Modifier.readableWidth())
        }
        item(key = "seed", contentType = "seed") {
            SeedColorPicker(settings.seedColor) { color -> update { it.copy(seedColor = color) } }
        }
        item(key = "palette-header", contentType = "header") {
            SectionHeader(stringResource(R.string.palette_style), Modifier.readableWidth())
        }
        item(key = "palette", contentType = "palette") {
            PaletteStylePicker(settings.paletteStyle) { style ->
                update { it.copy(paletteStyle = style) }
            }
        }
    }
    // Hide blur controls below Android 12 because RenderEffect blur is unsupported there.
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        item(key = "blur-header", contentType = "header") {
            SectionHeader(stringResource(R.string.blur), Modifier.readableWidth())
        }
        item(key = "blur", contentType = "blur") {
            val automatic = stringResource(R.string.blur_automatic)
            val light = stringResource(R.string.blur_light)
            val off = stringResource(R.string.blur_off)
            val choices =
                remember(automatic, light, off) {
                    listOf(
                        Choice(BlurPreference.Automatic, automatic, Icons.Rounded.BlurOn),
                        Choice(BlurPreference.Light, light, Icons.Rounded.BlurLinear),
                        Choice(BlurPreference.Off, off, Icons.Rounded.BlurOff),
                    )
                }
            Column(
                Modifier.readableWidth(),
                verticalArrangement = Arrangement.spacedBy(Spacing.small),
            ) {
                ConnectedChoices(
                    choices = choices,
                    selected = settings.blur,
                    onSelect = { blur -> update { it.copy(blur = blur) } },
                    fill = true,
                )
                Text(
                    stringResource(R.string.blur_description),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = Spacing.large),
                )
            }
        }
    }
    item(key = "immersive-lyrics-header", contentType = "header") {
        SectionHeader(
            stringResource(CoreUiR.string.immersive_lyrics_info),
            Modifier.readableWidth(),
        )
    }
    item(key = "immersive-lyrics", contentType = "immersive-lyrics") {
        val side = stringResource(CoreUiR.string.immersive_info_side)
        val top = stringResource(CoreUiR.string.immersive_info_top)
        val hidden = stringResource(CoreUiR.string.immersive_info_hidden)
        val choices =
            remember(side, top, hidden) {
                listOf(
                    Choice(ImmersiveLyricsInfo.Side, side, Icons.Rounded.ViewColumn),
                    Choice(ImmersiveLyricsInfo.Top, top, Icons.Rounded.ViewAgenda),
                    Choice(ImmersiveLyricsInfo.Hidden, hidden, Icons.Rounded.Lyrics),
                )
            }
        Column(
            Modifier.readableWidth(),
            verticalArrangement = Arrangement.spacedBy(Spacing.small),
        ) {
            ConnectedChoices(
                choices = choices,
                selected = settings.immersiveLyricsInfo,
                onSelect = { info -> update { it.copy(immersiveLyricsInfo = info) } },
                fill = true,
            )
            Text(
                stringResource(R.string.immersive_lyrics_info_description),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = Spacing.large),
            )
        }
    }
}

@Composable
private fun SeedColorPicker(selected: Int, onSelect: (Int) -> Unit) {
    FlowRow(
        modifier = Modifier.readableWidth().padding(horizontal = Spacing.small),
        horizontalArrangement = Arrangement.spacedBy(Spacing.medium),
        verticalArrangement = Arrangement.spacedBy(Spacing.medium),
    ) {
        SeedColors.forEach { color -> SeedColor(color, color == selected) { onSelect(color) } }
    }
}

/** Color swatch that morphs from a circle into a scalloped cookie shape when selected. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun SeedColor(color: Int, selected: Boolean, onClick: () -> Unit) {
    val motion = MaterialTheme.motionScheme
    val swatch = Color(color)
    val scale by
        animateFloatAsState(
            targetValue = if (selected) 1.15f else 1f,
            animationSpec = motion.fastSpatialSpec(),
            label = "SeedScale",
        )
    val toCookie =
        animateFloatAsState(
            targetValue = if (selected) 1f else 0f,
            animationSpec = motion.fastSpatialSpec(),
            label = "SeedShape",
        )
    val circle = remember { PolygonShape.circle() }
    val cookie = remember { ExpressiveShapes.cookie(9) }
    val shape = rememberMorphingShape(circle, cookie) { toCookie.value }
    // Use clipMorphing on a Box instead of Surface(shape = ...), which freezes the initial shape.
    Box(
        contentAlignment = Alignment.Center,
        modifier =
            Modifier.size(52.dp)
                .graphicsLayer {
                    scaleX = scale
                    scaleY = scale
                }
                .clipMorphing(shape)
                .background(swatch)
                .selectable(selected = selected, role = Role.RadioButton, onClick = onClick),
    ) {
        AnimatedVisibility(
            visible = selected,
            enter = scaleIn(motion.fastSpatialSpec()) + fadeIn(motion.fastEffectsSpec()),
            exit = scaleOut(motion.fastEffectsSpec()) + fadeOut(motion.fastEffectsSpec()),
        ) {
            Icon(
                Icons.Rounded.Check,
                contentDescription = null,
                tint = if (swatch.luminance() > 0.5f) Color.Black else Color.White,
            )
        }
    }
}

@Composable
private fun PaletteStylePicker(selected: PaletteStyle, onSelect: (PaletteStyle) -> Unit) {
    FlowRow(
        modifier = Modifier.readableWidth().padding(horizontal = Spacing.small),
        horizontalArrangement = Arrangement.spacedBy(Spacing.small),
    ) {
        PaletteStyle.entries.forEach { style ->
            ToggleChip(
                selected = style == selected,
                onClick = { onSelect(style) },
                label = stringResource(style.label),
            )
        }
    }
}

private val PaletteStyle.label: Int
    get() =
        when (this) {
            PaletteStyle.TonalSpot -> R.string.palette_tonal_spot
            PaletteStyle.Neutral -> R.string.palette_neutral
            PaletteStyle.Vibrant -> R.string.palette_vibrant
            PaletteStyle.Expressive -> R.string.palette_expressive
            PaletteStyle.Rainbow -> R.string.palette_rainbow
            PaletteStyle.FruitSalad -> R.string.palette_fruit_salad
            PaletteStyle.Monochrome -> R.string.palette_monochrome
            PaletteStyle.Fidelity -> R.string.palette_fidelity
            PaletteStyle.Content -> R.string.palette_content
        }
