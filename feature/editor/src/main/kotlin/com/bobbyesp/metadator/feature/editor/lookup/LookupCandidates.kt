/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.feature.editor.lookup

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.HelpOutline
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.Verified
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.bobbyesp.metadator.core.common.formatDuration
import com.bobbyesp.metadator.core.designsystem.component.input.LabelChip
import com.bobbyesp.metadator.core.designsystem.theme.GroupShapes
import com.bobbyesp.metadator.core.designsystem.theme.Spacing
import com.bobbyesp.metadator.core.ui.component.ArtworkImage
import com.bobbyesp.metadator.feature.editor.R
import com.bobbyesp.metadator.lookup.api.LookupCandidate
import com.bobbyesp.metadator.lookup.api.MatchConfidence

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun CandidateItem(
    candidate: LookupCandidate,
    index: Int,
    count: Int,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    SegmentedListItem(
        onClick = onClick,
        shapes = GroupShapes.listItemShapes(index, count),
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
        colors =
            ListItemDefaults.segmentedColors(
                containerColor = MaterialTheme.colorScheme.surfaceContainerHigh
            ),
        leadingContent = {
            ArtworkImage(
                model = candidate.artworkThumbnailUrl,
                contentDescription = null,
                modifier = Modifier.size(64.dp),
            )
        },
        trailingContent = { Icon(Icons.Rounded.ChevronRight, contentDescription = null) },
        supportingContent = {
            Column(verticalArrangement = Arrangement.spacedBy(Spacing.small)) {
                // Show the recording disambiguation (such as Live or Remix) when multiple
                // recordings share a title.
                candidate.version?.let {
                    Text(
                        it,
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Text(candidate.summary(), maxLines = 2, overflow = TextOverflow.Ellipsis)
                CandidateLabels(candidate)
            }
        },
    ) {
        Text(
            candidate.title,
            style = MaterialTheme.typography.bodyLargeEmphasized,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

internal fun LookupCandidate.summary(): String =
    listOfNotNull(
            artists.joinToString(", ").ifEmpty { null },
            album,
            year,
            durationMs?.let(::formatDuration),
        )
        .joinToString(" · ")

/** Displays non-interactive match confidence and provider badges for a lookup candidate. */
@Composable
internal fun CandidateLabels(candidate: LookupCandidate, modifier: Modifier = Modifier) {
    val confidence = MatchConfidence.of(candidate.score)
    FlowRow(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(Spacing.small),
        verticalArrangement = Arrangement.spacedBy(Spacing.extraSmall),
    ) {
        LabelChip(
            label =
                stringResource(
                    when (confidence) {
                        MatchConfidence.High -> R.string.lookup_confidence_high
                        MatchConfidence.Medium -> R.string.lookup_confidence_medium
                        MatchConfidence.Low -> R.string.lookup_confidence_low
                    }
                ),
            icon =
                when (confidence) {
                    MatchConfidence.High -> Icons.Rounded.Verified
                    MatchConfidence.Medium -> Icons.AutoMirrored.Rounded.HelpOutline
                    MatchConfidence.Low -> Icons.Rounded.WarningAmber
                },
        )
        LabelChip(label = candidate.providerName, icon = Icons.Rounded.Public)
    }
}
