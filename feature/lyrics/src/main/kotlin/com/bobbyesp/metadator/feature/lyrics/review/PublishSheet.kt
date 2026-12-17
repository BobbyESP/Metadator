/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.feature.lyrics.review

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.CloudUpload
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import com.bobbyesp.metadator.core.designsystem.component.surface.MetadatorBottomSheet
import com.bobbyesp.metadator.core.designsystem.theme.Spacing
import com.bobbyesp.metadator.core.domain.lyrics.PublishValidationError
import com.bobbyesp.metadator.feature.lyrics.R
import com.bobbyesp.metadator.feature.lyrics.components.formatMinutesSeconds
import com.bobbyesp.metadator.feature.lyrics.state.PublishUiState
import com.bobbyesp.metadator.lyrics.api.LyricsDocument
import com.bobbyesp.metadator.lyrics.api.PublishProgress

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun PublishSheet(
    document: LyricsDocument,
    publishState: PublishUiState,
    onPublish: () -> Unit,
    onCancel: () -> Unit,
    onDismiss: () -> Unit,
) {
    val sheetState =
        rememberBottomSheetState(
            initialValue = SheetValue.Hidden,
            enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded),
        )
    val motion = MaterialTheme.motionScheme
    MetadatorBottomSheet(
        onDismissRequest = {
            if (publishState.progress == null) onDismiss()
        },
        sheetState = sheetState,
        animateSize = true,
    ) {
        Column(
            modifier =
                Modifier.fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = Spacing.screen)
                    .padding(bottom = Spacing.extraLarge),
            verticalArrangement = Arrangement.spacedBy(Spacing.medium),
        ) {
            Text(
                stringResource(R.string.publish_sheet_title),
                style = MaterialTheme.typography.headlineSmallEmphasized,
                modifier = Modifier.padding(horizontal = Spacing.small),
            )
            Text(
                stringResource(R.string.publish_sheet_privacy),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = Spacing.small),
            )

            Surface(
                shape = MaterialTheme.shapes.largeIncreased,
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier.padding(Spacing.large),
                    verticalArrangement = Arrangement.spacedBy(Spacing.small),
                ) {
                    val md = document.metadata
                    MetadataCheckRow(stringResource(R.string.publish_meta_title), md.title)
                    MetadataCheckRow(stringResource(R.string.publish_meta_artist), md.artist)
                    MetadataCheckRow(
                        stringResource(R.string.publish_meta_album),
                        md.album.orEmpty(),
                    )
                    MetadataCheckRow(
                        stringResource(R.string.publish_meta_duration),
                        md.durationMs
                            ?.takeIf { it >= 1_000L }
                            ?.let(::formatMinutesSeconds)
                            .orEmpty(),
                    )
                }
            }

            AnimatedVisibility(
                visible = publishState.errors.isNotEmpty(),
                enter =
                    expandVertically(motion.defaultSpatialSpec()) +
                        fadeIn(motion.defaultEffectsSpec()),
                exit =
                    shrinkVertically(motion.defaultSpatialSpec()) +
                        fadeOut(motion.fastEffectsSpec()),
            ) {
                Surface(
                    shape = MaterialTheme.shapes.largeIncreased,
                    color = MaterialTheme.colorScheme.errorContainer,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier.padding(Spacing.large),
                        verticalArrangement = Arrangement.spacedBy(Spacing.extraSmall),
                    ) {
                        Text(
                            stringResource(R.string.publish_missing_requirements),
                            style = MaterialTheme.typography.titleSmallEmphasized,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                        )
                        publishState.errors.forEach { err ->
                            val labelId =
                                when (err) {
                                    PublishValidationError.MissingTitle ->
                                        R.string.publish_err_title
                                    PublishValidationError.MissingArtist ->
                                        R.string.publish_err_artist
                                    PublishValidationError.MissingAlbum ->
                                        R.string.publish_err_album
                                    PublishValidationError.MissingDuration ->
                                        R.string.publish_err_duration
                                    PublishValidationError.EmptyLyrics ->
                                        R.string.publish_err_lyrics
                                }
                            Text(
                                "• ${stringResource(labelId)}",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onErrorContainer,
                            )
                        }
                    }
                }
            }

            AnimatedContent(
                targetState = publishState.progress,
                contentKey = { it != null },
                transitionSpec = {
                    // The sheet already animates its height, so the content must not.
                    fadeIn(motion.defaultEffectsSpec()) togetherWith
                        fadeOut(motion.fastEffectsSpec()) using
                        null
                },
                label = "PublishAction",
            ) { progress ->
                if (progress != null) {
                    Surface(
                        shape = MaterialTheme.shapes.largeIncreased,
                        color = MaterialTheme.colorScheme.primaryContainer,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(
                            modifier = Modifier.padding(Spacing.large),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(Spacing.medium),
                        ) {
                            LoadingIndicator()
                            Text(
                                stringResource(
                                    when (progress) {
                                        PublishProgress.RequestingChallenge ->
                                            R.string.publish_stage_challenge
                                        PublishProgress.SolvingChallenge ->
                                            R.string.publish_stage_solving
                                        PublishProgress.Uploading ->
                                            R.string.publish_stage_uploading
                                    }
                                ),
                                style = MaterialTheme.typography.titleSmallEmphasized,
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.weight(1f),
                            )
                            TextButton(onClick = onCancel) {
                                Text(stringResource(R.string.action_cancel))
                            }
                        }
                    }
                } else {
                    Button(
                        onClick = onPublish,
                        enabled = publishState.errors.isEmpty(),
                        shapes = ButtonDefaults.shapes(),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Icon(
                            Icons.Rounded.CloudUpload,
                            null,
                            Modifier.size(ButtonDefaults.IconSize),
                        )
                        Spacer(Modifier.width(ButtonDefaults.IconSpacing))
                        Text(stringResource(R.string.publish_confirm_button))
                    }
                }
            }
        }
    }
}

@Composable
private fun MetadataCheckRow(label: String, value: String) {
    val ok = value.isNotBlank()
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(Spacing.small),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            if (ok) Icons.Rounded.CheckCircle else Icons.Rounded.Warning,
            contentDescription = null,
            tint = if (ok) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error,
        )
        Text(
            label,
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.weight(1f))
        Text(
            if (ok) value else stringResource(R.string.publish_missing_value),
            style = MaterialTheme.typography.bodyMedium,
            color =
                if (ok) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.error,
        )
    }
}
