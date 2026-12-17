/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.feature.editor.fields

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Album
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.EditNote
import androidx.compose.material.icons.rounded.Groups
import androidx.compose.material.icons.rounded.Lyrics
import androidx.compose.material.icons.rounded.Numbers
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.PriorityHigh
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.bobbyesp.metadator.core.designsystem.component.RolledIn
import com.bobbyesp.metadator.core.designsystem.component.SectionHeader
import com.bobbyesp.metadator.core.designsystem.component.ShapedIcon
import com.bobbyesp.metadator.core.designsystem.component.input.LabelChip
import com.bobbyesp.metadator.core.designsystem.theme.GroupShapes
import com.bobbyesp.metadator.core.designsystem.theme.Spacing
import com.bobbyesp.metadator.core.domain.editor.Position
import com.bobbyesp.metadator.core.domain.editor.TagDraft
import com.bobbyesp.metadator.core.ui.R as CoreUiR
import com.bobbyesp.metadator.core.ui.component.TagChipsField
import com.bobbyesp.metadator.core.ui.component.TagTextField
import com.bobbyesp.metadator.core.ui.component.fieldLabel
import com.bobbyesp.metadator.feature.editor.CreditFields
import com.bobbyesp.metadator.feature.editor.EditorIntent
import com.bobbyesp.metadator.feature.editor.EditorState
import com.bobbyesp.metadator.feature.editor.FieldsContent
import com.bobbyesp.metadator.feature.editor.MainFields
import com.bobbyesp.metadator.feature.editor.MoreFields
import com.bobbyesp.metadator.feature.editor.PositionFields
import com.bobbyesp.metadator.feature.editor.R
import com.bobbyesp.metadator.feature.editor.components.PositionField
import com.bobbyesp.metadator.feature.editor.lyricsFormatLabel
import com.bobbyesp.metadator.lyrics.api.LyricsFormat
import com.bobbyesp.metadator.tags.api.model.TagField

/** Emits all editable tag sections as grouped items in the editor list. */
internal fun LazyListScope.fields(
    state: EditorState,
    draft: TagDraft,
    otherKeys: List<String>,
    lyricsFormat: LyricsFormat?,
    onIntent: (EditorIntent) -> Unit,
) {
    val separator = state.settings.multiValueSeparator
    val missing = draft.missingEssentials()
    if (missing.isNotEmpty()) {
        item(key = "attention", contentType = "attention") {
            AttentionNotice(missing, Modifier.animateItem())
        }
    }
    item(key = "main-header", contentType = FieldsContent.Header) {
        SectionHeader(stringResource(R.string.section_main))
    }
    fieldGroup(MainFields, draft, separator, onIntent)

    item(key = "track-header", contentType = FieldsContent.Header) {
        SectionHeader(stringResource(R.string.section_track))
    }
    val positions = PositionFields
    positions.forEachIndexed { index, field ->
        item(key = field.key, contentType = FieldsContent.Position) {
            val position = state.position(field)
            val keys =
                listOf(field.key) +
                    if (field == TagField.TrackNumber) TagField.TrackTotalKeys
                    else TagField.DiscTotalKeys
            PositionField(
                label = fieldLabel(field.key),
                number = position.number,
                total = position.total,
                onChange = { number, total ->
                    onIntent(EditorIntent.SetPosition(field, Position(number, total)))
                },
                changed = keys.any(draft::isChanged),
                onRevert = { onIntent(EditorIntent.Revert(keys)) },
                modifier = GroupGap,
                first = index == 0,
                last = index == positions.lastIndex,
            )
        }
    }

    item(key = "credits-header", contentType = FieldsContent.Header) {
        SectionHeader(stringResource(R.string.section_credits))
    }
    fieldGroup(CreditFields, draft, separator, onIntent)

    item(key = "more-header", contentType = FieldsContent.Header) {
        SectionHeader(stringResource(R.string.section_more))
    }
    fieldGroup(MoreFields, draft, separator, onIntent)

    val lyrics = draft.tags.first(TagField.Lyrics.key).orEmpty()
    item(key = "lyrics-header", contentType = "lyrics-header") {
        SectionHeader(
            stringResource(R.string.section_lyrics),
            trailing = {
                FilledTonalButton(
                    onClick = { onIntent(EditorIntent.FindLyrics) },
                    enabled = !state.findingLyrics,
                    shapes = ButtonDefaults.shapes(),
                ) {
                    Icon(Icons.Rounded.Lyrics, null, Modifier.size(ButtonDefaults.IconSize))
                    Text(
                        stringResource(CoreUiR.string.lyrics_find),
                        Modifier.padding(start = ButtonDefaults.IconSpacing),
                    )
                }
            },
        )
    }
    item(key = "lyrics-actions", contentType = "lyrics-actions") {
        @OptIn(ExperimentalLayoutApi::class)
        FlowRow(
            modifier = Modifier.padding(bottom = Spacing.small).animateItem(),
            horizontalArrangement = Arrangement.spacedBy(Spacing.small),
            verticalArrangement = Arrangement.spacedBy(Spacing.small),
        ) {
            FilledTonalButton(
                onClick = { onIntent(EditorIntent.OpenLyricsEditor) },
                shapes = ButtonDefaults.shapes(),
            ) {
                Icon(Icons.Rounded.EditNote, null, Modifier.size(ButtonDefaults.IconSize))
                Text(
                    stringResource(CoreUiR.string.lyrics_editor),
                    Modifier.padding(start = ButtonDefaults.IconSpacing),
                )
            }
            if (lyricsFormat != null) {
                LabelChip(
                    label = lyricsFormatLabel(lyricsFormat),
                    icon =
                        if (lyricsFormat == LyricsFormat.Plain) Icons.Rounded.Lyrics
                        else Icons.Rounded.Schedule,
                )
            }
        }
    }
    item(key = TagField.Lyrics.key, contentType = FieldsContent.Text) {
        TagTextField(
            label = fieldLabel(TagField.Lyrics.key),
            value = lyrics,
            onValueChange = { onIntent(EditorIntent.SetField(TagField.Lyrics.key, listOf(it))) },
            changed = draft.isChanged(TagField.Lyrics.key),
            onRevert = { onIntent(EditorIntent.Revert(listOf(TagField.Lyrics.key))) },
            singleLine = false,
            minLines = 4,
            maxLines = 14,
        )
    }

    item(key = "all-header", contentType = "all-header") {
        var adding by rememberSaveable { mutableStateOf(false) }
        SectionHeader(
            stringResource(R.string.section_all_tags),
            trailing = {
                FilledTonalIconButton(
                    onClick = { adding = true },
                    shapes = IconButtonDefaults.shapes(),
                ) {
                    Icon(Icons.Rounded.Add, stringResource(R.string.add_field))
                }
            },
        )
        if (adding) {
            AddFieldDialog(
                onAdd = { key, value ->
                    adding = false
                    onIntent(EditorIntent.SetField(key, listOf(value)))
                },
                onDismiss = { adding = false },
            )
        }
    }
    item(key = "all-description", contentType = "all-description") {
        Text(
            stringResource(R.string.all_tags_description),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier =
                Modifier.padding(
                    start = Spacing.small,
                    end = Spacing.small,
                    bottom = Spacing.small,
                ),
        )
    }
    otherKeys.forEachIndexed { index, key ->
        item(key = "raw:$key", contentType = FieldsContent.Chips) {
            TagChipsField(
                label = key,
                values = draft.tags[key],
                onValuesChange = { onIntent(EditorIntent.SetField(key, it)) },
                changed = draft.isChanged(key),
                onRevert = { onIntent(EditorIntent.Revert(listOf(key))) },
                separator = separator,
                modifier = GroupGap.animateItem(placementSpec = null),
                shape = GroupShapes.itemShape(index, otherKeys.size),
            )
        }
    }
}

