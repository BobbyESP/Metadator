/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.feature.editor.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.EditNote
import androidx.compose.material.icons.rounded.Lyrics
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.bobbyesp.metadator.core.designsystem.component.input.ActionButtonGroup
import com.bobbyesp.metadator.core.designsystem.component.input.GroupAction
import com.bobbyesp.metadator.core.designsystem.component.input.ItemIcon
import com.bobbyesp.metadator.core.designsystem.component.input.TonalFieldDefaults
import com.bobbyesp.metadator.core.designsystem.theme.Spacing
import com.bobbyesp.metadator.core.ui.R as CoreUiR
import com.bobbyesp.metadator.core.ui.component.RevertFieldButton
import com.bobbyesp.metadator.core.ui.component.changedState
import com.bobbyesp.metadator.core.ui.component.fieldLabel
import com.bobbyesp.metadator.feature.editor.R
import com.bobbyesp.metadator.lyrics.api.LyricsFormat
import com.bobbyesp.metadator.lyrics.api.LyricsType
import com.bobbyesp.metadator.lyrics.api.SongLyrics
import com.bobbyesp.metadator.tags.api.model.TagField

/** Readable summary of the lyrics tag without LRC/TTML/YAML markup for the editor preview card. */
@Immutable
internal data class LyricsSummary(
    val format: LyricsFormat,
    val isSynced: Boolean,
    val isWordSynced: Boolean,
    val isInstrumental: Boolean,
    val lineCount: Int,
    val previewLines: String,
) {
    companion object {
        private const val PREVIEW_LINE_LIMIT = 4

        fun fromRaw(raw: String): LyricsSummary? {
            if (raw.isBlank()) return null
            val format = LyricsFormat.detect(raw)
            val doc = SongLyrics.parseToDocument(raw)
            val instrumental = doc.metadata.instrumental
            val lines =
                doc.lines
                    .map { it.effectiveText().trim() }
                    .filter { it.isNotEmpty() }
                    .ifEmpty {
                        if (instrumental) emptyList()
                        else
                            raw.lineSequence().map { it.trim() }.filter { it.isNotEmpty() }.toList()
                    }
            return LyricsSummary(
                format = format,
                isSynced = format != LyricsFormat.Plain && !instrumental,
                isWordSynced =
                    (format == LyricsFormat.EnhancedLrc || doc.type == LyricsType.WordSynced) &&
                        !instrumental,
                isInstrumental = instrumental,
                lineCount = lines.size,
                previewLines = lines.take(PREVIEW_LINE_LIMIT).joinToString("\n"),
            )
        }
    }
}

/**
 * Clean lyrics preview card paired with an [ActionButtonGroup] matching [CoverCard], avoiding raw
 * timestamp markup inside the main tag form.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun LyricsCard(
    summary: LyricsSummary?,
    changed: Boolean,
    findingLyrics: Boolean,
    onOpenEditor: () -> Unit,
    onFindLyrics: () -> Unit,
    onClearLyrics: () -> Unit,
    onRevert: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val containerColor =
        TonalFieldDefaults.colors().container(focused = false, emphasized = changed)
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(Spacing.medium),
    ) {
        Surface(
            onClick = onOpenEditor,
            shape = MaterialTheme.shapes.largeIncreased,
            color = containerColor,
            modifier = Modifier.fillMaxWidth().changedState(changed),
        ) {
            if (summary != null) {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(Spacing.large),
                    verticalArrangement = Arrangement.spacedBy(Spacing.small),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(Spacing.small),
                    ) {
                        Text(
                            text =
                                if (summary.isInstrumental) {
                                    stringResource(R.string.lyrics_instrumental)
                                } else {
                                    pluralStringResource(
                                        R.plurals.lyrics_lines_count,
                                        summary.lineCount,
                                        summary.lineCount,
                                    )
                                },
                            style = MaterialTheme.typography.labelMedium,
                            color =
                                if (changed) MaterialTheme.colorScheme.primary
                                else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.weight(1f),
                        )
                        CardTrailingControls(changed, findingLyrics, onRevert)
                    }
                    if (!summary.isInstrumental && summary.previewLines.isNotEmpty()) {
                        Text(
                            text = summary.previewLines,
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 4,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            } else {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(Spacing.large),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(Spacing.medium),
                ) {
                    ItemIcon(Icons.Rounded.Lyrics)
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(Spacing.extraSmall),
                    ) {
                        Text(
                            text = stringResource(R.string.lyrics_empty_title),
                            style = MaterialTheme.typography.titleSmallEmphasized,
                        )
                        Text(
                            text = stringResource(R.string.lyrics_empty_description),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    CardTrailingControls(changed, findingLyrics, onRevert)
                }
            }
        }

        ActionButtonGroup(
            primary =
                GroupAction(
                    label = stringResource(CoreUiR.string.edit_lyrics),
                    icon = Icons.Rounded.EditNote,
                    onClick = onOpenEditor,
                ),
            secondary =
                listOfNotNull(
                    GroupAction(
                        label = stringResource(CoreUiR.string.lyrics_find),
                        icon = Icons.Rounded.Lyrics,
                        enabled = !findingLyrics,
                        onClick = onFindLyrics,
                    ),
                    GroupAction(
                            label = stringResource(R.string.lyrics_remove),
                            icon = Icons.Rounded.Delete,
                            labeled = false,
                            onClick = onClearLyrics,
                        )
                        .takeIf { summary != null },
                ),
            prominent = false,
        )
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun CardTrailingControls(changed: Boolean, findingLyrics: Boolean, onRevert: () -> Unit) {
    if (findingLyrics) {
        LoadingIndicator(modifier = Modifier.size(20.dp))
    }
    if (changed) {
        RevertFieldButton(label = fieldLabel(TagField.Lyrics.key), onRevert = onRevert)
    }
    Icon(
        Icons.Rounded.ChevronRight,
        contentDescription = null,
        tint = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}
