/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.feature.editor.lookup

import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.HourglassTop
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.SearchOff
import androidx.compose.material.icons.rounded.TravelExplore
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ContainedLoadingIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Text
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.bobbyesp.metadator.core.designsystem.component.SectionHeader
import com.bobbyesp.metadator.core.designsystem.component.input.TonalFieldDefaults
import com.bobbyesp.metadator.core.designsystem.component.input.TonalTextField
import com.bobbyesp.metadator.core.designsystem.component.surface.MetadatorBottomSheet
import com.bobbyesp.metadator.core.designsystem.component.surface.sheetStepTransition
import com.bobbyesp.metadator.core.designsystem.theme.Spacing
import com.bobbyesp.metadator.core.model.ItemKey
import com.bobbyesp.metadator.core.ui.R as CoreUiR
import com.bobbyesp.metadator.feature.editor.R
import com.bobbyesp.metadator.feature.editor.components.StateMessage
import com.bobbyesp.metadator.lookup.api.LookupCandidate

/**
 * Two-stage online metadata lookup sheet for searching providers and selecting fields to apply to
 * the editor draft. Nothing is written to disk until the user saves in the editor.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LookupSheet(
    state: LookupState,
    onTitleChange: (String) -> Unit,
    onArtistChange: (String) -> Unit,
    onAlbumChange: (String) -> Unit,
    onSearch: () -> Unit,
    onOpen: (LookupCandidate) -> Unit,
    onToggle: (String) -> Unit,
    onCheckOnly: (Set<String>) -> Unit,
    onToggleCover: () -> Unit,
    onBackToResults: () -> Unit,
    onApply: () -> Unit,
    onDismiss: () -> Unit,
) {
    val sheetState =
        rememberBottomSheetState(initialValue = SheetValue.Hidden, enabledValues = SheetValues)
    val motion = MaterialTheme.motionScheme
    MetadatorBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState) {
        // Key by stage visibility rather than the Comparison object so toggling checkboxes
        // updates in place without re-running the slide transition.
        AnimatedContent(
            targetState = state.comparison,
            contentKey = { it != null },
            transitionSpec = { sheetStepTransition(motion, forward = targetState != null) },
            label = "LookupStage",
        ) { comparison ->
            if (comparison == null) {
                SearchStage(state, onTitleChange, onArtistChange, onAlbumChange, onSearch, onOpen)
            } else {
                ComparisonStage(
                    comparison = comparison,
                    onToggle = onToggle,
                    onCheckOnly = onCheckOnly,
                    onToggleCover = onToggleCover,
                    onBack = onBackToResults,
                    onApply = onApply,
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
private val SheetValues = setOf(SheetValue.Hidden, SheetValue.Expanded)

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun SearchStage(
    state: LookupState,
    onTitleChange: (String) -> Unit,
    onArtistChange: (String) -> Unit,
    onAlbumChange: (String) -> Unit,
    onSearch: () -> Unit,
    onOpen: (LookupCandidate) -> Unit,
) {
    LazyColumn(
        modifier = Modifier.fillMaxWidth().heightIn(min = 400.dp),
        contentPadding =
            PaddingValues(start = Spacing.screen, end = Spacing.screen, bottom = Spacing.huge),
        verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap),
    ) {
        item(key = "query", contentType = "query") {
            QueryForm(
                title = state.title,
                artist = state.artist,
                album = state.album,
                canSearch = state.status != LookupStatus.Searching && state.hasQuery,
                onTitleChange = onTitleChange,
                onArtistChange = onArtistChange,
                onAlbumChange = onAlbumChange,
                onSearch = onSearch,
            )
        }
        when (val status = state.status) {
            LookupStatus.Idle -> Unit
            LookupStatus.Searching ->
                item(key = "searching", contentType = "searching") {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(Spacing.huge).animateItem(),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(Spacing.medium),
                    ) {
                        ContainedLoadingIndicator()
                        Text(
                            stringResource(R.string.lookup_searching),
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }

            is LookupStatus.Results -> {
                if (status.candidates.isEmpty()) {
                    item(key = "state", contentType = "state") {
                        StateMessage(
                            Icons.Rounded.SearchOff,
                            stringResource(R.string.lookup_no_results),
                            Modifier.animateItem(),
                        )
                    }
                } else {
                    item(key = "results", contentType = "results") {
                        SectionHeader(
                            stringResource(R.string.lookup_results),
                            Modifier.animateItem(),
                        )
                    }
                }
                itemsIndexed(
                    status.candidates,
                    key = { _, it -> ItemKey.of("candidate", it.providerId, it.id) },
                    contentType = { _, _ -> "candidate" },
                ) { index, candidate ->
                    CandidateItem(
                        candidate,
                        index,
                        status.candidates.size,
                        Modifier.animateItem(),
                    ) {
                        onOpen(candidate)
                    }
                }
                if (status.failedProviders.isNotEmpty()) {
                    item(key = "partial", contentType = "partial") {
                        Text(
                            stringResource(
                                R.string.lookup_partial,
                                status.failedProviders.joinToString(", "),
                            ),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                            modifier =
                                Modifier.fillMaxWidth().padding(top = Spacing.medium).animateItem(),
                        )
                    }
                }
            }

            LookupStatus.NoProviders ->
                item(key = "state", contentType = "state") {
                    StateMessage(
                        Icons.Rounded.TravelExplore,
                        stringResource(R.string.lookup_no_providers),
                        Modifier.animateItem(),
                    )
                }

            LookupStatus.Offline ->
                item(key = "state", contentType = "state") {
                    StateMessage(
                        Icons.Rounded.CloudOff,
                        stringResource(R.string.offline),
                        Modifier.animateItem(),
                        isError = true,
                    )
                }

            LookupStatus.RateLimited ->
                item(key = "state", contentType = "state") {
                    StateMessage(
                        Icons.Rounded.HourglassTop,
                        stringResource(R.string.lookup_rate_limited),
                        Modifier.animateItem(),
                    )
                }

            LookupStatus.Failed ->
                item(key = "state", contentType = "state") {
                    StateMessage(
                        Icons.Rounded.ErrorOutline,
                        stringResource(R.string.lookup_failed),
                        Modifier.animateItem(),
                        isError = true,
                    )
                }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun QueryForm(
    title: String,
    artist: String,
    album: String,
    canSearch: Boolean,
    onTitleChange: (String) -> Unit,
    onArtistChange: (String) -> Unit,
    onAlbumChange: (String) -> Unit,
    onSearch: () -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(Spacing.small)) {
        Text(
            stringResource(R.string.lookup_title),
            style = MaterialTheme.typography.headlineSmallEmphasized,
            modifier = Modifier.padding(bottom = Spacing.small),
        )
        QueryField(CoreUiR.string.field_title, title, onChange = onTitleChange)
        QueryField(CoreUiR.string.field_artist, artist, onChange = onArtistChange)
        QueryField(
            CoreUiR.string.field_album,
            album,
            onDone = { if (canSearch) onSearch() },
            onChange = onAlbumChange,
        )
        SheetButton(
            text = stringResource(R.string.lookup_search),
            icon = Icons.Rounded.Search,
            onClick = onSearch,
            enabled = canSearch,
            modifier = Modifier.fillMaxWidth().padding(top = Spacing.small),
        )
    }
}

@Composable
private fun QueryField(
    label: Int,
    value: String,
    onDone: (() -> Unit)? = null,
    onChange: (String) -> Unit,
) {
    TonalTextField(
        value = value,
        onValueChange = onChange,
        label = stringResource(label),
        modifier = Modifier.fillMaxWidth(),
        keyboardOptions =
            KeyboardOptions(imeAction = if (onDone != null) ImeAction.Search else ImeAction.Next),
        keyboardActions = KeyboardActions(onSearch = { onDone?.invoke() }),
        colors = TonalFieldDefaults.sheetColors(),
    )
}

/** Full-width medium primary button for the main action of each lookup stage. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun SheetButton(
    text: String,
    icon: ImageVector,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val height = ButtonDefaults.MediumContainerHeight
    Button(
        onClick = onClick,
        shapes = ButtonDefaults.shapesFor(height),
        enabled = enabled,
        modifier = modifier.heightIn(min = height),
        contentPadding = ButtonDefaults.contentPaddingFor(height, hasStartIcon = true),
    ) {
        Icon(icon, null, Modifier.size(ButtonDefaults.iconSizeFor(height)))
        Spacer(Modifier.width(ButtonDefaults.iconSpacingFor(height)))
        Text(text, style = ButtonDefaults.textStyleFor(height))
    }
}
