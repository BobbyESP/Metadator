/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.feature.editor.lookup

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.bobbyesp.metadator.core.designsystem.component.SectionHeader
import com.bobbyesp.metadator.core.designsystem.component.input.ItemIcon
import com.bobbyesp.metadator.core.designsystem.component.input.ToggleChip
import com.bobbyesp.metadator.core.designsystem.theme.GroupShapes
import com.bobbyesp.metadator.core.designsystem.theme.Spacing
import com.bobbyesp.metadator.core.domain.lookup.FieldProposal
import com.bobbyesp.metadator.core.model.ItemKey
import com.bobbyesp.metadator.core.ui.R as CoreUiR
import com.bobbyesp.metadator.core.ui.component.ArtworkImage
import com.bobbyesp.metadator.core.ui.component.fieldLabel
import com.bobbyesp.metadator.feature.editor.R
import com.bobbyesp.metadator.lookup.api.LookupCandidate

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun ComparisonStage(
    comparison: Comparison,
    onToggle: (String) -> Unit,
    onCheckOnly: (Set<String>) -> Unit,
    onToggleCover: () -> Unit,
    onBack: () -> Unit,
    onApply: () -> Unit,
) {
    val candidate = comparison.candidate
    var showUnchanged by
        rememberSaveable(candidate.providerId, candidate.id) { mutableStateOf(false) }
    val proposals = comparison.proposals
    val differingKeys =
        remember(proposals) { proposals.filter { it.differs }.mapTo(mutableSetOf()) { it.key } }
    val unchangedCount = proposals.size - differingKeys.size
    val shown =
        remember(proposals, showUnchanged) {
            if (showUnchanged) proposals else proposals.filter { it.differs }
        }
    val shownKeys = remember(shown) { shown.mapTo(mutableSetOf()) { it.key } }
    val checkedShown = shownKeys.count { it in comparison.checked }
    val hasCover = comparison.hasCover

    Column(Modifier.fillMaxWidth().navigationBarsPadding()) {
        LazyColumn(
            modifier = Modifier.weight(1f, fill = false),
            contentPadding = PaddingValues(horizontal = Spacing.screen),
            verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap),
        ) {
            item(key = "title", contentType = "title") {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(bottom = Spacing.small),
                ) {
                    IconButton(onClick = onBack, shapes = IconButtonDefaults.shapes()) {
                        Icon(
                            Icons.AutoMirrored.Rounded.ArrowBack,
                            stringResource(R.string.lookup_back),
                        )
                    }
                    Text(
                        stringResource(R.string.lookup_compare_title),
                        style = MaterialTheme.typography.headlineSmallEmphasized,
                        modifier = Modifier.padding(start = Spacing.extraSmall),
                    )
                }
            }
            item(key = "candidate", contentType = "candidate") {
                CandidateHero(candidate, GroupShapes.itemShape(0, if (hasCover) 2 else 1))
            }
            if (hasCover) {
                item(key = "cover", contentType = "cover") {
                    SegmentedListItem(
                        checked = comparison.includeCover,
                        onCheckedChange = { onToggleCover() },
                        shapes = GroupShapes.listItemShapes(1, 2),
                        verticalAlignment = Alignment.CenterVertically,
                        colors =
                            ListItemDefaults.segmentedColors(
                                containerColor = MaterialTheme.colorScheme.surfaceContainerHigh
                            ),
                        leadingContent = { ItemIcon(Icons.Rounded.Image) },
                        trailingContent = {
                            Checkbox(checked = comparison.includeCover, onCheckedChange = null)
                        },
                    ) {
                        Text(
                            stringResource(R.string.lookup_use_cover),
                            style = MaterialTheme.typography.bodyLargeEmphasized,
                        )
                    }
                }
            }
            if (shown.isNotEmpty()) {
                item(key = "fields", contentType = "fields") {
                    val allChecked = checkedShown == shown.size
                    SectionHeader(
                        stringResource(R.string.lookup_selected_count, checkedShown, shown.size),
                        Modifier.animateItem(),
                    ) {
                        TextButton(
                            onClick = { onCheckOnly(if (allChecked) emptySet() else shownKeys) },
                            shapes = ButtonDefaults.shapes(),
                        ) {
                            Text(
                                stringResource(
                                    if (allChecked) R.string.lookup_select_none
                                    else CoreUiR.string.select_all
                                )
                            )
                        }
                    }
                }
            }
            itemsIndexed(
                shown,
                key = { _, it -> ItemKey.of("field", it.key) },
                contentType = { _, _ -> "field" },
            ) { index, proposal ->
                ProposalItem(
                    proposal,
                    proposal.key in comparison.checked,
                    index,
                    shown.size,
                    Modifier.animateItem(),
                ) {
                    onToggle(proposal.key)
                }
            }
            if (unchangedCount > 0) {
                item(key = "unchanged", contentType = "unchanged") {
                    ToggleChip(
                        selected = showUnchanged,
                        onClick = {
                            val next = !showUnchanged
                            showUnchanged = next
                            if (!next) onCheckOnly(comparison.checked.intersect(differingKeys))
                        },
                        label = stringResource(R.string.lookup_show_unchanged, unchangedCount),
                        modifier = Modifier.padding(top = Spacing.small).animateItem(),
                    )
                }
            }
        }
        SheetButton(
            text = stringResource(R.string.lookup_apply),
            icon = Icons.Rounded.Check,
            onClick = onApply,
            enabled = comparison.canApply,
            modifier = Modifier.fillMaxWidth().padding(Spacing.screen),
        )
    }
}

/** Prominent header card summarizing the lookup candidate currently being compared. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun CandidateHero(candidate: LookupCandidate, shape: Shape, modifier: Modifier = Modifier) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = shape,
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
    ) {
        Row(
            modifier = Modifier.padding(Spacing.large),
            horizontalArrangement = Arrangement.spacedBy(Spacing.large),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            ArtworkImage(
                model = candidate.artworkThumbnailUrl ?: candidate.artworkUrl,
                contentDescription = null,
                modifier = Modifier.size(96.dp),
                shape = MaterialTheme.shapes.large,
            )
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(Spacing.extraSmall),
            ) {
                Text(
                    candidate.title,
                    style = MaterialTheme.typography.titleLargeEmphasized,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    candidate.summary(),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                CandidateLabels(candidate, Modifier.padding(top = Spacing.extraSmall))
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun ProposalItem(
    proposal: FieldProposal,
    checked: Boolean,
    index: Int,
    count: Int,
    modifier: Modifier = Modifier,
    onToggle: () -> Unit,
) {
    val empty = stringResource(R.string.lookup_empty_value)
    SegmentedListItem(
        checked = checked,
        onCheckedChange = { onToggle() },
        shapes = GroupShapes.listItemShapes(index, count),
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
        colors =
            ListItemDefaults.segmentedColors(
                containerColor = MaterialTheme.colorScheme.surfaceContainerHigh
            ),
        overlineContent = { Text(fieldLabel(proposal.key)) },
        supportingContent =
            if (proposal.differs) {
                {
                    Text(
                        stringResource(
                            R.string.lookup_current,
                            proposal.current.joinToString(", ").ifEmpty { empty },
                        )
                    )
                }
            } else null,
        trailingContent = { Checkbox(checked = checked, onCheckedChange = null) },
    ) {
        Text(
            proposal.proposed.joinToString(", "),
            style = MaterialTheme.typography.bodyLargeEmphasized,
        )
    }
}
