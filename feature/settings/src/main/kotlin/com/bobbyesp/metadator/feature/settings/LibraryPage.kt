/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.feature.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.FolderOff
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.MusicOff
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.bobbyesp.metadator.core.designsystem.component.SectionHeader
import com.bobbyesp.metadator.core.designsystem.component.input.SwitchItem
import com.bobbyesp.metadator.core.designsystem.component.readableWidth
import com.bobbyesp.metadator.core.designsystem.theme.GroupShapes
import com.bobbyesp.metadator.core.designsystem.theme.Spacing
import com.bobbyesp.metadator.core.domain.library.FolderEntry
import com.bobbyesp.metadator.core.domain.library.FolderExclusion
import com.bobbyesp.metadator.core.model.ItemKey
import com.bobbyesp.metadator.core.model.UserSettings

internal fun LazyListScope.library(
    settings: UserSettings,
    folders: List<FolderEntry>?,
    update: ((UserSettings) -> UserSettings) -> Unit,
    onFolderExcluded: (path: String, excluded: Boolean) -> Unit,
) {
    item(key = "listed", contentType = "switches") {
        Column(
            Modifier.readableWidth(),
            verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap),
        ) {
            SwitchItem(
                title = stringResource(R.string.include_non_music),
                supportingText = stringResource(R.string.include_non_music_description),
                icon = Icons.Rounded.Mic,
                checked = settings.includeNonMusic,
                onCheckedChange = { checked -> update { it.copy(includeNonMusic = checked) } },
                shapes = GroupShapes.listItemShapes(0, 3),
            )
            SwitchItem(
                title = stringResource(R.string.include_system_sounds),
                supportingText = stringResource(R.string.include_system_sounds_description),
                icon = Icons.Rounded.Notifications,
                checked = settings.includeSystemSounds,
                onCheckedChange = { checked -> update { it.copy(includeSystemSounds = checked) } },
                shapes = GroupShapes.listItemShapes(1, 3),
            )
            SwitchItem(
                title = stringResource(R.string.show_unsupported_formats),
                supportingText = stringResource(R.string.show_unsupported_formats_description),
                icon = Icons.Rounded.MusicOff,
                checked = settings.showUnsupportedFormats,
                onCheckedChange = { checked ->
                    update { it.copy(showUnsupportedFormats = checked) }
                },
                shapes = GroupShapes.listItemShapes(2, 3),
            )
        }
    }
    item(key = "rows-header", contentType = "header") {
        SectionHeader(stringResource(R.string.library_songs), Modifier.readableWidth())
    }
    item(key = "file-names", contentType = "switch") {
        SwitchItem(
            title = stringResource(R.string.show_file_names),
            supportingText = stringResource(R.string.show_file_names_description),
            icon = Icons.Rounded.Description,
            checked = settings.showFileNames,
            onCheckedChange = { checked -> update { it.copy(showFileNames = checked) } },
            modifier = Modifier.readableWidth(),
        )
    }
    item(key = "folders-header", contentType = "header") {
        SectionHeader(stringResource(R.string.library_folders), Modifier.readableWidth())
    }
    item(key = "folders-description", contentType = "description") {
        Text(
            stringResource(R.string.library_folders_description),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier =
                Modifier.readableWidth()
                    .padding(start = Spacing.small, end = Spacing.small, bottom = Spacing.medium),
        )
    }
    if (folders != null && folders.isEmpty()) {
        item(key = "folders-empty", contentType = "description") {
            Text(
                stringResource(R.string.library_folders_empty),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.readableWidth().padding(horizontal = Spacing.small),
            )
        }
    }
    itemsIndexed(
        items = folders.orEmpty(),
        key = { _, folder -> ItemKey.of("folder", folder.path) },
        contentType = { _, _ -> "folder" },
    ) { index, folder ->
        val included = folder.exclusion == FolderExclusion.Included
        val count =
            pluralStringResource(R.plurals.folder_songs, folder.trackCount, folder.trackCount)
        SwitchItem(
            title = folder.label,
            supportingText =
                if (folder.exclusion == FolderExclusion.ExcludedByParent) {
                    "$count\n${stringResource(R.string.folder_excluded_by_parent)}"
                } else count,
            icon = if (included) Icons.Rounded.Folder else Icons.Rounded.FolderOff,
            checked = included,
            enabled = folder.exclusion != FolderExclusion.ExcludedByParent,
            onCheckedChange = { checked -> onFolderExcluded(folder.path, !checked) },
            shapes = GroupShapes.listItemShapes(index, folders.orEmpty().size),
            modifier =
                Modifier.readableWidth()
                    .padding(
                        start = Spacing.large * folder.depth.coerceAtMost(MAX_FOLDER_INDENT),
                        top = if (index > 0) ListItemDefaults.SegmentedGap else 0.dp,
                    ),
        )
    }
}

/** Maximum folder nesting indent so deeply nested paths stay readable on narrow screens. */
private const val MAX_FOLDER_INDENT = 3
