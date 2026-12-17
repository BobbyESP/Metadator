/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.feature.lyrics.edit

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import com.bobbyesp.metadator.core.designsystem.component.input.TonalTextField
import com.bobbyesp.metadator.core.designsystem.component.readableWidth
import com.bobbyesp.metadator.core.designsystem.theme.Spacing
import com.bobbyesp.metadator.feature.lyrics.R

/** Edits every line at once as plain text, offering to read timings when the text has them. */
@Composable
internal fun BulkEditor(
    text: String,
    hasSyncedSyntax: Boolean,
    bottomClearance: Dp,
    onTextChange: (String) -> Unit,
    onParseTimings: () -> Unit,
) {
    Column(
        modifier =
            Modifier.fillMaxSize()
                .readableWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = Spacing.screen)
                .padding(bottom = bottomClearance),
        verticalArrangement = Arrangement.spacedBy(Spacing.medium),
    ) {
        if (hasSyncedSyntax) {
            Surface(
                shape = MaterialTheme.shapes.largeIncreased,
                color = MaterialTheme.colorScheme.tertiaryContainer,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier.padding(Spacing.medium),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(Spacing.medium),
                ) {
                    Text(
                        stringResource(R.string.bulk_synced_detected),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onTertiaryContainer,
                        modifier = Modifier.weight(1f),
                    )
                    FilledTonalButton(onClick = onParseTimings, shapes = ButtonDefaults.shapes()) {
                        Text(stringResource(R.string.bulk_parse_timings))
                    }
                }
            }
        }

        TonalTextField(
            value = text,
            onValueChange = onTextChange,
            label = stringResource(R.string.bulk_text_label),
            placeholder = stringResource(R.string.bulk_text_placeholder),
            singleLine = false,
            minLines = 12,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}