/**
 * Returns essential tags still missing from the draft so the attention banner updates live as
 * fields are filled in.
 */
private fun TagDraft.missingEssentials(): List<TagField> =
    EssentialFields.keys.filter { field -> tags[field.key].all { it.isBlank() } }

/** Essential tag fields in editor order, paired with their attention chip icons. */
private val EssentialFields: Map<TagField, ImageVector> =
    linkedMapOf(
        TagField.Artist to Icons.Rounded.Person,
        TagField.Album to Icons.Rounded.Album,
        TagField.AlbumArtist to Icons.Rounded.Groups,
        TagField.Date to Icons.Rounded.CalendarMonth,
        TagField.TrackNumber to Icons.Rounded.Numbers,
    )

private const val PILL_FOLLOW_MS = 60

/** Banner listing the missing essential tags that flagged this song in the library. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class, ExperimentalLayoutApi::class)
@Composable
private fun AttentionNotice(missing: List<TagField>, modifier: Modifier = Modifier) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.largeIncreased,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
    ) {
        Row(
            // Merge descendants so screen readers announce the banner and missing fields as one
            // item.
            modifier = Modifier.padding(Spacing.large).semantics(mergeDescendants = true) {},
            horizontalArrangement = Arrangement.spacedBy(Spacing.large),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            ShapedIcon(
                icon = Icons.Rounded.PriorityHigh,
                size = 56.dp,
                containerColor = MaterialTheme.colorScheme.errorContainer,
                contentColor = MaterialTheme.colorScheme.onErrorContainer,
            )
            Column(verticalArrangement = Arrangement.spacedBy(Spacing.small)) {
                Text(
                    stringResource(R.string.needs_attention_title),
                    style = MaterialTheme.typography.titleMediumEmphasized,
                )

                var arrived by rememberSaveable { mutableStateOf(false) }
                LaunchedEffect(Unit) { arrived = true }

                FlowRow(Modifier.heightIn(min = AssistChipDefaults.Height + Spacing.small)) {
                    EssentialFields.entries.forEachIndexed { index, (field, icon) ->
                        RolledIn(
                            target = field.takeIf { arrived && it in missing },
                            delayMillis = index * PILL_FOLLOW_MS,
                        ) { shown ->
                            LabelChip(
                                label = fieldLabel(shown.key),
                                icon = icon,
                                modifier =
                                    Modifier.padding(end = Spacing.small, bottom = Spacing.small),
                            )
                        }
                    }
                }
            }
        }
    }
}
