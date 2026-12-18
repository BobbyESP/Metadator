/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.feature.settings

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Lyrics
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.selected
import com.bobbyesp.metadator.core.designsystem.component.SectionHeader
import com.bobbyesp.metadator.core.designsystem.component.input.NavigationItem
import com.bobbyesp.metadator.core.designsystem.component.input.RadioItem
import com.bobbyesp.metadator.core.designsystem.component.input.SwitchItem
import com.bobbyesp.metadator.core.designsystem.component.input.TonalTextField
import com.bobbyesp.metadator.core.designsystem.component.readableWidth
import com.bobbyesp.metadator.core.designsystem.theme.GroupShapes
import com.bobbyesp.metadator.core.designsystem.theme.Spacing
import com.bobbyesp.metadator.core.model.MultiValueMode
import com.bobbyesp.metadator.core.model.PreferredLyricsFormat
import com.bobbyesp.metadator.core.model.UserSettings
import com.bobbyesp.metadator.core.model.WriteCacheRecommendation
import com.bobbyesp.metadator.core.model.WriteMode
import com.bobbyesp.metadator.core.ui.R as CoreUiR
import com.bobbyesp.metadator.core.ui.component.WriteCacheLimitCard
import com.bobbyesp.metadator.core.ui.component.WriteModeChoices

/**
 * Multi-value separator input. Keeps local text while focused so asynchronous DataStore writes do
 * not fight typing, and reverts to the last saved value if left blank on blur.
 */
@Composable
private fun SeparatorField(saved: String, onChange: (String) -> Unit, modifier: Modifier) {
    var text by rememberSaveable { mutableStateOf(saved) }
    var focused by remember { mutableStateOf(false) }
    LaunchedEffect(saved, focused) { if (!focused) text = saved }
    TonalTextField(
        value = text,
        onValueChange = { value ->
            if (value.length <= SEPARATOR_MAX_LENGTH) {
                text = value
                if (value.isNotEmpty()) onChange(value)
            }
        },
        label = stringResource(R.string.separator),
        supportingText = stringResource(R.string.separator_description),
        modifier = modifier.onFocusChanged { focused = it.isFocused },
    )
}

private const val SEPARATOR_MAX_LENGTH = 5

internal fun LazyListScope.editor(
    settings: UserSettings,
    recommendation: WriteCacheRecommendation,
    safetyCacheBytes: Long,
    update: ((UserSettings) -> UserSettings) -> Unit,
    onClearSafetyCache: () -> Unit,
    onClearHistory: () -> Unit,
) {
    item(key = "write-mode-header", contentType = "header") {
        SectionHeader(stringResource(CoreUiR.string.write_mode_section), Modifier.readableWidth())
    }
    item(key = "write-mode", contentType = "write-mode") {
        WriteModeChoices(
            mode = settings.writeMode,
            onSelect = { mode -> update { it.copy(writeMode = mode) } },
            modifier = Modifier.readableWidth(),
        )
    }
    item(key = "write-cache", contentType = "write-cache") {
        val motion = MaterialTheme.motionScheme
        AnimatedVisibility(
            visible = settings.writeMode == WriteMode.Safe,
            enter =
                expandVertically(motion.defaultSpatialSpec()) + fadeIn(motion.defaultEffectsSpec()),
            exit = shrinkVertically(motion.fastSpatialSpec()) + fadeOut(motion.fastEffectsSpec()),
        ) {
            WriteCacheLimitCard(
                limitMb = settings.writeCacheLimitMb,
                recommendation = recommendation,
                usedBytes = safetyCacheBytes,
                onLimitChange = { mb -> update { it.copy(writeCacheLimitMb = mb) } },
                onClearCache = onClearSafetyCache,
                modifier = Modifier.readableWidth().padding(top = Spacing.medium),
            )
        }
    }
    item(key = "multi-header", contentType = "header") {
        SectionHeader(stringResource(R.string.multi_values), Modifier.readableWidth())
    }
    item(key = "multi", contentType = "multi") {
        Column(
            Modifier.readableWidth(),
            verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap),
        ) {
            RadioItem(
                title = stringResource(R.string.multi_separate),
                supportingText = stringResource(R.string.multi_separate_description),
                selected = settings.multiValueMode == MultiValueMode.Separate,
                onClick = { update { it.copy(multiValueMode = MultiValueMode.Separate) } },
                shapes = GroupShapes.listItemShapes(0, 2),
            )
            RadioItem(
                title = stringResource(R.string.multi_joined),
                supportingText = stringResource(R.string.multi_joined_description),
                selected = settings.multiValueMode == MultiValueMode.Joined,
                onClick = { update { it.copy(multiValueMode = MultiValueMode.Joined) } },
                shapes = GroupShapes.listItemShapes(1, 2),
            )
        }
    }
    item(key = "separator", contentType = "separator") {
        SeparatorField(
            saved = settings.multiValueSeparator,
            onChange = { value -> update { it.copy(multiValueSeparator = value) } },
            modifier = Modifier.readableWidth().padding(top = Spacing.medium),
        )
    }
    item(key = "gap", contentType = "gap") { Box(Modifier.padding(top = Spacing.small)) }
    item(key = "warn-small-cover", contentType = "switch") {
        SwitchItem(
            title = stringResource(R.string.warn_small_cover),
            supportingText = stringResource(R.string.warn_small_cover_description),
            icon = Icons.Rounded.Image,
            checked = settings.warnSmallArtwork,
            onCheckedChange = { checked -> update { it.copy(warnSmallArtwork = checked) } },
            modifier = Modifier.readableWidth(),
        )
    }
    item(key = "lyrics-format-header", contentType = "header") {
        SectionHeader(stringResource(R.string.lyrics_settings_section), Modifier.readableWidth())
    }
    item(key = "lyrics-format-description", contentType = "description") {
        Text(
            stringResource(R.string.lyrics_preferred_format_description),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier =
                Modifier.readableWidth()
                    .padding(start = Spacing.small, end = Spacing.small, bottom = Spacing.medium),
        )
    }
    item(key = "lyrics-format", contentType = "lyrics-format") {
        Column(
            Modifier.readableWidth(),
            verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap),
        ) {
            val formats =
                listOf(
                    Triple(
                        PreferredLyricsFormat.EnhancedLrc,
                        CoreUiR.string.lyrics_format_enhanced_lrc,
                        R.string.lyrics_format_enhanced_lrc_description,
                    ),
                    Triple(
                        PreferredLyricsFormat.StandardLrc,
                        CoreUiR.string.lyrics_format_standard_lrc,
                        R.string.lyrics_format_standard_lrc_description,
                    ),
                    Triple(
                        PreferredLyricsFormat.Ttml,
                        CoreUiR.string.lyrics_format_ttml,
                        R.string.lyrics_format_ttml_description,
                    ),
                    Triple(
                        PreferredLyricsFormat.Lyricsfile,
                        CoreUiR.string.lyrics_format_lyricsfile,
                        R.string.lyrics_format_lyricsfile_description,
                    ),
                )
            formats.forEachIndexed { index, (format, titleId, descId) ->
                RadioItem(
                    title = stringResource(titleId),
                    supportingText = stringResource(descId),
                    selected = settings.preferredLyricsFormat == format,
                    onClick = { update { it.copy(preferredLyricsFormat = format) } },
                    shapes = GroupShapes.listItemShapes(index, formats.size),
                )
            }
        }
    }
    item(key = "lrc-options", contentType = "lrc-options") {
        val motion = MaterialTheme.motionScheme
        val isLrc =
            settings.preferredLyricsFormat == PreferredLyricsFormat.EnhancedLrc ||
                settings.preferredLyricsFormat == PreferredLyricsFormat.StandardLrc
        AnimatedVisibility(
            visible = isLrc,
            enter =
                expandVertically(motion.defaultSpatialSpec()) + fadeIn(motion.defaultEffectsSpec()),
            exit = shrinkVertically(motion.fastSpatialSpec()) + fadeOut(motion.fastEffectsSpec()),
        ) {
            val count =
                if (settings.preferredLyricsFormat == PreferredLyricsFormat.EnhancedLrc) 4 else 3
            Column(
                Modifier.readableWidth().padding(top = Spacing.medium),
                verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap),
            ) {
                SwitchItem(
                    title = stringResource(R.string.lrc_include_headers),
                    supportingText = stringResource(R.string.lrc_include_headers_description),
                    icon = Icons.Rounded.Description,
                    checked = settings.lrcIncludeHeaders,
                    onCheckedChange = { checked ->
                        update { it.copy(lrcIncludeHeaders = checked) }
                    },
                    shapes = GroupShapes.listItemShapes(0, count),
                )
                SwitchItem(
                    title = stringResource(R.string.lrc_millisecond_precision),
                    supportingText = stringResource(R.string.lrc_millisecond_precision_description),
                    icon = Icons.Rounded.Lyrics,
                    checked = settings.lrcMillisecondPrecision,
                    onCheckedChange = { checked ->
                        update { it.copy(lrcMillisecondPrecision = checked) }
                    },
                    shapes = GroupShapes.listItemShapes(1, count),
                )
                SwitchItem(
                    title = stringResource(R.string.lrc_include_gap_markers),
                    supportingText = stringResource(R.string.lrc_include_gap_markers_description),
                    icon = Icons.Rounded.Lyrics,
                    checked = settings.lrcIncludeGapMarkers,
                    onCheckedChange = { checked ->
                        update { it.copy(lrcIncludeGapMarkers = checked) }
                    },
                    shapes = GroupShapes.listItemShapes(2, count),
                )
                if (settings.preferredLyricsFormat == PreferredLyricsFormat.EnhancedLrc) {
                    SwitchItem(
                        title = stringResource(R.string.lrc_include_word_end_times),
                        supportingText =
                            stringResource(R.string.lrc_include_word_end_times_description),
                        icon = Icons.Rounded.Lyrics,
                        checked = settings.lrcIncludeWordEndTimes,
                        onCheckedChange = { checked ->
                            update { it.copy(lrcIncludeWordEndTimes = checked) }
                        },
                        shapes = GroupShapes.listItemShapes(3, 4),
                    )
                }
            }
        }
    }
    item(key = "history-header", contentType = "header") {
        SectionHeader(stringResource(R.string.history), Modifier.readableWidth())
    }
    item(key = "clear-history", contentType = "link") {
        NavigationItem(
            title = stringResource(R.string.clear_history),
            supportingText = stringResource(R.string.clear_history_description),
            icon = Icons.Rounded.DeleteSweep,
            onClick = onClearHistory,
            showChevron = false,
            modifier = Modifier.readableWidth(),
        )
    }
}
